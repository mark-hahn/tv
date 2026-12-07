// The Emby sync: merges what both tv-srvr and the Emby app keep -- each
// episode's watched mark, resume point, last play and play count, and the
// To Try / Continue / Mark / Linda lists (Emby collections) -- for Emby user
// mark only. Neither side has change dates it can use, so each run compares
// each side with what that side held after the last run (SNAPSHOT_PATH): a
// side that differs changed since, and its value wins. The first run has no
// snapshot and takes the union; only the Emby button makes it, and the
// nightly run fails until then. Every run's full report is kept in RUNS_DIR.
// Runs nightly at 3am and from the web client's Emby button (index.js), each
// time after a scan of Emby's library.
import fsp from "fs/promises";
import * as path from "node:path";
import * as epd from "@tv/share";
import { logHere, unilog} from "@tv/share"
import * as tvdb from "./tvdb.js";
import * as util from "./util.js";
import { SRVR_DATA_DIR, SRVR_SECRETS_DIR } from "./srvrPaths.js";

const EMBY_URL = "http://localhost:8096/emby";
// mark. Emby's other users (Erica, Dana) are never read or written.
const EMBY_USER_ID = "894c752d448f45a3a1260ccaabd0adff";
const EMBY_KEY_PATH = path.join(SRVR_SECRETS_DIR, "emby-key.txt");
const SNAPSHOT_PATH = path.join(SRVR_DATA_DIR, "emby-sync.json");
// Our list field and its Emby collection. Emby's "dana" has no list of ours.
const LISTS = [
  ["inToTry", "to-try"],
  ["inContinue", "continue"],
  ["inMark", "mark"],
  ["inLinda", "linda"],
];
const TICKS_PER_MS = 10000;
const FETCH_TIMEOUT_MS = 120000;
// Fewer episodes matched than this share of the last run's means Emby is
// mid-rescan: the run stops before writing anything.
const MIN_MATCHED_SHARE = 0.5;
const RUNS_DIR = path.join(SRVR_DATA_DIR, "emby-sync-runs");
const SCAN_TASK_KEY = "RefreshLibrary"; // Emby's "Scan media library" task
const SCAN_POLL_MS = 2000;
const SCAN_TIMEOUT_MS = 300000;
// The report's counts, as the summary words them.
const SUMMARY_LABELS = {
  lastPlayed: "last-played dates",
  playCount: "play counts",
  pos: "resume points",
  listAdds: "list adds",
  listRemoves: "list removes",
};
const IDS_PER_CALL = 50;
// Emby's UserData names, as the report counts them.
const EMBY_LABELS = {
  PlaybackPositionTicks: "pos",
  LastPlayedDate: "lastPlayed",
  PlayCount: "playCount",
};

let running = false;

async function emby(key, method, urlPath, body) {
  const res = await fetch(`${EMBY_URL}${urlPath}`, {
    method,
    headers: { "X-Emby-Token": key, "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  if (!res.ok)
    throw new Error(`Emby ${method} ${urlPath.split("?")[0]}: HTTP ${res.status}`);
  return method === "GET" ? res.json() : null;
}

// Emby's "Scan media library" (all its libraries), run to its end, so the
// sync sees every file on disk: Emby's own scans come only every 12 hours.
// Seconds it took.
async function scanEmbyLibrary(key) {
  const tasks = await emby(key, "GET", "/ScheduledTasks");
  const task = tasks.find((t) => t.Key === SCAN_TASK_KEY);
  if (!task) throw new Error(`Emby has no ${SCAN_TASK_KEY} task`);
  const startedAt = Date.now();
  // A scan already running is waited for instead.
  if (task.State !== "Running")
    await emby(key, "POST", `/ScheduledTasks/Running/${task.Id}`);
  while (Date.now() - startedAt < SCAN_TIMEOUT_MS) {
    await new Promise((resolve) => {
      setTimeout(resolve, SCAN_POLL_MS);
    });
    const t = await emby(key, "GET", `/ScheduledTasks/${task.Id}`);
    const last = t.LastExecutionResult;
    if (t.State !== "Idle" || !(Date.parse(last?.EndTimeUtc) >= startedAt)) continue;
    if (last.Status !== "Completed")
      throw new Error(`Emby's library scan ended ${last.Status}`);
    return Math.round((Date.now() - startedAt) / 1000);
  }
  throw new Error(`Emby's library scan did not end in ${SCAN_TIMEOUT_MS / 60000} min`);
}

// Every item a query has. A short answer throws, so nothing is read as gone.
async function embyItems(key, query) {
  const r = await emby(
    key,
    "GET",
    `/Users/${EMBY_USER_ID}/Items?EnableImages=false&${query}`,
  );
  if (!Array.isArray(r?.Items) || r.Items.length !== r.TotalRecordCount)
    throw new Error(
      `Emby gave ${r?.Items?.length} of ${r?.TotalRecordCount} items for ${query}`,
    );
  return r.Items;
}

// Emby's series by TVDB id, its episodes with mark's play state, and the
// members of the four collections.
async function readEmby(key) {
  const series = await embyItems(
    key,
    "Recursive=true&IncludeItemTypes=Series&Fields=ProviderIds&EnableUserData=false",
  );
  const tvdbBySeries = new Map();
  const seriesByTvdb = new Map(); // tvdbId -> Emby series ids
  for (const s of series) {
    const tvdbId = s.ProviderIds?.Tvdb && String(s.ProviderIds.Tvdb);
    if (!tvdbId) continue;
    tvdbBySeries.set(s.Id, tvdbId);
    seriesByTvdb.set(tvdbId, [...(seriesByTvdb.get(tvdbId) || []), s.Id]);
  }
  const episodes = await embyItems(
    key,
    // Emby leaves the play count and last play out of UserData unless they
    // are asked for by name.
    "Recursive=true&IncludeItemTypes=Episode&Fields=Path,UserDataPlayCount,UserDataLastPlayedDate",
  );
  const boxSets = await embyItems(
    key,
    "Recursive=true&IncludeItemTypes=BoxSet&EnableUserData=false",
  );
  const lists = {};
  for (const [field, name] of LISTS) {
    const box = boxSets.filter((b) => b.Name === name);
    if (box.length !== 1)
      throw new Error(`Emby has ${box.length} collections named ${name}`);
    const kids = await embyItems(
      key,
      `ParentId=${box[0].Id}&Fields=ProviderIds&EnableUserData=false`,
    );
    const members = new Set();
    for (const k of kids)
      if (k.ProviderIds?.Tvdb) members.add(String(k.ProviderIds.Tvdb));
    lists[field] = { id: box[0].Id, members };
  }
  return { tvdbBySeries, seriesByTvdb, episodes, lists };
}

// Our show for each TVDB id; a library show wins over one that left.
function ourNamesByTvdb() {
  const all = tvdb.getAllTvdbSync();
  const names = new Map();
  for (const [name, rec] of Object.entries(all)) {
    if (!rec?.tvdbId) continue;
    const id = String(rec.tvdbId);
    const had = names.get(id);
    if (!had || (rec.inLibrary && !all[had].inLibrary)) names.set(id, name);
  }
  return names;
}

// Emby's episodes keyed `tvdbId|season|episode`, each with its show of ours.
// One that can't be placed for sure is left out, and counted by why.
function matchEpisodes(emb, names) {
  const all = tvdb.getAllTvdbSync();
  const unmatched = {
    noShow: 0,
    noNumber: 0,
    noEpisode: 0,
    fileDiffers: 0,
    duplicate: 0,
  };
  const byKey = new Map();
  const dupes = new Set();
  for (const item of emb.episodes) {
    const tvdbId = emb.tvdbBySeries.get(item.SeriesId);
    const name = tvdbId && names.get(tvdbId);
    if (!name) {
      unmatched.noShow++;
      continue;
    }
    const s = item.ParentIndexNumber;
    const e = item.IndexNumber;
    if (!Number.isInteger(s) || !Number.isInteger(e)) {
      unmatched.noNumber++;
      continue;
    }
    const ep = epd.getEp(all[name].episodeData, s, e);
    if (!ep) {
      unmatched.noEpisode++;
      continue;
    }
    // Both apps read the same files: two different files mean the two
    // number the episode differently.
    if (item.Path && ep.file && path.basename(item.Path) !== path.basename(ep.file)) {
      unmatched.fileDiffers++;
      continue;
    }
    const k = `${tvdbId}|${s}|${e}`;
    if (byKey.has(k)) dupes.add(k);
    byKey.set(k, { name, s, e, item });
  }
  for (const k of dupes) byKey.delete(k);
  unmatched.duplicate = dupes.size;
  return { byKey, unmatched };
}

// An episode's values as each side keeps them. Emby's last play and play
// count count only when Emby has the episode played: Emby moves them on a
// partial play too, which ours never counts as a viewing.
const ourVals = (ep) => ({
  w: !!ep.watched,
  pos: ep.pos || 0,
  lp: ep.lastPlayed || null,
  pc: ep.playCount || 0,
});
const embyVals = (ud = {}) => ({
  w: !!ud.Played,
  ticks: ud.PlaybackPositionTicks || 0,
  lp: (ud.Played && ud.LastPlayedDate) || null,
  pc: ud.Played ? ud.PlayCount || 0 : 0,
});
const packVals = (v) => [v.w ? 1 : 0, v.pos ?? v.ticks, v.lp, v.pc];
const unpackOurs = (a) => ({ w: !!a[0], pos: a[1], lp: a[2], pc: a[3] });
const unpackEmby = (a) => ({ w: !!a[0], ticks: a[1], lp: a[2], pc: a[3] });
// Whole seconds, the finest both keep. Ours is LA time with no zone, which
// the server, on LA time, reads right.
const secs = (d) => (d ? Math.floor(new Date(d).getTime() / 1000) : 0);

// What one episode moves: `ours` (setEpisode fields) and `toEmby` (UserData
// fields). `base` is what each side held after the last run.
function mergeEpisode(o, e, ud, base) {
  const oBase = base && unpackOurs(base.o);
  const eBase = base && unpackEmby(base.e);
  const oc = (f) => !base || o[f] !== oBase[f];
  const ec = (f) => !base || e[f] !== eBase[f];
  // The side that changed since the last run wins. Both changed: ours, or
  // on the first run (no base) `union`.
  const pick = (ov, ev, ocf, ecf, union) => {
    if (ov === ev) return null;
    if (ocf && ecf) return base ? ov : union;
    if (ocf) return ov;
    if (ecf) return ev;
    return null;
  };
  const ours = {};
  const toEmby = {};
  const w = pick(o.w, e.w, oc("w"), ec("w"), o.w || e.w);
  const eMs = Math.round(e.ticks / TICKS_PER_MS);
  // A moved mark puts both back to the start, as setEpisodeWatched does.
  const pos =
    w !== null ? 0 : pick(o.pos, eMs, oc("pos"), ec("ticks"), o.pos || eMs);
  if (w !== null && w !== o.w) ours.watched = w;
  if (w !== null && w !== e.w) toEmby.Played = w;
  if (pos !== null && pos !== o.pos) ours.pos = pos;
  if (pos !== null && pos !== eMs)
    toEmby.PlaybackPositionTicks = pos * TICKS_PER_MS;
  // The last play and the play count only move forward.
  if (ec("lp") && e.lp && secs(e.lp) > secs(o.lp))
    ours.lastPlayed = util.toPstDateTimeMs(new Date(e.lp));
  else if (oc("lp") && o.lp && secs(o.lp) > secs(ud.LastPlayedDate))
    toEmby.LastPlayedDate = new Date(o.lp).toISOString();
  if (ec("pc") && e.pc > o.pc) ours.playCount = e.pc;
  else if (oc("pc") && o.pc > (ud.PlayCount || 0)) toEmby.PlayCount = o.pc;
  return { ours, toEmby };
}

// Our list changes for one show, by the same rule as an episode's mark.
// `base` holds each side's lists after the last run, as "0"/"1" per LISTS.
function mergeLists(rec, tvdbId, emb, base) {
  const changes = {};
  LISTS.forEach(([field], i) => {
    const o = !!rec[field];
    const e = emb.lists[field].members.has(tvdbId);
    if (o === e) return;
    const oc = !base || o !== (base.o[i] === "1");
    const ec = !base || e !== (base.e[i] === "1");
    const v = oc && ec ? (base ? o : true) : oc ? o : ec ? e : null;
    if (v !== null && v !== o) changes[field] = v;
  });
  return changes;
}
const listBits = (has) => LISTS.map(([f]) => (has(f) ? "1" : "0")).join("");

function summaryText(r) {
  const side = (o) =>
    Object.entries(o)
      .map(([k, n]) => `${n} ${SUMMARY_LABELS[k] || k}`)
      .join(", ") || "nothing";
  const missed = Object.values(r.unmatched).reduce((a, b) => a + b, 0);
  return [
    r.dry && "dry run",
    r.first && "first run (union)",
    r.scanSecs !== null && `Emby library scanned first (${r.scanSecs} s)`,
    `to ours: ${side(r.toOurs)}`,
    `to Emby: ${side(r.toEmby)}`,
    `${r.episodes} episodes matched, ${missed} not`,
    r.failed && `${r.failed} Emby writes failed or not applied`,
  ]
    .filter(Boolean)
    .join("; ");
}

// `trigger` is "button", "nightly" or "dry"; a dry run reports what would
// move and writes nothing, not even its report. Hooks from index.js:
// `push(name)` sends a changed show to the clients, `autoLists(name, rec)`
// applies the automatic list rules, `isPlaying(name, s, e)` is tvapp's
// current episode, which is left alone.
export async function run({ trigger, push, autoLists, isPlaying }) {
  if (running) throw new Error("Emby sync is already running");
  running = true;
  const at = util.toPstDateTimeSec(new Date());
  const dry = trigger === "dry";
  try {
    const report = await sync({ dry, trigger, push, autoLists, isPlaying });
    if (!dry) await saveRun({ at, trigger, ...report });
    return report;
  } catch (e) {
    if (!dry) await saveRun({ at, trigger, error: e.message });
    throw e;
  } finally {
    running = false;
  }
}

// One file per run, named by its LA time.
async function saveRun(run) {
  await fsp.mkdir(RUNS_DIR, { recursive: true });
  const file = `${run.at.replace(/\//g, "-").replace(" ", "_").replace(/:/g, "-")}.json`;
  await fsp.writeFile(path.join(RUNS_DIR, file), JSON.stringify(run, null, 1));
}

async function sync({ dry, trigger, push, autoLists, isPlaying }) {
  const hasSnapshot = await fsp.access(SNAPSHOT_PATH).then(
    () => true,
    () => false,
  );
  if (!hasSnapshot && trigger === "nightly")
    throw new Error(`no ${SNAPSHOT_PATH}: the first (union) sync is made from the Emby button`);
  const first = !hasSnapshot;
  const snap = hasSnapshot
    ? JSON.parse(await fsp.readFile(SNAPSHOT_PATH, "utf8"))
    : { eps: {}, lists: {} };
  const key = (await fsp.readFile(EMBY_KEY_PATH, "utf8")).trim();

  // A dry run leaves Emby alone, so it reads the library as Emby last saw it.
  const scanSecs = dry ? null : await scanEmbyLibrary(key);
  const emb = await readEmby(key);
  const names = ourNamesByTvdb();
  const { byKey, unmatched } = matchEpisodes(emb, names);
  const baseCount = Object.keys(snap.eps).length;
  if (byKey.size < baseCount * MIN_MATCHED_SHARE)
    throw new Error(`only ${byKey.size} episodes matched, against ${baseCount} last run`);

  // From here to the save nothing awaits, so nothing else changes our side
  // meanwhile.
  const all = tvdb.getAllTvdbSync();
  const report = { dry, first, scanSecs, episodes: byKey.size, unmatched, toOurs: {}, toEmby: {}, failed: 0, changes: [] };
  const perShow = new Map(); // name -> change texts, for the log
  const count = (side, what) => (report[side][what] = (report[side][what] || 0) + 1);
  const note = (name, text) => {
    report.changes.push(`${name} ${text}`);
    perShow.set(name, [...(perShow.get(name) || []), text]);
  };
  const changedShows = new Set();
  const epWrites = [];
  const oursAfter = new Map(); // key -> our values after the merge
  for (const [k, { name, s, e, item }] of byKey) {
    if (isPlaying(name, s, e)) continue;
    const ed = all[name].episodeData;
    const ud = item.UserData || {};
    const { ours, toEmby } = mergeEpisode(ourVals(epd.getEp(ed, s, e)), embyVals(ud), ud, snap.eps[k]);
    const code = `S${s}E${e}`;
    for (const f of Object.keys(ours))
      count("toOurs", f === "watched" ? (ours.watched ? "watched" : "unwatched") : f);
    for (const f of Object.keys(toEmby))
      count("toEmby", f === "Played" ? (toEmby.Played ? "watched" : "unwatched") : EMBY_LABELS[f]);
    if (Object.keys(ours).length) {
      note(name, `${code} ours ${JSON.stringify(ours)}`);
      if (!dry) {
        epd.setEpisode(ed, s, e, ours);
        changedShows.add(name);
      }
    }
    if (Object.keys(toEmby).length) {
      note(name, `${code} Emby ${JSON.stringify(toEmby)}`);
      epWrites.push({ k, name, code, item, fields: toEmby });
    }
    oursAfter.set(k, ourVals(epd.getEp(ed, s, e)));
  }

  report.seriesTwiceInEmby = 0;
  const listShows = [];
  for (const [tvdbId, seriesIds] of emb.seriesByTvdb) {
    const name = names.get(tvdbId);
    if (!name) continue;
    if (seriesIds.length !== 1) {
      report.seriesTwiceInEmby++;
      continue;
    }
    const rec = all[name];
    const changes = mergeLists(rec, tvdbId, emb, snap.lists[tvdbId]);
    for (const [field, v] of Object.entries(changes)) {
      count("toOurs", v ? "listAdds" : "listRemoves");
      note(name, `ours ${field}=${v}`);
      if (!dry) {
        rec[field] = v;
        changedShows.add(name);
      }
    }
    listShows.push({ tvdbId, name, seriesId: seriesIds[0], changes });
  }
  // The automatic list rules see the merged marks and lists; what they
  // change goes to Emby below, in this same run.
  if (!dry)
    for (const name of changedShows) {
      tvdb.refreshDerived(name);
      autoLists(name, all[name]);
    }
  const listWrites = {}; // field -> { add: [show], remove: [show] }
  const oursListsAfter = new Map(); // tvdbId -> list bits after the merge
  for (const t of listShows) {
    const final = (f) => (dry ? (t.changes[f] ?? !!all[t.name][f]) : !!all[t.name][f]);
    oursListsAfter.set(t.tvdbId, listBits(final));
    for (const [field] of LISTS) {
      const v = final(field);
      if (v === emb.lists[field].members.has(t.tvdbId)) continue;
      count("toEmby", v ? "listAdds" : "listRemoves");
      note(t.name, `Emby ${field}=${v}`);
      listWrites[field] ||= { add: [], remove: [] };
      listWrites[field][v ? "add" : "remove"].push(t);
    }
  }
  if (dry) {
    report.summary = summaryText(report);
    return report;
  }

  if (changedShows.size) await tvdb.saveTvdbSync();
  for (const name of changedShows) push(name);

  const failed = new Set(); // episode keys and tvdbIds whose bases stay as they were
  for (const w of epWrites) {
    try {
      await emby(key, "POST", `/Users/${EMBY_USER_ID}/Items/${w.item.Id}/UserData`, {
        ...w.item.UserData,
        ...w.fields,
      });
    } catch (e) {
      failed.add(w.k);
      unilog(3170, `${w.name} ${w.code}: Emby write failed: ${e.message}`);
    }
  }
  for (const [field, { add, remove }] of Object.entries(listWrites))
    for (const [method, shows] of [["POST", add], ["DELETE", remove]])
      for (let i = 0; i < shows.length; i += IDS_PER_CALL) {
        const chunk = shows.slice(i, i + IDS_PER_CALL);
        try {
          await emby(key, method, `/Collections/${emb.lists[field].id}/Items?Ids=${chunk.map((t) => t.seriesId).join(",")}`);
        } catch (e) {
          for (const t of chunk) failed.add(t.tvdbId);
          unilog(3171, `${method} ${field} for ${chunk.length} shows failed: ${e.message}`);
        }
      }

  // Emby's side of the snapshot is read back, so whatever Emby itself does
  // on our writes is not taken for a change next run. Anything left out (not
  // matched now, playing, failed) keeps its old base.
  // ponytail: a change made in Emby during the seconds of the writes is taken
  // into the base unseen; at 3am, or on the user's own click, nobody is in it.
  const after = await readEmby(key);
  const afterKeys = matchEpisodes(after, names).byKey;
  // A write Emby took but did not apply counts as failed too, so its old
  // base stays and the next run tries it again.
  const notApplied = [];
  for (const w of epWrites) {
    if (failed.has(w.k)) continue;
    const ud = afterKeys.get(w.k)?.item.UserData || {};
    const applied = Object.entries(w.fields).every(([f, v]) =>
      f === "LastPlayedDate"
        ? secs(ud[f]) === secs(v)
        : (ud[f] ?? (typeof v === "boolean" ? false : 0)) === v,
    );
    if (applied) continue;
    failed.add(w.k);
    notApplied.push(`${w.name} ${w.code} ${JSON.stringify(w.fields)}`);
  }
  for (const [field, { add, remove }] of Object.entries(listWrites))
    for (const t of [...add, ...remove]) {
      if (failed.has(t.tvdbId)) continue;
      if (after.lists[field].members.has(t.tvdbId) === add.includes(t)) continue;
      failed.add(t.tvdbId);
      notApplied.push(`${t.name} ${field}`);
    }
  if (notApplied.length)
    unilog(3176, `Emby did not apply ${notApplied.length} writes, e.g. ${notApplied.slice(0, 5).join("; ")}`);
  report.failed = failed.size;
  const eps = { ...snap.eps };
  for (const [k, o] of oursAfter) {
    const a = afterKeys.get(k);
    if (!a || failed.has(k)) continue;
    eps[k] = { o: packVals(o), e: packVals(embyVals(a.item.UserData)) };
  }
  const lists = { ...snap.lists };
  for (const t of listShows) {
    if (failed.has(t.tvdbId)) continue;
    lists[t.tvdbId] = {
      o: oursListsAfter.get(t.tvdbId),
      e: listBits((f) => after.lists[f].members.has(t.tvdbId)),
    };
  }
  await fsp.writeFile(`${SNAPSHOT_PATH}.tmp`, JSON.stringify({ eps, lists }));
  await fsp.rename(`${SNAPSHOT_PATH}.tmp`, SNAPSHOT_PATH);

  for (const [name, texts] of perShow)
    unilog(3172, `${name}: ${texts.join("; ")}`);
  report.summary = summaryText(report);
  unilog(3173, `${report.summary}`);
  return report;
}
