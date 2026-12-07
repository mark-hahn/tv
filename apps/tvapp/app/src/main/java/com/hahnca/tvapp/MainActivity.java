package com.hahnca.tvapp;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class MainActivity extends Activity implements CtrlServer.Listener, VideoPlayer.Events {

  private static final String TAG = "tvapp";
  private static final float SCREEN_V_MARGIN_DP = 24f;
  // Only what keeps the columns from touching: the cards run to the edge of
  // their own column, so this is the whole of the space between a card and the
  // button column beside it. It is a margin, not part of the width fractions.
  private static final float COLUMN_GAP_DP = 3f;
  private static final float BUTTONS_WIDTH_FRACTION = 0.09f;
  private static final float LIST_WIDTH_FRACTION = 1f - BUTTONS_WIDTH_FRACTION;
  // The top of the group, and where its cursor starts and is put back by a
  // clear. It resets every way the show list can be narrowed: filter text, the
  // toggle filters below it, the actor filter, and custom sort.
  private static final String CLEAR_FILTER_LABEL = "Clear";
  // The one filter that grows the list rather than narrowing it: every show
  // outside the library comes in with it, which is a rebuild long enough to be
  // waited on rather than sat through.
  private static final String TRASH_FILTER_LABEL = "Trash";
  private static final String[] FILTER_LABELS = {
    CLEAR_FILTER_LABEL, "Drama", "Comedy", "To Try", "Continue", "Mark", "Linda", "Ready",
    TRASH_FILTER_LABEL
  };
  private static final String SORT_ALPHA = "Alpha";
  private static final String SORT_WATCHED = "Watched";
  private static final String SORT_ADDED = "Added";
  private static final String SORT_CUSTOM = "Custom";
  private static final String[] SORT_LABELS = {SORT_WATCHED, SORT_ADDED, SORT_ALPHA, SORT_CUSTOM};
  // The shared settings already filtered and sorted into a show list, by the
  // same @tv/share code the web client runs on its own copy of the data.
  private static final String SHARED_FILTER_SHOWS_URL =
      "https://hahnca.com/tv-srvr/api/getSharedFilterShows";
  // Shown above the show list only while a filter is active, mirroring the
  // text as the phone's filter input screen types it.
  private static final float FILTER_LABEL_TEXT_SIZE_SP = 15f;
  private static final float FILTER_LABEL_PAD_H_DP = 14f;
  private static final float FILTER_LABEL_PAD_BOTTOM_DP = 6f;
  private static final int FILTER_LABEL_BG = 0xFF3A3A3A;

  private static final float BUTTON_TEXT_SIZE_SP = 12.5f;
  // The tab buttons' height. The sort and filter buttons no longer have one of
  // their own: they divide up whatever height the button column has.
  private static final float BUTTON_HEIGHT_DP = 25.0f;
  private static final float BUTTON_MARGIN_BOTTOM_DP = 6.0f;
  // Gap between the stacked sort/filter buttons in the button column, kept
  // smaller than BUTTON_MARGIN_BOTTOM_DP so all of them -- Sort's 3 plus the
  // filter group's 9 -- fit the column's height without crowding it.
  private static final float COLUMN_BUTTON_GAP_DP = 4.0f;
  // Across the tab row, where the buttons are read left to right and want more
  // air between them than the stacked groups do.
  private static final float TAB_GAP_DP = BUTTON_MARGIN_BOTTOM_DP * 2f;
  private static final float BUTTON_GROUP_GAP_DP = BUTTON_HEIGHT_DP / 2f;
  private static final float BUTTON_PAD_H_DP = 8f;
  private static final float BUTTON_CORNER_DP = 6f;
  private static final float BUTTON_SELECTED_BORDER_DP = 3f;
  private static final int BUTTON_ACTIVE_BG = 0xFF0A4A8A;
  private static final int BUTTON_INACTIVE_BG = 0xFF808080;
  private static final int BUTTON_ACTIVE_TEXT = 0xFFFFFFFF;
  private static final int BUTTON_INACTIVE_TEXT = 0xFF000000;
  private static final int BUTTON_SELECTED_BORDER = 0xFFFF0000;
  // The inset a button group container keeps above and below its buttons.
  private static final float GROUP_INSET_DP = BUTTON_SELECTED_BORDER_DP * 2f * 0.7f * 0.7f;
  // A whole button group having the focus, which is a different thing from
  // the cursor inside it: yellow around the group, red around one button.
  private static final int GROUP_FOCUS_BORDER = 0xFFFFFF00;
  private static final float GROUP_FOCUS_BORDER_DP = BUTTON_SELECTED_BORDER_DP;

  // Clear has no state to stay lit for, so it lights just long enough to say
  // it ran.
  private static final long CLEAR_FLASH_MS = 500;

  private static final String PLAY_URL_URL = "https://hahnca.com/tv-srvr/api/getPlayUrl";
  private static final String NO_FILE_TOAST = "No file.";
  // Not a Toast: the wait is ten seconds and the longest toast is three and a
  // half, so it went out well before the shows came in. This is a view of the
  // app's own, up until it is taken down.
  private static final String TRASH_WAIT_LABEL = "Waiting for trash";
  // The first load, for the same reason: the list is drawn empty before the
  // shows arrive, and ten megabytes over the television's wifi takes about
  // four seconds -- long enough to read as an app with nothing in it.
  private static final String SHOWS_WAIT_LABEL = "Loading shows";
  // And when the retries in Shows.load have run out. Left up, because there is
  // nothing else coming until Updates comes round.
  private static final String SHOWS_FAILED_LABEL = "Show list unavailable";
  private static final float LOADING_TEXT_SIZE_SP = 30f;
  private static final int LOADING_BG = 0xE6000000;
  private static final float LOADING_PAD_H_DP = 32f;
  private static final float LOADING_PAD_V_DP = 20f;
  // Drawn by this process, so the rebuild has to give way for a moment or the
  // message the wait is for would not be up until the wait was over.
  private static final long LOADING_HEAD_START_MS = 150;
  private static final String NOT_READY_TOAST =
      "Show not ready to watch. Use map to play an episode.";
  private static final float TOAST_TEXT_SCALE = 2f;
  // Told when the remote's Back key takes the camera overlay off, because that
  // is the one way the view can end that tv-tv did not ask for -- and it has a
  // paused show to put back. Its own route, over http, rather than a message
  // up the ctrl socket: that socket only exists while the phone has a bridge
  // leg open, and Back works whether or not the phone is anywhere near.
  private static final String CAM_STOP_URL = "https://hahnca.com/tv-tv/tv/videostream/stop";
  private static final String HIDE_SHOW_URL = "https://hahnca.com/tv-srvr/api/hideShow";
  private static final String SET_EPISODE_WATCHED_URL =
      "https://hahnca.com/tv-srvr/api/setEpisodeWatched";
  private static final long KEEP_AWAKE_IDLE_MS = 5_000;

  private final Handler ui = new Handler(Looper.getMainLooper());
  private final Map<String, ButtonItem> buttonItems = new HashMap<>();
  private final List<String> buttonOrder = new ArrayList<>();
  private final Set<String> activeFilters = new HashSet<>();

  private CtrlServer ctrlServer;
  private Updates updates;
  // The set coming on: tvapp is reset, and the shows are loaded again and
  // sorted afresh, since what was watched elsewhere meanwhile is not in them.
  private final BroadcastReceiver screenOn =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          resetUi();
          resortOnLoad = true;
          if (showsLoadedAt != 0 || firstLoadFailed) reloadShows();
        }
      };
  // The next full load sorts the list again; any other keeps its order.
  private boolean resortOnLoad;
  private ShowListView showList;
  private RelatedActors relatedActors;
  private ShowCounts showCounts;
  private TextView filterLabel;
  private TrailerPlayer player;
  private VideoPlayer video;
  private CamOverlay cam;
  private LinearLayout buttonColumn;
  private View sortGroup;
  private View filterGroup;
  private Shows.Sort sort = Shows.Sort.WATCHING;
  private boolean customOn;
  // Which of the four the keys are talking to. Only one of them is focused at
  // a time, and the show list is where the screen starts and comes back to.
  private Area area = Area.LIST;
  // The filter button the group's cursor is on. Remembered whether the group
  // has the focus or not, so coming back to it picks up where it left off, but
  // only drawn while it does.
  private String selectedFilter = CLEAR_FILTER_LABEL;
  // Clear's brief lit-up confirmation that it ran, since it has no state of its
  // own to show.
  private boolean clearFlashing;
  // Set off the ui thread as well as on it: keys are read on the socket thread,
  // which is where one arriving mid-rebuild has to be dropped -- the ui thread
  // is busy, and anything posted to it would only be answered afterwards, all
  // at once.
  private volatile boolean showsLoading;
  private TextView loadingLabel;
  // The typed filter text, kept even while the actor filter is the one
  // actually showing in filterLabel, so clearing the actor filter can put the
  // typed text straight back up without re-deriving it.
  private String typedFilterText = "";
  // Name of the actor narrowing the list -- the Actors pane's card click --
  // or null. Mutually exclusive with typed filter text in practice: whatever
  // sets one clears the other first. Shown in filterLabel in its place while
  // set.
  private String actorFilterName;
  private String activeShowName;
  private boolean activeShowHidden;
  // The show the hide key last hid, which a long press of it unhides.
  private Shows.Show lastHidden;
  // A select that arrived before the show list did, and the play waiting on it.
  // The ctrl socket is bound in onStart, well before the first Shows.load comes
  // back, so tv-tv's select-then-play burst can land on an empty list -- where
  // the select finds nothing and the play, seeing no selected show, would play
  // nothing.
  private String pendingSelectName;
  private boolean pendingPlay;
  // Set alongside pendingPlay when the play behind a not-yet-loaded select is
  // for one specific episode (tv-tv's map-pane TV button) rather than the
  // show's own next-up episode (its info-pane TV button).
  private int pendingPlaySeason = -1;
  // A video the camera paused, to be resumed when the camera comes off.
  private boolean videoPausedForCam;
  private int pendingPlayEpisode;
  private long showsLoadedAt;
  // The first load gave up -- tvapp was started with no network, as it is
  // while the set sleeps -- so the next reload is a first load again.
  private boolean firstLoadFailed;
  // A full load is on its way. Its records were read before any push that
  // arrives meanwhile, so those pushes are kept and put in again once it lands.
  private boolean loadInFlight;
  private final Map<String, JSONObject> pushedDuringLoad = new LinkedHashMap<>();
  // A load asked for while one is on its way runs once it lands, never beside
  // it: the set coming on fires the screen-on reload and onStart's within a
  // second, the screen flaps on and off as it wakes, and three or four 10 MB
  // loads parsed at once ran tvapp out of its 512 MB heap.
  private boolean loadAgain;
  private long trashAt;

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);

    AdbWifi.enable(this);
    setContentView(buildUi());
    registerReceiver(screenOn, new IntentFilter(Intent.ACTION_SCREEN_ON));

    showList.setSelectionListener(this::onShowSelected);
    // A fresh start is the reset's screen: Watched, with its top show selected.
    showList.setSort(sort);

    showList.setCountsListener(
        count -> sendToPhone(CtrlServer.MSG_COUNTS + "," + count));

    loadShows(null, true);
  }

  /**
   * `showWait` is for the first load only. Updates' ten-minute refresh comes
   * through here too, and putting a label over a list that is already on the
   * screen -- and blocking its keys while it reloads -- would turn a background
   * refresh into an interruption.
   */
  private void loadShows(String selectedName, boolean showWait) {
    if (loadInFlight) {
      loadAgain = true;
      return;
    }
    if (showWait) startShowsLoading(SHOWS_WAIT_LABEL);
    loadInFlight = true;
    pushedDuringLoad.clear();
    Shows.load(
        new Shows.Callback() {
          @Override
          public void onShows(List<Shows.Show> shows) {
            ui.post(
                () -> {
                  showsLoadedAt = System.currentTimeMillis();
                  // A reload keeps whatever is selected when it lands, not
                  // when it started: tv-tv's select can come in between.
                  Shows.Show current = showList.getSelected();
                  showList.setShows(
                      shows,
                      showWait ? selectedName : (current == null ? null : current.name));
                  loadInFlight = false;
                  if (!pushedDuringLoad.isEmpty()) {
                    Map<String, JSONObject> pushed = new LinkedHashMap<>(pushedDuringLoad);
                    pushedDuringLoad.clear();
                    applyShowUpdates(pushed);
                  }
                  if (resortOnLoad) {
                    resortOnLoad = false;
                    if (!customOn) showList.setSort(sort, false);
                  }
                  runPendingSelect();
                  if (showWait) endShowsLoadingWhenDrawn();
                  loadQueued();
                });
          }

          @Override
          public void onLoadFailed(String reason) {
            Log.e(TAG, "show list gave up: " + reason);
            ui.post(
                () -> {
                  loadInFlight = false;
                  pushedDuringLoad.clear();
                  // Only the first load says so on the screen. A failed
                  // refresh leaves the list that is already up, which is the
                  // better of the two things to be looking at.
                  if (showWait) {
                    firstLoadFailed = true;
                    startShowsLoading(SHOWS_FAILED_LABEL);
                  }
                  loadQueued();
                });
          }
        });
  }

  /** The load asked for while the last one was on its way, if one was. */
  private void loadQueued() {
    if (!loadAgain) return;
    loadAgain = false;
    reloadShows();
  }

  /**
   * Records tv-srvr pushed, put into the list in place of the old ones, a null
   * record being a show it deleted. setShows keeps the card of every show
   * whose record is unchanged, so only the pushed shows are built again.
   */
  private void applyShowUpdates(Map<String, JSONObject> changes) {
    if (showsLoadedAt == 0) {
      // No list to put them in yet, so a full load brings them instead.
      reloadShows();
      return;
    }
    if (loadInFlight) pushedDuringLoad.putAll(changes);
    Map<String, Shows.Show> byName = new LinkedHashMap<>();
    for (Shows.Show show : showList.getShows()) byName.put(show.name, show);
    for (Map.Entry<String, JSONObject> change : changes.entrySet()) {
      String name = change.getKey();
      JSONObject record = change.getValue();
      if (record == null) byName.remove(name);
      else byName.put(name, new Shows.Show(name, record));
    }
    List<Shows.Show> merged = new ArrayList<>(byName.values());
    Collections.sort(merged, Shows.order(Shows.Sort.ALPHA));
    Shows.Show current = showList.getSelected();
    showList.setShows(merged, current == null ? null : current.name);
  }

  /** The select, and any play behind it, that came in before the list did. */
  private void runPendingSelect() {
    if (pendingSelectName == null) return;
    showList.selectByName(pendingSelectName);
    pendingSelectName = null;
    if (pendingPlay) {
      pendingPlay = false;
      if (pendingPlaySeason >= 0) {
        int season = pendingPlaySeason;
        pendingPlaySeason = -1;
        playSelectedEpisode(season, pendingPlayEpisode);
      } else {
        playClick();
      }
    }
  }

  /**
   * The ctrl socket is bound only while tvapp is on screen: everything upstream
   * -- the bridge's tvapp up/down, toggletvapp, the phone's tvapprc mode --
   * reads "port 8099 answers" as "tvapp is the foreground app", and that has to
   * keep being true now that the activity outlives being switched away from.
   * WebSocketServer cannot be restarted once stopped, so each foreground turn
   * gets its own.
   */
  @Override
  protected void onStart() {
    super.onStart();
    ctrlServer = new CtrlServer(this);
    ctrlServer.start();
    // Every return from the background: the records may have changed
    // meanwhile, and tv-srvr's word of it went out while the updates socket
    // below was not listening.
    if (showsLoadedAt != 0 || firstLoadFailed) reloadShows();
    // Only while on screen: a socket held open behind another app would reload a list
    // nobody is looking at, and tv-srvr would keep a client it cannot reach.
    updates = new Updates(this::applyShowUpdates, this::reloadShows, video::addSubs);
    updates.start();
  }

  @Override
  protected void onStop() {
    // Backgrounded with a camera up. Close it so the stream ends rather than
    // running behind whatever came forward, and report it exactly as Back
    // does: tv-tv is holding a paused show either way.
    if (cam.isShowing()) cam.close(CamOverlay.CloseReason.BACK);
    video.close();
    video.defaultRate();
    ctrlServer.shutdown();
    ctrlServer = null;
    updates.stop();
    updates = null;
    super.onStop();
  }

  /** Re-reads the list, keeping the selection on whatever show it is on. */
  private void reloadShows() {
    // Redone as the first load, label and all, so the list that lands takes
    // the failure label down.
    if (firstLoadFailed) {
      firstLoadFailed = false;
      loadShows(null, true);
      return;
    }
    Shows.Show selected = showList.getSelected();
    Log.i(TAG, "sel trace: reloadShows started on " + (selected == null ? null : selected.name));
    loadShows(null, false);
  }

  private View buildUi() {
    FrameLayout root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);

    LinearLayout columns = new LinearLayout(this);
    columns.setOrientation(LinearLayout.HORIZONTAL);
    columns.setPadding(0, (int) dp(SCREEN_V_MARGIN_DP), 0, (int) dp(SCREEN_V_MARGIN_DP));
    columns.addView(buildButtonColumn(), column(BUTTONS_WIDTH_FRACTION, 0));
    columns.addView(buildList(), column(LIST_WIDTH_FRACTION, dp(COLUMN_GAP_DP)));
    root.addView(columns, matchParent());

    loadingLabel = new TextView(this);
    loadingLabel.setText(TRASH_WAIT_LABEL);
    loadingLabel.setTextColor(Color.WHITE);
    loadingLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, LOADING_TEXT_SIZE_SP);
    loadingLabel.setPadding(
        (int) dp(LOADING_PAD_H_DP),
        (int) dp(LOADING_PAD_V_DP),
        (int) dp(LOADING_PAD_H_DP),
        (int) dp(LOADING_PAD_V_DP));
    GradientDrawable loadingBg = new GradientDrawable();
    loadingBg.setCornerRadius(dp(BUTTON_CORNER_DP));
    loadingBg.setColor(LOADING_BG);
    loadingLabel.setBackground(loadingBg);
    loadingLabel.setVisibility(View.GONE);
    root.addView(
        loadingLabel,
        new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER));

    player = new TrailerPlayer(this);
    root.addView(player, matchParent());

    video = new VideoPlayer(this, this);
    root.addView(video, matchParent());

    // Added last, so it is over the trailer player as well as the list: a
    // camera going up is an interruption, and an interruption that appears
    // behind something is not one.
    cam = new CamOverlay(this);
    cam.setCloseListener(this::onCamClosed);
    root.addView(cam, matchParent());
    return root;
  }

  /**
   * The filter label sits above the list rather than over it, so it only ever
   * takes the height its text needs; the list gets the rest by weight. Hidden
   * entirely while there is no filter text, so it costs the list no space then.
   */
  private View buildList() {
    LinearLayout column = new LinearLayout(this);
    column.setOrientation(LinearLayout.VERTICAL);

    filterLabel = new TextView(this);
    filterLabel.setTextColor(Color.WHITE);
    filterLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, FILTER_LABEL_TEXT_SIZE_SP);
    filterLabel.setSingleLine(true);
    filterLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
    filterLabel.setGravity(Gravity.CENTER_HORIZONTAL);
    filterLabel.setPadding(
        (int) dp(FILTER_LABEL_PAD_H_DP), (int) dp(FILTER_LABEL_PAD_BOTTOM_DP),
        (int) dp(FILTER_LABEL_PAD_H_DP), (int) dp(FILTER_LABEL_PAD_BOTTOM_DP));
    GradientDrawable filterLabelBg = new GradientDrawable();
    filterLabelBg.setCornerRadius(dp(BUTTON_CORNER_DP));
    filterLabelBg.setColor(FILTER_LABEL_BG);
    filterLabel.setBackground(filterLabelBg);
    filterLabel.setVisibility(View.GONE);
    LinearLayout.LayoutParams filterLabelParams =
        new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    // Same left margin as sits between the Info and Map tab buttons.
    filterLabelParams.leftMargin = (int) dp(TAB_GAP_DP);
    filterLabelParams.bottomMargin = (int) dp(FILTER_LABEL_PAD_BOTTOM_DP);
    column.addView(filterLabel, filterLabelParams);

    showList = new ShowListView(this);
    showList.setFilterTextListener(this::updateFilterLabel);
    showList.setActorFilterListener(this::chooseActorFilter);
    // The two actor displays cover the list rather than taking room of their
    // own, so all three share a frame.
    FrameLayout listArea = new FrameLayout(this);
    listArea.addView(showList, matchParent());
    relatedActors = new RelatedActors(this);
    listArea.addView(relatedActors, matchParent());
    showCounts = new ShowCounts(this);
    listArea.addView(showCounts, matchParent());
    column.addView(
        listArea, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    return column;
  }

  private void updateFilterLabel(String text) {
    typedFilterText = text == null ? "" : text;
    refreshFilterLabel();
  }

  /**
   * What filterLabel shows: the actor name while the actor filter is set, else
   * the typed filter text, else nothing. The actor filter takes precedence
   * because everything that sets it clears the typed text first, so the two
   * are never both meant to show at once.
   */
  private void refreshFilterLabel() {
    String text = actorFilterName != null ? actorFilterName : typedFilterText;
    if (text.isEmpty()) {
      filterLabel.setVisibility(View.GONE);
      filterLabel.setText("");
    } else {
      filterLabel.setText(text);
      filterLabel.setVisibility(View.VISIBLE);
    }
  }

  /**
   * What is left in the column once the tabs have moved over the tab pane: the
   * sort group and the filter group, sharing the whole height of the column
   * between them by weight rather than standing at a fixed height. Every button
   * is one share, each group as many shares as it holds buttons, so the two
   * groups keep their proportions while the fixed spacing -- the gap between
   * the groups and the room for their focus borders -- comes off the top first.
   *
   * Both groups keep their own horizontal padding, so a focus border has room
   * without the buttons inside it moving.
   */
  private View buildButtonColumn() {
    buttonColumn = new LinearLayout(this);
    buttonColumn.setOrientation(LinearLayout.VERTICAL);

    sortGroup = buildButtonGroup(SORT_LABELS);
    buttonColumn.addView(sortGroup, shareOfColumn(SORT_LABELS.length));
    filterGroup = buildButtonGroup(FILTER_LABELS);
    buttonColumn.addView(filterGroup, filterGroupParams());
    repaintButtons();
    paintGroups();
    return buttonColumn;
  }

  private LinearLayout.LayoutParams shareOfColumn(float shares) {
    return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, shares);
  }

  /**
   * One stack of buttons in a container of its own, so the group keeps its
   * spacing from the other group whatever the column's height works out to, and
   * so the focus border has something of the group's own to be drawn on.
   */
  private View buildButtonGroup(String[] labels) {
    LinearLayout group = new LinearLayout(this);
    group.setOrientation(LinearLayout.VERTICAL);
    GradientDrawable groupBg = new GradientDrawable();
    groupBg.setCornerRadius(dp(BUTTON_CORNER_DP));
    group.setBackground(groupBg);
    group.setPadding(
        (int) dp(BUTTON_PAD_H_DP),
        (int) dp(GROUP_INSET_DP),
        (int) dp(BUTTON_PAD_H_DP),
        (int) dp(GROUP_INSET_DP));
    for (int i = 0; i < labels.length; i++) {
      LinearLayout.LayoutParams params = shareOfColumn(1f);
      // Between the buttons only: below the last one is the container's own
      // padding.
      if (i < labels.length - 1) params.bottomMargin = (int) dp(COLUMN_BUTTON_GAP_DP);
      addButton(group, labels[i], params);
    }
    return group;
  }

  private LinearLayout.LayoutParams filterGroupParams() {
    LinearLayout.LayoutParams params = shareOfColumn(FILTER_LABELS.length);
    // The container's own top padding is part of the gap between the groups.
    params.topMargin = (int) dp(BUTTON_GROUP_GAP_DP - GROUP_INSET_DP);
    return params;
  }

  private void addButton(LinearLayout parent, String label, LinearLayout.LayoutParams params) {
    TextView view = new TextView(this);
    view.setText(label);
    view.setGravity(Gravity.CENTER);
    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, BUTTON_TEXT_SIZE_SP);
    view.setTypeface(null, android.graphics.Typeface.BOLD);
    view.setSingleLine(true);
    view.setPadding((int) dp(BUTTON_PAD_H_DP), 0, (int) dp(BUTTON_PAD_H_DP), 0);
    GradientDrawable bg = new GradientDrawable();
    bg.setCornerRadius(dp(BUTTON_CORNER_DP));
    view.setBackground(bg);

    buttonItems.put(label, new ButtonItem(label, view));
    buttonOrder.add(label);
    parent.addView(view, params);
  }

  private void repaintButtons() {
    for (String label : buttonOrder) {
      ButtonItem item = buttonItems.get(label);
      if (item != null) item.paint(isButtonActive(label), isCursorOn(label));
    }
  }

  /**
   * Whether a group's cursor is drawn on this button. Only the filter group has
   * one -- the sort buttons are one-of, so the lit button is already saying
   * where up and down are working from and a second outline on it would say
   * nothing more. It is drawn only while the filter group has the focus: where
   * the cursor stands is remembered either way, but an outline on a group that
   * is not taking keys would read as a state of its own.
   */
  private boolean isCursorOn(String label) {
    if (isSortLabel(label)) return false;
    if (area != Area.FILTERS) return false;
    return label.equals(selectedFilter);
  }

  private static boolean isSortLabel(String label) {
    for (String sortLabel : SORT_LABELS) {
      if (sortLabel.equals(label)) return true;
    }
    return false;
  }

  /** The border round each group, which is only there while that group has the focus. */
  private void paintGroups() {
    paintGroup(sortGroup, area == Area.SORTS);
    paintGroup(filterGroup, area == Area.FILTERS);
  }

  private void paintGroup(View group, boolean focused) {
    GradientDrawable bg = (GradientDrawable) group.getBackground();
    bg.setStroke(focused ? (int) dp(GROUP_FOCUS_BORDER_DP) : 0, GROUP_FOCUS_BORDER);
  }

  /**
   * Hands the focus to one of the four areas. The show list is the one that
   * draws nothing of its own for it: its selected card is bordered whenever
   * cardMisc is not.
   */
  private void focusArea(Area next) {
    if (area == next) return;
    area = next;
    showList.setMiscFocused(area == Area.MISC);
    paintGroups();
    // The filter cursor comes and goes with the group's own focus.
    repaintButtons();
  }

  private boolean isButtonActive(String label) {
    if (CLEAR_FILTER_LABEL.equals(label)) return clearFlashing;
    if (activeFilters.contains(label)) return true;
    if (isSortLabel(label)) return label.equals(activeSortLabel());
    return false;
  }

  /** The one sort button that is lit: Custom wins, else whichever order is in force. */
  private String activeSortLabel() {
    if (customOn) return SORT_CUSTOM;
    if (sort == Shows.Sort.WATCHING) return SORT_WATCHED;
    if (sort == Shows.Sort.ADDED) return SORT_ADDED;
    return SORT_ALPHA;
  }

  /**
   * Up or down in the focused sort group: one button either way from the one
   * that is lit, wrapping around at the ends, and switching the list as it
   * goes. There is nothing to confirm afterwards -- only one sort can be on,
   * so landing on a button is choosing it.
   */
  private void stepSort(int direction) {
    String next = stepInGroup(SORT_LABELS, activeSortLabel(), direction);
    if (SORT_CUSTOM.equals(next)) {
      customClick();
      return;
    }
    // Off the Custom list. Whatever else is narrowing the list -- the filter
    // buttons, the typed text, an actor -- stays exactly as it was: leaving
    // Custom is a sort choice and nothing more.
    if (customOn) setCustomOn(false);
    // Watched starts on its top show, the most recently watched; the other
    // sorts keep the selected show.
    Shows.Sort newSort = sortForLabel(next);
    applySort(newSort, newSort != Shows.Sort.WATCHING);
  }

  private static Shows.Sort sortForLabel(String label) {
    if (SORT_WATCHED.equals(label)) return Shows.Sort.WATCHING;
    if (SORT_ADDED.equals(label)) return Shows.Sort.ADDED;
    return Shows.Sort.ALPHA;
  }

  private void applySort(Shows.Sort newSort, boolean keepSelection) {
    sort = newSort;
    showList.setSort(sort, keepSelection);
    repaintButtons();
  }

  private void setCustomOn(boolean on) {
    customOn = on;
    repaintButtons();
  }

  /**
   * Off the Custom list, because something else is narrowing the list now. The
   * settings it came from carried their own sort, so there is no sort of this
   * app's own to fall back to: it goes to the default, Watched.
   */
  private void dropCustom(boolean keepSelection) {
    if (!customOn) return;
    Log.i(TAG, "custom off");
    setCustomOn(false);
    applySort(Shows.Sort.WATCHING, keepSelection);
  }

  /**
   * Custom on: the show list tv-srvr worked out from the shared settings, which
   * it keeps on disk, so the button is always there to be turned on.
   */
  private void customClick() {
    fetchCustomOrder(
        (names, selectedShow) -> {
          // Nothing else is turned off to make room for it: the custom order is
          // the whole list while it is on, so the filter buttons, the typed text
          // and any actor sit inert until it comes off again.
          showList.setCustomOrder(names, selectedShow);
          setCustomOn(true);
          Log.i(TAG, "custom on: " + names.size() + " shows, selected " + selectedShow);
        });
  }

  /**
   * tv-srvr's push, sent the moment the web client's Send button saves new
   * shared settings -- the only thing that can change them, so nothing here
   * polls for it. Ignored unless Custom is the sort in force.
   */
  private void customChanged() {
    Log.i(TAG, "shared settings push, customOn=" + customOn);
    if (!customOn) return;
    fetchCustomOrder(
        (names, selectedShow) -> {
          if (!customOn) return;
          showList.setCustomOrder(names, selectedShow);
          Log.i(TAG, "custom re-applied: " + names.size() + " shows, selected " + selectedShow);
        });
  }

  private interface CustomOrderCallback {
    void onNames(List<String> names, String selectedShow);
  }

  private void fetchCustomOrder(CustomOrderCallback callback) {
    new Thread(
            () -> {
              try {
                JSONObject res = new JSONObject(Http.get(SHARED_FILTER_SHOWS_URL));
                JSONArray arr = res.optJSONArray("names");
                List<String> names = new ArrayList<>();
                for (int i = 0; arr != null && i < arr.length(); i++) {
                  names.add(arr.optString(i, ""));
                }
                Object rawSelected = res.opt("selectedShow");
                String selectedShow = (rawSelected instanceof String) ? (String) rawSelected : null;
                ui.post(() -> callback.onNames(names, selectedShow));
              } catch (Exception e) {
                Log.e(TAG, "custom show list fetch failed: " + e);
              }
            },
            "custom-fetch")
        .start();
  }

  /**
   * The button answers on this frame and the list follows on the next one.
   * Re-filtering is a rebuild of a column of hundreds of cards -- Trash worst
   * of all, since it brings in every show outside the library -- and doing it
   * first holds up the very frame the button would have turned blue on.
   *
   * Nothing else is turned off to let the button through: while Custom or an
   * actor is on, that is the list, and the button lights up but narrows
   * nothing until whichever of them it is comes off.
   */
  private void toggleFilter(String label) {
    if (activeFilters.contains(label)) activeFilters.remove(label);
    else activeFilters.add(label);
    repaintButtons();
    boolean slow = TRASH_FILTER_LABEL.equals(label);
    if (slow) { trashAt = SystemClock.uptimeMillis(); Log.i(TAG, "trash timing: activated"); }
    if (slow) startShowsLoading(TRASH_WAIT_LABEL);
    ui.postDelayed(
        () -> {
          if (slow) Log.i(TAG, "trash timing: setActiveFilters in +" + since());
          showList.setActiveFilters(activeFilters);
          if (slow) Log.i(TAG, "trash timing: setActiveFilters out +" + since());
          if (slow) endShowsLoadingWhenDrawn();
        },
        slow ? LOADING_HEAD_START_MS : 0);
  }

  /** The list is being rebuilt: say so, and let no key through until it is not. */
  private void startShowsLoading(String label) {
    showsLoading = true;
    loadingLabel.setText(label);
    loadingLabel.setVisibility(View.VISIBLE);
  }

  /**
   * The shows are not up when setActiveFilters returns. The column has its new
   * children by then, but measuring and laying out hundreds of cards is the
   * pass after this one, and drawing them the pass after that -- so this waits
   * for the pre-draw, which is the end of the layout, and then posts, which is
   * the end of the draw that follows it. Ending any earlier left the toast
   * gone a second before the list it was standing in for arrived.
   */
  private void endShowsLoadingWhenDrawn() {
    ViewTreeObserver observer = showList.getViewTreeObserver();
    observer.addOnPreDrawListener(
        new ViewTreeObserver.OnPreDrawListener() {
          @Override
          public boolean onPreDraw() {
            showList.getViewTreeObserver().removeOnPreDrawListener(this);
            Log.i(TAG, "trash timing: preDraw +" + since());
            showList.post(
                () -> {
                  Log.i(TAG, "trash timing: afterDraw +" + since());
                  endShowsLoading();
                });
            return true;
          }
        });
  }

  private void endShowsLoading() {
    showsLoading = false;
    loadingLabel.setVisibility(View.GONE);
  }

  /**
   * Whether this key is one the show list answers, and so one there is no
   * answering while the list is being rebuilt. Back and the rest still work,
   * and so does every key while a video is up over the list (a movie plays at
   * once, list or no list).
   */
  private boolean blockedWhileLoading(String key) {
    return !video.isOpen()
        && ("ok".equals(key)
            || "info".equals(key)
            || "up".equals(key)
            || "down".equals(key)
            || "left".equals(key)
            || "right".equals(key));
  }

  /**
   * The Clear button: every way the show list can be narrowed, all at once.
   * The sort is not one of them -- Custom included, which stays on and stays
   * the list being shown.
   */
  private void clearAllFilters() {
    applyActorFilter(null);
    activeFilters.clear();
    showList.setActiveFilters(activeFilters);
    clearTextFilter();
    repaintButtons();
  }

  /**
   * The set coming on: the screen a fresh start shows. Every filter comes off,
   * the sort goes to Watched with its top show, the most recently watched,
   * selected, cardMisc and the actor displays close, and the show list has the
   * focus.
   */
  private void resetUi() {
    relatedActors.close();
    showCounts.close();
    clearAllFilters();
    selectedFilter = CLEAR_FILTER_LABEL;
    if (customOn) setCustomOn(false);
    applySort(Shows.Sort.WATCHING, false);
    focusArea(Area.LIST);
  }

  /**
   * The filter text goes with the list it was narrowing, so anything that
   * replaces that list clears it -- on the phone's input screen as well, which
   * is holding the same string.
   */
  private void clearTextFilter() {
    showList.setFilter("");
    sendToPhone(CtrlServer.MSG_CLEAR_FILTER);
  }

  /** Silent while tvapp is off screen: the ctrl socket is bound only in front. */
  private void sendToPhone(String message) {
    if (ctrlServer != null) ctrlServer.send(message);
  }

  @Override
  public void onVideoError(String text) {
    showBigCenterToast(text);
  }

  /** The remote's subtitle panel follows the video's tracks as they change. */
  @Override
  public void onSubtitles(JSONObject list) {
    sendToPhone(CtrlServer.MSG_SUBTITLES + "," + list);
  }

  @Override
  public void onSubtitlesWanted() {
    ui.post(() -> sendToPhone(CtrlServer.MSG_SUBTITLES + "," + video.subtitleList()));
  }

  @Override
  public void onSelectSubtitle(int index) {
    ui.post(() -> video.selectSubtitle(index));
  }

  @Override
  public void onSubOffset(double sec) {
    ui.post(() -> video.subOffset(sec));
  }

  @Override
  public void onApplySubOffset() {
    ui.post(video::applySubOfs);
  }

  @Override
  public void onSyncSubs() {
    ui.post(video::syncSubs);
  }

  @Override
  public void onNextAudio() {
    ui.post(video::nextAudio);
  }

  /**
   * The phone's Shows button, held, opens its own show pane on whatever show is
   * active here, so the phone is told the name on every change and again as
   * soon as it connects.
   */
  private void sendActiveShow() {
    if (activeShowName == null) return;
    sendToPhone(CtrlServer.MSG_ACTIVE_SHOW + "," + activeShowName);
    sendToPhone(CtrlServer.MSG_ACTIVE_HIDDEN + "," + (activeShowHidden ? "1" : "0"));
  }

  /**
   * The Actors cardMisc picking an actor: every other way the list was narrowed
   * comes off first, exactly as the Clear button takes them off, and the actor
   * name goes up over the list in their place. Null is that filter coming back
   * off again, which the ok key does on its way to the next cardMisc.
   *
   * The selection is kept: the actor chosen comes from the selected show's own
   * cast, so that show is in the narrowed list and stays the one cardMisc is
   * showing.
   */
  private void chooseActorFilter(String actorName) {
    if (actorName == null) {
      applyActorFilter(null);
      return;
    }
    dropCustom(true);
    activeFilters.clear();
    showList.setActiveFilters(activeFilters);
    clearTextFilter();
    applyActorFilter(actorName);
    repaintButtons();
  }

  /** Sets the actor filter on the show list and keeps filterLabel in step. */
  private void applyActorFilter(String actorName) {
    showList.setActorFilter(actorName);
    actorFilterName = actorName;
    refreshFilterLabel();
  }

  private void onShowSelected(Shows.Show show) {
    activeShowName = show.name;
    activeShowHidden = show.hiddenFromRow;
    sendActiveShow();
    TrailerList.settle(show, () -> showList.onTrailersReady(show));
  }

  private String since() {
    return (SystemClock.uptimeMillis() - trashAt) + "ms";
  }

  private LinearLayout.LayoutParams column(float fraction, float leftMargin) {
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, fraction);
    params.leftMargin = (int) leftMargin;
    return params;
  }

  private FrameLayout.LayoutParams matchParent() {
    return new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
  }

  private float dp(float value) {
    return TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
  }

  /** One button either way, wrapping around at the ends of the group. */
  private void stepSelectedFilter(int direction) {
    selectedFilter = stepInGroup(FILTER_LABELS, selectedFilter, direction);
    repaintButtons();
  }

  /** The label one step either way, wrapping around at the ends of the group. */
  private static String stepInGroup(String[] labels, String current, int direction) {
    int index = 0;
    for (int i = 0; i < labels.length; i++) {
      if (labels[i].equals(current)) index = i;
    }
    int next = ((index + direction) % labels.length + labels.length) % labels.length;
    return labels[next];
  }

  private final Runnable clearFlashEnd =
      () -> {
        clearFlashing = false;
        repaintButtons();
      };

  /**
   * The ok key on the button the group's cursor is on: Clear resets everything
   * and lights up for a moment, the rest toggle and stay lit while they are on.
   */
  private void activateSelectedFilter() {
    if (CLEAR_FILTER_LABEL.equals(selectedFilter)) {
      clearAllFilters();
      clearFlashing = true;
      ui.postDelayed(clearFlashEnd, CLEAR_FLASH_MS);
      repaintButtons();
    } else {
      toggleFilter(selectedFilter);
    }
  }

  /**
   * The Shows key: back to a clean screen. The show list has the focus and
   * nothing else does, and the selected card is back on its description with
   * the episode card and any trailer gone.
   *
   * The list itself is left exactly as it was found -- the sort, the filter
   * buttons, the typed text and any actor. This key is about what is on the
   * screen, not about what is in the list; the Clear button is the one that
   * takes narrowings off.
   */
  private void clearScreenState() {
    video.close();
    if (player.isPlaying()) player.close();
    relatedActors.close();
    showCounts.close();
    // The actor filter is a list to browse like any other, and this key is the
    // way back to the plain one, so it comes off here as it does on back.
    applyActorFilter(null);
    area = Area.LIST;
    showList.setMiscFocused(false);
    paintGroups();
    repaintButtons();
  }

  /**
   * The ok key on something to play, and tv-tv's own play command: a trailer
   * under cardMisc's cursor, the episode under it, or -- with the show list
   * focused -- the selected show itself, from its next-up episode.
   */
  private void playClick() {
    // The Play key over a video pauses and resumes it, as ok does.
    if (video.isOpen()) {
      video.key("ok", false);
      return;
    }
    String trailerUrl = showList.focusedTrailerUrl();
    if (trailerUrl != null) {
      player.play(trailerUrl);
      return;
    }
    Shows.Show show = showList.getSelected();
    if (show == null) return;
    if (showList.hasEpisodeFocus()) {
      // A named episode gets past tv-srvr's own next-up choice, so the show's
      // readiness does not come into it; one with no file comes back with no
      // url and says so.
      playVideo(show, showList.focusedSeasonNumber(), showList.focusedEpisodeNumber());
      return;
    }
    if (!show.hasFile) {
      showBigCenterToast(NO_FILE_TOAST);
      return;
    }
    if (show.notReady) {
      showBigCenterToast(NOT_READY_TOAST);
      return;
    }
    playVideo(show, -1, -1);
  }

  // Same as playClick's episode-focused branch, but the episode comes from
  // tv-tv (the map pane's TV button) instead of an on-screen cursor.
  private void playSelectedEpisode(int season, int episode) {
    Shows.Show show = showList.getSelected();
    if (show == null) return;
    playVideo(show, season, episode);
  }

  /**
   * Plays the episode's file in tvapp's own player straight off nginx.
   * tv-srvr picks the episode (the named one, else
   * next-up when season is -1) and hands back its url and where to start,
   * with url null when there is no file.
   */
  private void playVideo(Shows.Show show, int season, int episode) {
    new Thread(
            () -> {
              JSONObject resp;
              try {
                String query =
                    "?showName="
                        + URLEncoder.encode(show.name, "UTF-8")
                        + (season < 0 ? "" : "&season=" + season + "&episode=" + episode);
                resp = new JSONObject(Http.get(PLAY_URL_URL + query));
              } catch (Exception e) {
                Log.e(TAG, "getPlayUrl failed for " + show.name + ": " + e);
                return;
              }
              ui.post(
                  () -> {
                    if (resp.isNull("url")) {
                      showBigCenterToast(NO_FILE_TOAST);
                      return;
                    }
                    video.play(resp, show);
                  });
            },
            "play-url")
        .start();
  }

  /**
   * A toast that stands out more than the ordinary small one in the corner --
   * these name a show state, not just a missed key press, and are read across
   * a room. Text size doubles via a span rather than a custom view, which
   * Android restricts for background apps; tvapp is always foreground.
   */
  private void showBigCenterToast(String message) {
    SpannableString text = new SpannableString(message);
    text.setSpan(new RelativeSizeSpan(TOAST_TEXT_SCALE), 0, text.length(), 0);
    Toast toast = Toast.makeText(this, text, Toast.LENGTH_LONG);
    toast.setGravity(Gravity.CENTER, 0, 0);
    toast.show();
  }

  private void bumpKeepAwake() {
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    ui.removeCallbacks(clearKeepAwake);
    ui.postDelayed(clearKeepAwake, KEEP_AWAKE_IDLE_MS);
  }

  private final Runnable clearKeepAwake =
      () -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

  // Whether the last fresh press landed on a video. A held key belongs to what
  // it started on: once a video ends under the hold (a seek held past the end)
  // or opens under it, its repeats are dropped rather than steering whatever
  // is on screen now. A held down over a video is one press, since down
  // toggles its time bar.
  private boolean holdOnVideo;

  private boolean strayRepeat(String key, boolean repeat) {
    if (!repeat) holdOnVideo = video.isOpen();
    return repeat && (holdOnVideo != video.isOpen() || video.isOpen() && "down".equals(key));
  }

  @Override
  public void onRemoteKey(String key, boolean repeat) {
    if (showsLoading && blockedWhileLoading(key)) return;
    ui.post(
        () -> {
          bumpKeepAwake();
          // A press is the user stopping a hold whose key-up never came.
          if (!repeat) stopHeld();
          if (!strayRepeat(key, repeat)) handleRemoteKey(key, repeat);
        });
  }

  // A remote's left/right held away from a video (kh): the remote sends no
  // repeats, so they are made here, every HELD_REPEAT_MS until its key-up, a
  // press, or its socket closing.
  private static final long HELD_REPEAT_MS = 120;
  private String heldKey;
  private final Runnable heldRepeat =
      new Runnable() {
        @Override
        public void run() {
          if (heldKey == null) return;
          if (strayRepeat(heldKey, true)) {
            heldKey = null;
            return;
          }
          handleRemoteKey(heldKey, true);
          ui.postDelayed(this, HELD_REPEAT_MS);
        }
      };

  private void stopHeld() {
    heldKey = null;
    ui.removeCallbacks(heldRepeat);
  }

  @Override
  public void onRemoteKeyHold(String key) {
    if (showsLoading && blockedWhileLoading(key)) return;
    ui.post(
        () -> {
          bumpKeepAwake();
          if (strayRepeat(key, true)) return;
          if (video.isOpen()) {
            video.hold(key);
            return;
          }
          stopHeld();
          heldKey = key;
          heldRepeat.run();
        });
  }

  @Override
  public void onRemoteGone() {
    ui.post(
        () -> {
          stopHeld();
          video.dropHold();
        });
  }

  @Override
  public void onRemoteKeyUp(String key, long heldMs) {
    ui.post(
        () -> {
          if (key.equals(heldKey)) stopHeld();
          video.keyUp(key, heldMs);
        });
  }

  @Override
  public void onRemoteKeyLetter(String key) {
    if (showsLoading && blockedWhileLoading(key)) return;
    ui.post(
        () -> {
          bumpKeepAwake();
          // Letter skip only ever comes out of a hold.
          if (!strayRepeat(key, true)) handleRemoteKeyLetter(key);
        });
  }

  @Override
  public void onBack() {
    ui.post(
        () -> {
          bumpKeepAwake();
          handleBack();
        });
  }

  @Override
  public void onPlay() {
    ui.post(
        () -> {
          bumpKeepAwake();
          // Waits its turn behind a select the list has not arrived for yet,
          // rather than playing whatever (if anything) is selected now.
          if (pendingSelectName != null) {
            pendingPlay = true;
            return;
          }
          playClick();
        });
  }

  /** tv-tv's pause: a video that is up and playing pauses; anything else stays. */
  @Override
  public void onPauseVideo() {
    ui.post(video::pause);
  }

  /**
   * The remote's hide key, which acts on whatever the screen is on: the episode
   * under the map's cursor, else the selected show. The remote cannot tell
   * which, so it sends the press and this decides.
   */
  @Override
  public void onHideKey() {
    ui.post(
        () -> {
          bumpKeepAwake();
          if (showList.hasEpisodeFocus()) toggleFocusedEpisodeWatched();
          else hideSelectedShow();
        });
  }

  /**
   * The map's watched key. The cell is redrawn from this app's own copy of the
   * record first and tv-srvr told after, so the mark lands under the key; the
   * reload that tv-srvr's notification brings a moment later then confirms it.
   */
  private void toggleFocusedEpisodeWatched() {
    Shows.Show show = showList.getSelected();
    int season = showList.focusedSeasonNumber();
    int episode = showList.focusedEpisodeNumber();
    if (show == null || season < 0 || episode < 1) return;
    Boolean watched = showList.toggleFocusedEpisodeWatched();
    if (watched == null) return;
    String body;
    try {
      body =
          new JSONObject()
              .put("name", show.name)
              .put("season", season)
              .put("episode", episode)
              .put("watched", watched.booleanValue())
              .toString();
    } catch (JSONException e) {
      Log.e(TAG, "watched body failed for " + show.name + ": " + e);
      return;
    }
    new Thread(
            () -> {
              try {
                Http.postJson(SET_EPISODE_WATCHED_URL, body);
              } catch (Exception e) {
                Log.e(TAG, "set watched failed for " + show.name + ": " + e);
              }
            },
            "set-watched")
        .start();
  }

  /**
   * Hide or unhide the selected show, the toggle the web client's info pane
   * Hide button calls. A hidden show is done with, so the list moves on from
   * it; unhiding leaves the selection where it is.
   */
  private void hideSelectedShow() {
    Shows.Show show = showList.getSelected();
    if (show != null) toggleHidden(show);
  }

  /**
   * The hide key's long press: unhides the show the key last hid, whatever is
   * selected now. Nothing when the last thing it did was not a hide.
   */
  @Override
  public void onUnhideKey() {
    ui.post(
        () -> {
          bumpKeepAwake();
          if (lastHidden != null) toggleHidden(lastHidden);
        });
  }

  private void toggleHidden(Shows.Show show) {
    String body;
    try {
      body = new JSONObject().put("name", show.name).toString();
    } catch (JSONException e) {
      Log.e(TAG, "hide body failed for " + show.name + ": " + e);
      return;
    }
    new Thread(
            () -> {
              String action = "";
              try {
                action = new JSONObject(Http.postJson(HIDE_SHOW_URL, body)).optString("action", "");
              } catch (Exception e) {
                Log.e(TAG, "hide failed for " + show.name + ": " + e);
                return;
              }
              boolean hidden = "hidden".equals(action);
              if (!hidden && !"unhidden".equals(action)) return;
              ui.post(
                  () -> {
                    show.hiddenFromRow = hidden;
                    lastHidden = hidden ? show : null;
                    if (hidden) showList.onShowHidden();
                    else showList.onShowUnhidden(show.name);
                    // The label follows the selection: a hide that moved it on
                    // leaves the label to the show moved to.
                    Shows.Show selected = showList.getSelected();
                    if (selected != null && selected.name.equals(show.name)) {
                      activeShowHidden = hidden;
                      sendActiveShow();
                    }
                  });
            },
            "hide-show")
        .start();
  }

  @Override
  public void onClearState() {
    ui.post(
        () -> {
          bumpKeepAwake();
          // Shows means a clean tvapp screen, so the camera comes off on the
          // way.
          // SHOWS rather than BACK so tv-tv clears the view without putting a
          // paused show up over the list.
          if (cam.isShowing()) cam.close(CamOverlay.CloseReason.SHOWS);
          clearScreenState();
        });
  }

  @Override
  public void onExit() {
    ui.post(this::finishAndRemoveTask);
  }

  @Override
  public void onFilter(String text) {
    ui.post(
        () -> {
          bumpKeepAwake();
          dropCustom(false);
          applyActorFilter(null);
          showList.setFilter(text);
        });
  }

  @Override
  public void onSelectShow(String name) {
    ui.post(
        () -> {
          Log.i(TAG, "sel trace: onSelectShow " + name + " loaded=" + (showsLoadedAt != 0));
          if (showsLoadedAt == 0) {
            pendingSelectName = name;
            return;
          }
          showList.selectByName(name);
        });
  }

  // tv-tv's map-pane TV button: sent right after an onSelectShow, so it plays
  // that one episode instead of the show's own next-up pick.
  @Override
  public void onPlayEpisode(int season, int episode) {
    ui.post(
        () -> {
          bumpKeepAwake();
          if (pendingSelectName != null) {
            pendingPlaySeason = season;
            pendingPlayEpisode = episode;
            pendingPlay = true;
            return;
          }
          playSelectedEpisode(season, episode);
        });
  }

  /**
   * The local pane's TV button on a movie: it plays at once over whatever is
   * up, without waiting on the list, and Back closes it to the list.
   */
  @Override
  public void onPlayMovie(String url, double fps, int res) {
    ui.post(
        () -> {
          bumpKeepAwake();
          if (player.isPlaying()) player.close();
          video.playMovie(url, fps, res);
        });
  }

  @Override
  public void onCustomChanged() {
    ui.post(this::customChanged);
  }

  /**
   * A live camera over the whole screen, on tv-tv's instruction. Nothing about
   * the video is this app's business — the url is a page that plays it, picks
   * its own codec, and reports its own health to the server that served it.
   * See CamOverlay.
   */
  @Override
  public void onShowCam(String url) {
    ui.post(
        () -> {
          bumpKeepAwake();
          // The show does not run on under the camera; it picks up again when
          // the camera comes off.
          if (!cam.isShowing()) videoPausedForCam = video.pause();
          cam.show(url);
        });
  }

  /** tv-tv taking the camera back off, so nothing here needs to report it. */
  @Override
  public void onHideCam() {
    ui.post(() -> cam.close(CamOverlay.CloseReason.TOLD));
  }

  /**
   * Every close of the camera: the video it paused picks up again -- unless the
   * Shows key closed it, which closes the video too -- and a close tv-tv did not
   * ask for is reported to it.
   */
  private void onCamClosed(CamOverlay.CloseReason reason) {
    if (videoPausedForCam && reason != CamOverlay.CloseReason.SHOWS) video.resume();
    videoPausedForCam = false;
    if (reason != CamOverlay.CloseReason.TOLD) reportCamDismissed(reason);
  }

  /**
   * The camera came off here rather than on tv-tv's instruction, so tv-tv is
   * told: it is holding the view. Its stop route is the same one hvac2 calls,
   * which means one teardown path rather than two. restore:false for the Shows
   * key, which means a clean tvapp screen.
   */
  private void reportCamDismissed(CamOverlay.CloseReason reason) {
    final String body =
        reason == CamOverlay.CloseReason.SHOWS ? "{\"restore\":false}" : "{}";
    new Thread(
            () -> {
              try {
                Http.postJson(CAM_STOP_URL, body);
              } catch (Exception e) {
                Log.e(TAG, "cam dismissed report failed: " + e);
              }
            },
            "cam-dismissed")
        .start();
  }

  @Override
  public void onPhoneConnected() {
    ui.post(this::sendActiveShow);
  }

  @Override
  protected void onDestroy() {
    unregisterReceiver(screenOn);
    ui.removeCallbacks(clearKeepAwake);
    ui.removeCallbacks(clearFlashEnd);
    super.onDestroy();
  }

  /**
   * One level out: close a playing trailer, drop an actor filter, hand the
   * focus back to the show list. At the top it leaves tvapp for the tv's home
   * screen.
   *
   * cardMisc is one level however deep into it the screen is -- the episode
   * card included -- so this key comes out of the whole of it at once, back to
   * the show list.
   *
   * An actor filter is its own level: it comes off on its own, leaving every
   * other selected filter in place, and nothing else about the screen changes.
   */
  private void handleBack() {
    // First, and unconditionally: while a camera is up it is the only thing on
    // the screen, so Back means "take it off" and nothing else.
    if (cam.isShowing()) {
      cam.close(CamOverlay.CloseReason.BACK);
      return;
    }
    // A video closes back to the list.
    if (video.isOpen()) {
      video.close();
      return;
    }
    if (player.isPlaying()) {
      player.close();
      return;
    }
    ActorOverlay overlay = openOverlay();
    if (overlay != null) {
      overlay.close();
      return;
    }
    if (area != Area.LIST) {
      focusArea(Area.LIST);
      return;
    }
    if (actorFilterName != null) {
      applyActorFilter(null);
      return;
    }
    // Typed filter text shown over the list comes off before tvapp is left.
    if (!typedFilterText.isEmpty()) {
      clearTextFilter();
      return;
    }
    if (showList.selectTop()) return;
    startActivity(
        new Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
  }

  private void handleRemoteKey(String key) {
    handleRemoteKey(key, false);
  }

  // repeat: an auto-repeat of a held key, not a press. Only a video cares.
  private void handleRemoteKey(String key, boolean repeat) {
    // A camera has nothing to steer, so every key is swallowed rather than
    // moving a list nobody can see underneath it. Back is not here: it comes
    // in on its own path, and handleBack closes the overlay.
    if (cam.isShowing()) return;
    // The remotes' Skip: the intro skip of a playing video, nothing without one.
    if ("skip".equals(key)) {
      if (video.isOpen()) video.key("skip", false);
      return;
    }
    // The remotes' held Apps: the video reopens where it is, edited subtitles and all.
    if ("reload".equals(key)) {
      if (video.isOpen()) video.reload();
      return;
    }
    // While a video is up the keys are its own (see VideoPlayer.key); Back and
    // the Shows key come in on their own paths and close it. Keys it has no
    // use for are swallowed so they cannot move the hidden list underneath.
    if (video.isOpen()) {
      video.key(key, repeat);
      return;
    }
    if (player.isPlaying()) {
      // While the video owns the screen the keys are the video's: ok pauses
      // and resumes, left seeks. Right is the way back
      // out, the same key that started the video. The rest are swallowed so
      // they cannot move hidden tvapp focus underneath.
      if ("right".equals(key)) player.close();
      else player.key(key);
      return;
    }
    // An actor display covers the list, so while one is up the keys are its
    // own: the arrows walk it, ok narrows the list to the actor under its
    // cursor if it has one, the three focus keys take it away and go on to
    // their own area, and the rest do nothing at all. The key that opened it
    // is one of the arrows from here on. Back is not here: it comes in as its
    // own message, and handleBack closes these the same way.
    ActorOverlay overlay = openOverlay();
    if (overlay != null) {
      if (isArrowKey(key)) {
        overlay.arrowKey(key);
        return;
      }
      if ("ok".equals(key)) {
        chooseOverlayActor(overlay);
        return;
      }
      if (!"sort".equals(key) && !"filter".equals(key) && !"info".equals(key)) return;
      overlay.close();
    }
    // The three focus keys, each answered wherever the focus happens to be:
    // they are the one way into their area, and so also the way out of every
    // other one. Info is the exception, and only once cardMisc already has the
    // focus, where it goes on rotating cardMisc's modes. Once already in the
    // sort/filter area, clicking that same key again steps it, same as down.
    if ("sort".equals(key)) {
      if (area == Area.SORTS) sortAreaKey("down");
      else focusArea(Area.SORTS);
      return;
    }
    if ("filter".equals(key)) {
      if (area == Area.FILTERS) filterAreaKey("down");
      else focusArea(Area.FILTERS);
      return;
    }
    if ("info".equals(key) && area != Area.MISC) {
      focusArea(Area.MISC);
      return;
    }
    if (area == Area.SORTS) sortAreaKey(key);
    else if (area == Area.FILTERS) filterAreaKey(key);
    else if (area == Area.MISC) miscAreaKey(key);
    else listAreaKey(key);
  }

  /**
   * The show list has the focus: up and down move the selection, ok plays the
   * show it is on, and right hands the focus to the selected card's cardMisc.
   * Left does nothing -- the button groups have their own keys to reach them
   * with.
   */
  private void listAreaKey(String key) {
    if ("up".equals(key)) showList.moveSelection(-1);
    else if ("down".equals(key)) showList.moveSelection(+1);
    else if ("right".equals(key)) focusArea(Area.MISC);
    else if ("ok".equals(key)) playClick();
  }

  /**
   * The sort group has the focus: up and down switch the sort, and right hands
   * the focus back to the show list. Left does nothing -- there is nothing to
   * the left of the button column.
   */
  private void sortAreaKey(String key) {
    if ("up".equals(key)) stepSort(-1);
    else if ("down".equals(key)) stepSort(+1);
    else if ("right".equals(key)) focusArea(Area.LIST);
  }

  /**
   * The filter group has the focus: up and down move its cursor, ok works the
   * button under it, and right hands the focus back to the show list.
   */
  private void filterAreaKey(String key) {
    if ("up".equals(key)) stepSelectedFilter(-1);
    else if ("down".equals(key)) stepSelectedFilter(+1);
    else if ("ok".equals(key)) activateSelectedFilter();
    else if ("right".equals(key)) focusArea(Area.LIST);
  }

  /**
   * cardMisc has the focus: info moves it on to the next mode, ok opens
   * whatever the mode has under its cursor, and the arrow keys move inside it.
   */
  private void miscAreaKey(String key) {
    // Left out of the episode card: the card is the deepest cardMisc goes, so
    // the key that comes out of it is answered before the one underneath it
    // that would step the episode.
    if ("left".equals(key) && showList.closeEpisodeCard()) return;
    // Down over the cast strip, which has nothing else to move: everyone the
    // actor under the cursor keeps turning up with, over the list.
    if ("down".equals(key) && showList.isActorFocused()) {
      openRelatedActors();
      return;
    }
    // Up over the same strip: who is in the most shows, over the list. Not
    // while the list is already narrowed to one actor -- that is a list to
    // browse, and this would cover it with a ranking of everyone.
    if ("up".equals(key) && showList.isActorFocused() && actorFilterName == null) {
      showCounts.open(showList.getShows());
      return;
    }
    if ("info".equals(key)) showList.infoInCardMisc();
    else if ("ok".equals(key)) openInCardMisc();
    else if ("up".equals(key)) showList.moveInCardMisc(-1, true);
    else if ("down".equals(key)) showList.moveInCardMisc(+1, true);
    else if ("left".equals(key) && showList.isMiscDescMode()) focusArea(Area.LIST);
    else if ("left".equals(key)) showList.moveInCardMisc(-1, false);
    else if ("right".equals(key)) showList.moveInCardMisc(+1, false);
  }

  /** Every actor who shares more than one show with the one under the cursor. */
  private void openRelatedActors() {
    String name = showList.focusedActorName();
    if (name == null) return;
    relatedActors.open(showList.getShows(), name);
  }

  /** Whichever of the two actor displays is over the list, or null for neither. */
  private ActorOverlay openOverlay() {
    if (relatedActors.isOpen()) return relatedActors;
    if (showCounts.isOpen()) return showCounts;
    return null;
  }

  /**
   * The ok key on a display that has a cursor: the list narrowed to the actor
   * under it, which is the same filter the cast strip in cardMisc puts on, and
   * behaves the same way from here on. The display has served its purpose, so
   * it comes off to leave the narrowed list on screen.
   */
  private void chooseOverlayActor(ActorOverlay overlay) {
    String name = overlay.focusedActorName();
    if (name == null) return;
    overlay.close();
    chooseActorFilter(name);
    focusArea(Area.LIST);
  }

  private static boolean isArrowKey(String key) {
    return "up".equals(key) || "down".equals(key) || "left".equals(key) || "right".equals(key);
  }

  /**
   * The part of opening a cardMisc item that is not cardMisc's own: starting
   * a player, and taking the focus back to the show list the actor filter has just
   * narrowed.
   */
  private void openInCardMisc() {
    ShowListView.OpenResult result = showList.openFocused();
    if (result == ShowListView.OpenResult.PLAY) playClick();
    else if (result == ShowListView.OpenResult.ACTOR) focusArea(Area.LIST);
  }

  /**
   * The skip variant of up/down, sent once a held key has been auto-repeating
   * fast long enough to enter skip mode. Alphabetical is the one order a show's
   * first letter says where it is in, so it is the one order that skips by
   * letter; the rest skip by page instead.
   *
   * There is nothing to skip through anywhere but the show list, so a hold
   * over one of the other areas is just the key held down.
   */
  private void handleRemoteKeyLetter(String key) {
    if (player.isPlaying() || video.isOpen()) return;
    boolean up = "up".equals(key);
    boolean down = "down".equals(key);
    if (!up && !down || area != Area.LIST) {
      handleRemoteKey(key);
      return;
    }
    int direction = up ? -1 : +1;
    if (showList.isAlphaOrder()) showList.moveSelectionByLetter(direction);
    else showList.moveSelectionByPage(direction);
  }

  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    String key = remoteKeyFromKeyCode(event.getKeyCode());
    if (key == null) return super.dispatchKeyEvent(event);
    if (event.getAction() == KeyEvent.ACTION_DOWN) {
      bumpKeepAwake();
      if ("back".equals(key)) handleBack();
      else if ((!showsLoading || !blockedWhileLoading(key))
          && !strayRepeat(key, event.getRepeatCount() > 0))
        handleRemoteKey(key, event.getRepeatCount() > 0);
    } else if (event.getAction() == KeyEvent.ACTION_UP) video.keyUp(key, -1);
    return true;
  }

  private String remoteKeyFromKeyCode(int keyCode) {
    switch (keyCode) {
      case KeyEvent.KEYCODE_DPAD_UP:
        return "up";
      case KeyEvent.KEYCODE_DPAD_DOWN:
        return "down";
      case KeyEvent.KEYCODE_DPAD_LEFT:
        return "left";
      case KeyEvent.KEYCODE_DPAD_RIGHT:
        return "right";
      case KeyEvent.KEYCODE_DPAD_CENTER:
      case KeyEvent.KEYCODE_ENTER:
      case KeyEvent.KEYCODE_NUMPAD_ENTER:
        return "ok";
      case KeyEvent.KEYCODE_BACK:
        return "back";
      default:
        return null;
    }
  }

  /** The four things the keys can be talking to, one of them at a time. */
  private enum Area {
    LIST,
    SORTS,
    FILTERS,
    MISC
  }

  private class ButtonItem {
    final String label;
    final TextView view;

    ButtonItem(String label, TextView view) {
      this.label = label;
      this.view = view;
    }

    void paint(boolean active, boolean selected) {
      GradientDrawable bg = (GradientDrawable) view.getBackground();
      bg.setColor(active ? BUTTON_ACTIVE_BG : BUTTON_INACTIVE_BG);
      bg.setStroke(
          selected ? (int) dp(BUTTON_SELECTED_BORDER_DP) : 0, BUTTON_SELECTED_BORDER);
      view.setTextColor(active ? BUTTON_ACTIVE_TEXT : BUTTON_INACTIVE_TEXT);
    }
  }
}
