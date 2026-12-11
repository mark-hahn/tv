# Architecture

How the code is laid out, the main flows between its parts, and the gotchas
the code doesn't make obvious. The rules for working here are in CLAUDE.md;
a "see Media disk" points at its section of that name. Three areas keep
their gotchas in notes of their own:

- `.claude/subtitles.md`: read before changing anything about subtitles
  (sidecars, `subs.db`, OpenSubtitles, vetting, glued words, players' subs).
- `.claude/tvapp.md`: read before changing tvapp, the remotes' tvapprc mode,
  tv-tv's bridge or the scrub stills.
- `.claude/phone-apk.md`: read before installing the phone remote on phones
  that are not on the laptop's cable.

## Layout

- pm2 on hahnca.com runs the servers (`ecosystem.config.cjs`):
  - `apps/srvr` (tv-srvr, `index.js`): the show data (`data/tvdb.db`), the
    `/api` the web client and the players use, the library sweep, the flexget
    runs (it writes `config/config.yml` from the pickups), subtitles, stills,
    the browser player and the websocket pushes.
  - `apps/api` (tv-api): torrent search (IPTorrents, TorrentLeech, public
    indexes), download requests to qbt, the browse pane's `tvmaze.sqlite`.
    All TL/IPT traffic goes through the usb server.
  - `apps/down` (tv-down): downloads from the usb server into the library.
  - `apps/tv` (tv-tv): TV control and the tvapprc bridge.
  - `apps/watchdog` (tv-watchdog): tv-srvr's liveness and error rate.
  - `apps/asr` (`asr.js`): Speechmatics ASR, for subtitle vetting.
- `apps/client`: the web client (Vue, run by Vite locally).
- `apps/android`: the phone remote (Expo, `App.js`).
- `apps/tvapp`: the TV app (native Java, Media3).
- `packages/share` (`@tv/share`): code the node apps and the client share
  (`compareRelease`, `cleanSrt()`, the show sort and filters, the file types,
  `logHere`). tvapp and the phone can't import it and keep their own copies.
- `unilog/`: the logging system (the reconciler `./srvr` runs, `query.js`).

## Deploy and Run

- `./srvr` deploys; after a restart it waits 10 s and fails with `!!` lines
  unless each restarted process is online and has not restarted again
  (`check_pm2_up`). claude3's Run button runs `./run`: `./recon all`, then
  `./srvr --if-stale`, then the client's Vite, detached (output in `vite.log`).
- Gotcha: the reconcile rewrites `logHere` sites in the sources, so `./run`
  runs it before anything is copied and then prints
  `== sources frozen <epoch ms>`, and claude3 counts a Run's stamp from that
  line. Anything in `./run` that writes under the stamped paths must stay
  before it.
- Gotcha: `.deployed` (written by a successful `./run`) lists only the root
  config, `packages/share`, the server apps and `apps/client`, so claude3
  warns of undeployed changes only there, never for `apps/android`,
  `apps/tvapp` or `unilog`.
- Gotcha: `--if-stale` decides from an rsync dry run with the deploy's
  excludes. A file under an app that changes on its own locally must be
  excluded there (as `vite-console.log` is) or that app always looks stale.
  `pnpm-lock.yaml` is ignored, since the server's `pnpm install` rewrites it.

## Copies that must match

- The Watched (Viewed) sort key: see CLAUDE.md.
- `countryDisp()` is how a stored `originalCountry` reads (`usa` is US, `gbr`
  and `GB` are UK) in displays, the Country sort and the Foreign filter; the
  stored codes are not changed. It has three copies, `@tv/share`, tvapp's
  `Shows.java` and the phone's `App.js`: edit all three together.
- The web client sorts by its last 3 sort choices (`recentSorts` in
  `list.vue`), newest first; the phone by one choice plus the name. The Send
  button stores `recentSorts` in the shared Custom settings
  (`custom-settings.json`) and `getSharedFilterShows` (what tvapp's Custom
  asks) sorts by it, so Custom orders ties the same on the web client and
  tvapp. Settings saved before that have only `sortChoice`.

## Web client

- Never the browser's `alert`/`confirm` (tiny font): `alertDialog(msg)` and
  `confirmDialog(msg, okLabel)` from `apps/client/src/dialog.js` return
  promises, so await them.
- `App.vue` forces `background-color: var(--btn-bg, whitesmoke) !important`
  on the panes' buttons, so an inline or `:style` background does nothing:
  set the `--btn-bg` variable on the button instead.
- Actors pane: Season is TMDB alone, since TVDB's cast has no season data.
  The Season box is prefilled on every show load, so Regulars must not follow
  it, or the whole-series list could not be reached.
- Browse pane snooze: the snooze list lives in tv-srvr
  (`snooze-list.json`) and tv-api never reads it. A snoozed show stays out of
  Next only because tv-api's `removeBrowseCard` sets `browsed=1`; unsnooze and
  auto-unsnooze call `unackBrowsed`. A show snoozed from the Upcoming list was
  never browsed, so without that it came back once its premiere entered the
  60-day window.
- IMDB trailer: `show.imdbVideo` (a scraped mp4, signed and soon refused, or
  only a video page) is never handed out. `getRemotes` gives a fresh mp4 of
  the same `vi…` id (`freshImdbVideo`), or `video: null` when it can't, so no
  client saves a page url into `show.trailers`.

## Phone remote (`apps/android`)

- Gotcha: `android/` is generated and gitignored, and an Expo SDK upgrade
  regenerates it with `expo prebuild --clean`. That wipes the app icon, which
  exists only there (`drawable/ic_launcher_foreground.xml`,
  `mipmap-anydpi-v26/`, `iconBackground` in `colors.xml`): copy those back.
  Expo Go updates itself and runs only the latest SDK, and a new SDK can need
  a newer Android platform and build-tools in hahnca.com's `/opt/android-sdk`.

## Phone APK over wifi, no cable

Installing the remote's APK on phones that are not on the cable ("deploy apk
to all phones"): `.claude/phone-apk.md`.

## USB server logins

- Gotcha: `BatchMode=yes` blocks password logins, so never pass it to
  `apps/api/usb-ssh`.
- `qbt-open` (tv-srvr) and `cp-token` (tv-api) are on the public internet
  behind `requireUsbPass` (`@tv/share/usbAuth`): the LAN passes on nginx's
  `X-Real-IP`, anyone else gets the browser's prompt for `QB_PASS`. The client
  opens them in a tab, because a cross-origin `fetch` can't show that prompt.
- Gotcha: `QB_PASS` can't contain a single quote: `qbt-open` puts it in a
  single-quoted string in an inline script, and `encodeURIComponent` leaves
  that character alone.

## Library, play state and episode data

- The disk decides what is in the library (`inLibrary`): tv-srvr's sweep
  takes a show out when its folder goes and puts a folder holding videos in
  under the record named like it.
- tvapp and the browser player play through tv-srvr's `getPlayUrl` and report
  to `playProgress`, which own the play state.
- episodeData (`[season][episode-1]`, named fields, `pos` in ms) is the only
  stored episode data. The show fields worked out from it (`COMPUTED_FIELDS`
  in `apps/srvr/src/computedFields.js`: counts, gaps, `waitStr`, next-up, ...)
  are never saved, and `setTvdbFields` ignores them.
- Gotcha: a TVDB refresh rebuilds a record from scratch (`getTvdbData` in
  `apps/srvr/src/tvdb.js`): a stored field it doesn't copy over is lost.
- `rottenRatings` is written only by the push 3 scrape in `tryLocalGetTvdb`.
  A scrape with no valid score leaves the stored rating and its link alone.
- Season 0 specials count like any other episode (counts, gaps, Finished,
  next-up, in story order), but get no intro marks and no trim:
  `getSeasonIntro` gives season 0 nothing, and only `getPlayUrl` lends a
  special the Skip of the season it is placed in.
- tv-srvr pushes a show's whole record over its websocket on every change,
  renames and deletes included; that is how tvapp and the web client stay
  current. The only exceptions are the player's progress saves between a
  play's start and stop, and saves with `dontNotify`. A save path that skips
  the push leaves tvapp showing the old record.
- A replaced or losing video is deleted with its sidecars, never kept as
  `.old` or `.alt`, and a replacement doesn't inherit its subtitles. tv-down
  deletes the video a download replaces only after the new file has landed
  (`deleteReplaced` in `apps/down/src/worker.js`).

## Emby sync (`apps/srvr/src/embySync.js`)

- tv-srvr merges each episode's play state (Emby user mark only) and the
  four lists (Emby collections) with the Emby app, nightly at 3am and from
  the tab bar's Emby button, each time after running Emby's "Scan media
  library" task to its end (Emby's own runs it only every 12 hours).
  Episodes match on tvdbId + season + episode.
- Gotcha: neither side has a change date to go by. Emby's
  `PlaystateLastModified` is in its database only, and the API's
  `MinDateLastSavedForUser` also fires on Emby's own metadata refreshes. So
  `data/emby-sync.json` holds what each side held after the last run, and a
  side that differs from it changed since. Without that file the nightly run
  fails and the Emby button makes a first (union) run. Every run's full
  report is kept in `data/emby-sync-runs/`.
- Emby moves its last-played date and play count on partial plays, so they
  are taken only for episodes Emby has played.

## Intro film strip (`apps/srvr/src/stills.js`, `video-player.vue`)

- tv-srvr builds the stills sets for intro marking (every 5 s over the first
  20 min) ahead of time for `needsIntro` shows, and at once when the pane
  opens.
- Each newly built set is text-scanned by Claude Haiku. No backfill (user,
  11-15): a set already on disk, or whose scan failed, is scanned only when it
  is rebuilt. Claude runs through the Agent SDK on the Max login, never the
  API, and scans pause for an hour once the plan's limits are used up rather
  than spend credits.

## Which release is better

- Every comparison of two files or torrents for one episode goes through
  `compareRelease` (`packages/share/src/releaseCompare.js`, self-check
  `releaseCompare.check.js`): flexget, tv-down, the disk and dupe-folder
  checks, the tor pane. A choice sends every factor; a replacement leaves out
  seeds and tracker.
- Gotcha: the seed counts public indexes show (Limetorrents, EZTV) can be
  years old. Before any public send tv-api's `/api/torrent-file` scrapes the
  magnet's trackers plus `PUBLIC_TRACKERS` (`trackerScrape.js`). If all that
  answer say 0 it returns stage `no-seeds`, and the tor pane asks and resends
  with `seedOk=1`; no answer at all lets the send through. A Limetorrents send
  is a bare hash made into a magnet there, with `PUBLIC_TRACKERS` added so qbt
  isn't left with only DHT.
- The blocked-name list is data, `apps/srvr/data/blockedNames.txt`: tv-srvr
  writes it, tv-api and tv-down read it on each use. Forcing overrides it.

## What tv-down downloads from usb

- Only `downFileExtensions` (`packages/share/src/videoFiles.js`): the videos
  tvapp's player can open and seek, and subtitles. Its usb `find` lists only
  those, the DVD pass's VOB/IFO/BUP files and qbt-unrar's `!unrar.lock`, and
  forced files get the same filter.
- A scene sample (`vidIsSampleName`) is never downloaded, forced or not: a
  forced torrent sends all its files and skips the blocked names, so `sample`
  on that list isn't enough.
- A subtitle file is taken only when its episode's video is on disk or on its
  way (queued earlier in the same cycle counts: `cycleSeMap`), and skipped
  quietly when its name has no season and episode. How it lands: see
  `.claude/subtitles.md`.
- Before a torrent goes to qbt, the tor pane's Send, Hold and Force (tv-api
  stage `skipped-files`) and the usb pane's Force list the files tv-down will
  not download. Sent anyway, those stay on usb.

## Subtitles

The design rules and gotchas are in `.claude/subtitles.md`.

## tvapp and tvapprc

- tvapp (`apps/tvapp`, package `com.hahnca.tvapp`) runs on the Sony Bravia
  and plays video itself with Media3. tvapprc is a mode of the phone remote
  and of the web tv pane (`tvpane.vue`) that drives tvapp with keys.
- Gotcha: the TV is unreachable from any wireless host on this network, so
  tv-tv, whose host is wired, relays between them (`startTvapprcBridge` in
  `apps/tv/src/main.js`: phone ws:8098 ↔ tvapp ws:8099). Phone keys reach it
  as `wss://hahnca.com/tv-tvapprc`, through nginx.
- The design rules and gotchas, the sort order and the remote protocol are
  in `.claude/tvapp.md`.

## unilog

- Gotcha: `log_events.ts` is LA wall-clock time with no offset, so on the
  fall-back night 01:00–01:59 occurs twice and `ts` comparisons and windows
  are off for that hour. Order by `id`, and time ages on `Date.now()` (as
  tv-watchdog's heartbeat check does).
