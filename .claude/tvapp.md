# tvapp and tvapprc

The design rules and gotchas for tvapp (`apps/tvapp`), the remotes' tvapprc
mode (the phone's `App.js`, the web tv pane `tvpane.vue`), tv-tv's bridge and
the scrub stills. The map is `.claude/architecture.md`. Commands reach tvapp
through `CtrlServer` and are handled in `MainActivity`; what each key does is
in the code.

## Data

- tvapp loads `getAllTvdb?hasLibrary=0` in full at startup, each time it
  returns to the front and when its update socket reconnects. In between it
  applies tv-srvr's `tvdbUpdated`/`tvdbDeleted` pushes (`Updates.java`), so it
  depends on tv-srvr pushing every change (the map's Library section).
- Only one full load runs at a time; one asked for meanwhile runs after it
  lands (`loadAgain`). The set waking asks for several at once, and four or
  five parsed together overrun tvapp's 512 MB heap.

## Sort order

- The list keeps the order it was last sorted into. It is sorted again only
  when a sort is chosen in the sort group, when tvapp starts, and when the set
  comes on (`ACTION_SCREEN_ON`, which also resets the filters, Custom and the
  selection to Watched's top show). Full loads and pushes leave every show
  where it is, so a show just played does not jump to the top of Watched, and
  between sorts the order can lag the web client's and the phone's. A show new
  to the list goes where the sort would put it among the rest.

## Remote protocol

- Only the bridge's `u`/`d` (tvapp up/down) and the bridge socket closing
  set or clear tvapprc mode on the remotes. The phone sends the bridge `o` to
  open tvapp.
- `s,<name>` is held until the list has loaded, and `e`/`p` wait behind it, so
  tv-tv's `r`, `s`, `p` work on a tvapp it has just launched.
- Held keys: the remotes send the first press as `k,<key>` and each
  auto-repeat as `kr,<key>`, except left/right, which send one `kh,<key>`
  where the repeats would start and `ku,<key>,<heldMs>` on release, and
  nothing between: repeats arrived bunched over the LAN and held the release
  back behind them. `heldMs` lets a late `ku` land on the still that was on
  screen when the key came up, and the stills freeze there at once, since a
  held right runs a few behind its target and fetches in flight would go on
  drawing past it.

## Playing

- Refresh rate (`hzFor` in `VideoPlayer`): 50 Hz for 25 and 50 fps, else the
  TV's own 60 Hz, 24 and 23.976 fps included. Judge a change here by eye:
  Android's judder count was 3.2% for a play that looked perfect and 1.3% for
  one that didn't, and the TV's Motion settings made no difference.
- The frame rate is `getPlayUrl`'s `fps` (ffprobe), because Media3 can't read
  it from an mkv.
- A movie (`m,<fps>,<res>,<url>`, the local pane's TV button) plays with no
  `getPlayUrl`, no `playProgress`, no subtitles and no stills.

## Power-on

- The blink at power-on is the platform's, not tvapp's. When the set
  sleeps, Google TV's launcher puts its boot-mode `DispatchActivity` above
  tvapp. At wake the panel spends about 1.5 s in Sony's start-up showing the
  picture from before standby. Android's first live frames come before its
  switch back to tvapp has played, which takes about 0.2 s more.
- `screenrecord` can't show this: it gets no frames until the panel's
  power-up has finished. Read the TV's logcat (`RENDER`/`vbo_boot`, then
  `Transition #`) instead.
