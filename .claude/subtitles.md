# Subtitles

The subtitle design rules and the gotchas the code doesn't make obvious. The
map is `.claude/architecture.md`; how to change the vetting rules is in
CLAUDE.md (Subtitles).

## Files

- Every subtitle is a sidecar `.srt` beside its video. Embedded tracks are
  never shown or served; the English text ones are copied out to sidecars
  when the video lands (`apps/srvr/src/subsQueue.js`).
- Every subtitle file written anywhere, for any reason, goes through
  `cleanSrt()` (`packages/share/src/srt.js`) first. Files from outside
  (tv-down's, OpenSubtitles downloads, stray `.srt`s beside a video) are read
  with `decodeSrt()`: UTF-8, or Windows-1252 when not valid UTF-8. Everything
  written is UTF-8.
- The type is the suffix between the video's name and `.srt` (`sidecarType()`
  in `apps/srvr/src/subOrigin.js`): `T<n>`/`H<n>` a copy of embedded text
  track n (a legacy `mb<n>` counts as T), `opn<TAG>` an OpenSubtitles
  download, `asr` ASR's (shown as `+`), anything else a file that arrived
  beside the video (S). A track with a copy under any of the three copy names
  is not copied again, so a copy keeps the letter it was made with.
- tv-down takes `.srt`, `.ass` and `.ssa` from usb and lands each as `.srt`
  (an `.ass`/`.ssa` converted by ffmpeg, styling and placement lost; one that
  won't convert is deleted), through `cleanSrt()`. Gotcha: tv-down keys files
  by name, so an English file in a release's `Subs/<episode>/<n>_<lang>.srt`
  layout is known as `<episode>/<name>` and lands as `<episode>.<name>`.
- Gotcha: a video rewritten in place under the same name (a forced download,
  tv-down's remux) is a new file: what was learned about the old one, its
  transcript included, is forgotten, its T and H are copied out again, and its
  other sidecars are judged against it at its next vetting.
- Movies get no subtitle processing.

## `apps/srvr/data/subs.db` (`apps/srvr/src/subs.js`)

- tv-srvr is the only writer.
- `subs`: every OpenSubtitles search result ever returned, with `downloaded`
  and `chosen`; rows are never added for anything else, and an `opn` file
  from before the db needs no row. `downloaded` follows the disk
  (`syncDownloaded`). The 6-hourly sweep clears episodes with no video left
  only after a walk that read every folder and found videos, so a disk outage
  clears nothing.
- `transcripts`: a fully vetted video's complete word-timed ASR of its
  English track, made once per video and used by every later vetting, Sync and
  hand timing. A replaced video's goes with it.
- `checks`: each sidecar's verdict, valid while the file keeps its size and
  mtime. `vet` and `vet-cheap` verdicts carry the vetting version.
- `clips` and `retimes` are left from the retired clip checks and retime pass
  and are no longer made, but Sync still reads a video's stored clips.
- Gotcha: `subPrepare.js` and `subSpotCheck.js` come from those older checks
  but are not dead code. They still hold the watcher's file events, hand
  timing (`judgeHandTimed`), Sync (`measureSidecar`, `syncSidecar`), glue
  fixing, `replaceSidecar`, audio matching and `videoInfo`/`englishTrack`.

## Batch work and ASR

- The 6-hourly sweep's entries (library videos not yet through the
  add-to-disk steps) and cheap vetting's come after all other batch work: none
  starts while a stills build, a recode or ASR is running or queued.
- ASR runs only for full vetting and from the ASR pane. Its cost is
  Speechmatics' own job durations (`apps/srvr/src/asrCost.js`,
  `data/asrjobs.db`); nothing estimates it, and there is no daily limit.
- `+` files from before 08-29 are Mistral's (voxtral-mini), with coarse,
  segment-level times that wander up to ±0.5 s, so verdicts judged against
  one are rough.

## OpenSubtitles

- Downloads happen in vetting, at play (`subsBeforePlay` in `getPlayUrl`, for
  tvapp and the browser player alike) and ahead of a play
  (`prefetchNextSubs`). Nothing judges them as they land; vetting does later.
- Play waits at most 5 s (`PLAY_WAIT_MS`) and then plays anyway; `subError`
  puts one pop-up on the phones and the web client. Downloads that land later
  go to tvapp by `subsLate`, and it reopens the video at its position with
  them; the browser player gets none until it is opened again.
- The API allows 5 requests a second; a 429 is retried after its
  `retry-after`. One play alone sends 4.
- The login token runs out while tv-srvr is up, and a login at startup can get
  one with only hours left. A 401 logs in again and tries once more, and
  downloads refused together share that login (`renewSubsToken`).
- Only cheap vetting checks the day's quota (`cheapDownloadQuota`): it
  downloads nothing while fewer than 200 are left, so plays keep theirs.
  OpenSubtitles enforces its 1000 a day, and past it downloads fail like any
  other.
- Results found unfit for a video, by vetting under this version or by the
  older checks, are never candidates.

## Vetting (`apps/srvr/src/subVet.js`, the judge `subJudge.js`)

- When: the tvdb update task's per-show step queues the show's next-ups
  (`nextUpKeys`) for full vetting and the rest for cheap; selecting a show in
  the web client starts that step, and the end of a watch queues the next-ups
  in full. Never when files land, at play, or in the sweep. Watched episodes
  are never vetted.
- Full: a complete ASR of the English audio (unless the transcript is
  stored), which rewrites the `+` file. Every file is judged against it. A
  good one is shifted by its fix line and gets a ✓. A bad one is deleted: a
  T/H copy's check is kept as the memory, so it is not copied out again, and a
  download is marked unfit. With none good, up to 5 OpenSubtitles candidates
  are downloaded and judged one at a time; with still none good, the first
  file whose only fault is missing stretches is filled from the transcript (✓)
  and the others with missing stretches are deleted; else the `+` file is the
  episode's subtitle. A later good file deletes an earlier filled one.
- Cheap: no ASR, nothing deleted. A file cut to its captions' first lines is
  marked `truncated` (`truncatedWhy`): no ✓, offered last, not counted as the
  video's own copy. One download when the video has no copy that isn't
  truncated, quota allowing. With an old `+` file and no transcript, files are
  judged against its caption starts.
- Timing is a caption's start against when its first words are heard,
  relative to a fitted line, so a file off by the same amount throughout is
  fixed, not rejected. End times are never judged.
- Every `vet`/`vet-cheap` verdict and unfit mark carries its `VET_VERSION`. A
  version change judges the older ones again at each episode's next vetting:
  T/H copies deleted under an older version are copied out again, and
  downloads found unfit under one are candidates again.
- episodeData gets `subsVetted` (the version), `subsVetLevel` (`cheap` or
  `full`), `subsVettedAt` (as `lastPlayed`), `subsVettedFile` (the video it
  vetted, as `file`; a mismatch means not vetted) and `subsVettedResult`
  (`own`, `download`, `filled`, `asr` or `none`).

## Players, picks, offset and Sync

- Players: tvapp; tv-srvr's browser player (`play.html` at `/api/play`), with
  the same `getPlayUrl` and `playProgress` subtitle logic (an mp4 played
  straight off nginx has no Audio button); and the client's
  `video-player.vue` (the intro check, the local pane's movies), which shows
  no subtitles.
- What a play offers (`playList`): files with vetting's ✓ first. Files the
  older checks found unusable or from another cut are left out, and their good
  verdicts get no ✓.
- The player sends the showing file as `sub` in `playProgress`. At a stop
  that is not an early stop it becomes the episode's pick and `chosen`.
- Timing offset: no offset is stored anywhere. Apply
  (`/api/applySubOffset`) rewrites the `.srt` on disk, through `cleanSrt()`,
  never below 0. The rewritten file is judged again as a hand timing
  (`judgeHandTimed`), never moved back: with a transcript it keeps a ✓ only
  when good and within 250 ms as it is.
- Sync (`/api/measureSub`) measures the showing file by the transcript, else
  the stored clips, else the `+` file; nothing shifts until Apply.

## Glued words (`apps/srvr/src/subGlue.js`)

- Words a release's converter ran together ("thisbefore") are split in every
  sidecar but `+`, by the rules in `subGlue.js`'s header and the word table
  `data/glueWords.txt` on hahnca.com (built by `scripts/glue-words.js` from
  `data/glue-src/`).
- A count in OpenSubtitles' text does not make a word real: that text has
  glued words too ("ofthe" 4,893 times). The dictionaries decide.
- Compounds written as one word that are in no dictionary get split too
  ("rearview"); that is accepted (user), since they read correctly. Words
  split wrongly go in `NEVER_SPLIT`.
- A rewritten file keeps its check, and the watcher's change event for it is
  not a hand timing. To put a file back from a backup use
  `/api/replaceSidecar?videoPath=&file=&textFile=`: a write behind tv-srvr's
  back reads as a hand timing.

## Torrent subtitle checks (tv-api)

- `/api/subsCountEpisodes` (the tor pane's Chk Subs) writes nothing to
  `subs.db`.
- `torrentSubtitles.js` (self-check `node torrentSubtitles.check.js`) judges
  from a TL/IPT detail page and the file list. Gotcha: the Audio block is cut
  first, up to the next heading, so a new NFO heading for subtitles must be in
  `stripAudioSections`' lookahead list or the cut eats it.
