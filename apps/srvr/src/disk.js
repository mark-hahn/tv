// Disk domain: scans the tv media tree for shows/episodes (files, resolution),
// builds Emby tvshow.nfo, and performs the authoritative
// refresh of a record's episodeData from TVDB + disk. Owns the
// whole-library disk cache (invalidated by the file watcher) and the
// ffprobe-height cache.

import fs from "fs";
import fsp from "fs/promises";
import * as cp from "child_process";
import * as path from "node:path";
import { unilog, logHere } from "@tv/share";
import {
  parseFileSeasonEpisode,
  parseTitleFromFilename,
  smartTitleMatch,
  getResolution,
  effectiveVideoHeight,
} from "@tv/share";
import * as epd from "@tv/share";
import { parse as parseTorrentTitle } from "parse-torrent-title";
import * as tvdb from "./tvdb.js";
import * as season0 from "./season0.js";
import { showFolderFor, folderToRecord } from "./showPaths.js";
import * as util from "./util.js";
import { videoFileExtensions } from "./videoFiles.js";
import { isBadGroup } from "./badGroups.js";

const tvDir = "/mnt/media/tv";

// Dot-directories in the media tree hold work in progress, not library files:
// rsync's .rsync-tmp-<pid> staging dirs hold partial copies under their final
// names, and a scan that walked into one recorded the episode as if the file
// already sat in its Season folder — a path that 404s until the copy lands.
function isHiddenName(name) {
  return name.startsWith(".");
}

function runFfprobe(args, maxBuffer = 2 * 1024 * 1024) {
  return cp.execFileSync("ffprobe", args, {
    maxBuffer,
    encoding: "utf8",
  });
}

export function safeShowFolderName(rawName) {
  if (typeof rawName !== "string") return null;

  let name = rawName.trim();
  if (!name) return null;

  // Prevent traversal / invalid names: remove path separators and trailing dots/spaces.
  name = name.replaceAll("/", " ").replaceAll("\\", " ");
  // eslint-disable-next-line no-control-regex
  name = name.replace(/[\x00-\x1F\x7F]/g, " ");
  name = name.replace(/[\.\s]+$/g, "");
  name = name.replace(/\s{2,}/g, " ").trim();
  if (!name) return null;

  return name;
}

export function seasonFolderName(season) {
  // Keep consistent with existing convention used elsewhere: `Season ${season}`.
  // If season is a number, keep it unpadded (Season 1). If it's a string like "01", preserve it.
  if (season === null || season === undefined) return null;
  const s = typeof season === "number" ? String(season) : String(season).trim();
  if (!s) return null;
  return `Season ${s}`;
}

function xmlEsc(str) {
  return String(str ?? "")
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&apos;");
}

export function buildTvShowNfo(showName, tvdbId) {
  const cleanName = String(showName || "").trim();
  const cleanTvdbId = String(tvdbId || "").trim();
  if (!cleanName || !cleanTvdbId) return "";

  return (
    '<?xml version="1.0" encoding="UTF-8"?>\n' +
    "<tvshow>\n" +
    `  <title>${xmlEsc(cleanName)}</title>\n` +
    `  <tvdbid>${xmlEsc(cleanTvdbId)}</tvdbid>\n` +
    `  <uniqueid type="tvdb" default="true">${xmlEsc(cleanTvdbId)}</uniqueid>\n` +
    "</tvshow>\n"
  );
}

function fmtDateWithTZ(date, utcOut = false) {
  if (!utcOut) return util.toPstDateTimeMs(date);
  let year, month, day;
  if (utcOut) {
    year = date.getUTCFullYear();
    month = String(date.getUTCMonth() + 1).padStart(2, "0");
    day = String(date.getUTCDate()).padStart(2, "0");
  } else {
    year = date.getFullYear();
    month = String(date.getMonth() + 1).padStart(2, "0");
    day = String(date.getDate()).padStart(2, "0");
  }
  return `${year}-${month}-${day}`;
}

const MAX_PROBED_RAW_HEIGHT_CACHE = 10000;
const probedRawHeightByPath = new Map();

function probeRawHeight(filePath) {
  if (!filePath) return null;
  if (probedRawHeightByPath.has(filePath)) {
    return probedRawHeightByPath.get(filePath);
  }

  let h = null;
  try {
    const out = runFfprobe(
      [
        "-v",
        "error",
        "-select_streams",
        "v:0",
        "-show_entries",
        "stream=width,height",
        "-of",
        "csv=p=0",
        String(filePath),
      ],
      1024 * 1024,
    ).trim();
    // csv=p=0 gives "<width>,<height>" on the first line (some containers add a
    // trailing field). A scope release has its letterbox bars cropped off, so
    // the height alone understates it — take the frame the width implies.
    const [w, rawH] = out.split("\n")[0].split(",");
    h = effectiveVideoHeight(w, rawH);
  } catch {
    h = null;
  }

  if (probedRawHeightByPath.size >= MAX_PROBED_RAW_HEIGHT_CACHE) {
    const oldestKey = probedRawHeightByPath.keys().next().value;
    if (oldestKey !== undefined) probedRawHeightByPath.delete(oldestKey);
  }
  probedRawHeightByPath.set(filePath, h);
  return h;
}

// A file's resolution the way the disk scan reads one with none recorded:
// the name's tag, else the probed height.
export function fileResolution(filePath) {
  return getResolution(filePath, { probeFileFn: probeRawHeight });
}

// A probed height is already persisted in the record's episodeData (res field)
// next to the file it came from, so reuse it instead of running ffprobe again.
// probedRawHeightByPath is empty after a restart; without this, every file whose
// name carries no <N>p tag gets re-probed, and execFileSync stalls the server.
const savedRes = (ed, season, episode, fname) =>
  ed && epd.getFileName(ed, season, episode) === fname
    ? epd.getRes(ed, season, episode)
    : null;

let diskShowsCache = null;

// Invalidate the whole-library disk cache (called by the file watcher on change).
export function invalidateDiskCache() {
  diskShowsCache = null;
}

// Set one show's cached disk info (no-op when the cache isn't populated).
export function setDiskCacheEntry(showName, diskInfo) {
  if (diskShowsCache) {
    diskShowsCache[showName] = diskInfo;
    unilog(81, `updated cache for ${showName}`);
  }
}

// Drop one show from the cache (e.g. its folder was deleted).
export function deleteDiskCacheEntry(showName) {
  if (diskShowsCache && showName in diskShowsCache) {
    delete diskShowsCache[showName];
    unilog(82, `removed ${showName} from cache (no disk info)`);
  }
}

// Surgically refresh one show in the cache after a file add; full invalidate on error.
export async function updateDiskCacheForShow(showName) {
  if (!diskShowsCache) return;
  try {
    const folder = showFolderFor(showName);
    const showInfo = await getShowDiskInfo(folder);
    if (showInfo) {
      diskShowsCache[folder] = showInfo;
      unilog(89, `updated cache for ${showName}`);
    }
  } catch (err) {
    unilog(681, `failed to update cache for ${showName}:`, err.message);
    diskShowsCache = null;
  }
}

export const getShowsFromDisk = async (_params) => {
  if (diskShowsCache) return diskShowsCache;
  let errFlg = null;
  const shows = {};

  let maxDate, totalSize;

  const recurs = async (path) => {
    if (errFlg || path == tvDir + "/.stfolder") return;
    try {
      const fstat = await fsp.stat(path);
      if (fstat.isDirectory()) {
        const dir = await fsp.readdir(path);
        for (const dirent of dir) {
          if (isHiddenName(dirent)) continue;
          await recurs(path + "/" + dirent);
        }
        return;
      }
      const sfx = path.split(".").pop();
      if (videoFileExtensions.includes(sfx)) {
        const date = fmtDateWithTZ(fstat.mtime);
        maxDate = Math.max(maxDate, date);
      }
      totalSize += fstat.size;
    } catch (err) {
      errFlg = err;
    }
  };

  const dir = await fsp.readdir(tvDir);
  for (const dirent of dir) {
    if (isHiddenName(dirent)) continue;
    const showPath = tvDir + "/" + dirent;
    const fstat = await fsp.stat(showPath);
    const maxDate = fmtDateWithTZ(fstat.mtime);
    totalSize = 0;

    await recurs(showPath);

    shows[dirent] = [maxDate, totalSize];
  }
  if (errFlg) {
    throw new Error(`getShowsFromDisk: Error: ${errFlg.message}`);
  } else {
    diskShowsCache = shows;
    return shows;
  }
};

/**
 * Check disk for a single show folder
 * @param {string} showFolderName - The show folder name (e.g., "Breaking Bad")
 * @returns {Promise<[number, number, Object]|null>} - [maxDate, totalSize, diskByEp] or null if not found
 *   diskByEp: { [season]: { [episode]: { file, res } } } — per-episode file name + resolution
 */
export const getShowDiskInfo = async (showFolderName) => {
  if (!showFolderName) return null;

  let maxDate = 0;
  let totalSize = 0;
  let errFlg = null;
  // Per-episode file name + resolution: { [season]: { [episode]: { file, res } } }
  const diskByEp = {};
  // The compareRelease factors of each diskByEp pick, to judge the next video
  // of the same episode against.
  const pickFactors = new Map();
  // Read before the caller overwrites it, so already-probed files keep their res.
  const showEpisodeData =
    folderToRecord().get(showFolderName)?.rec?.episodeData ?? null;

  const recurs = async (dirPath) => {
    if (errFlg || dirPath == tvDir + "/.stfolder") return;
    try {
      const fstat = fs.statSync(dirPath);
      if (fstat.isDirectory()) {
        const dir = fs.readdirSync(dirPath);
        const folderName = path.basename(dirPath);
        for (const dirent of dir) {
          if (isHiddenName(dirent)) continue;
          await recurs(dirPath + "/" + dirent, folderName);
        }
        return;
      }
      const sfx = dirPath.split(".").pop();
      if (videoFileExtensions.includes(sfx)) {
        const date = fmtDateWithTZ(fstat.mtime);
        if (!maxDate || date > maxDate) maxDate = date;
        totalSize += fstat.size;
        // Parse season/episode from filename + parent folder name
        const fname = path.basename(dirPath);
        const folderName = path.basename(path.dirname(dirPath));
        const parsed = parseFileSeasonEpisode(fname, folderName);
        if (
          parsed &&
          Number.isInteger(parsed.season) &&
          Number.isInteger(parsed.episode)
        ) {
          const ptt = parseTorrentTitle(fname.replace(/\.[a-z0-9]{2,4}$/i, ""));
          const title = parseTitleFromFilename(fname, folderName, ptt);
          const titleMatch =
            !title || !!smartTitleMatch(title, [showFolderName], null, true);
          const quality =
            savedRes(showEpisodeData, parsed.season, parsed.episode, fname) ??
            getResolution(dirPath, {
              probeFileFn: probeRawHeight,
            });
          if (titleMatch) {
            // Several videos for one episode: a choice by compareRelease,
            // the first one found staying on equal.
            if (!diskByEp[parsed.season]) diskByEp[parsed.season] = {};
            const epKey = `${parsed.season}/${parsed.episode}`;
            const factors = {
              ...epd.releaseFactors(fname),
              res: quality ?? 480,
              size: fstat.size,
              badGroup: isBadGroup(fname),
            };
            const cur = pickFactors.get(epKey);
            if (!cur || epd.compareRelease(factors, cur).cmp > 0) {
              pickFactors.set(epKey, factors);
              diskByEp[parsed.season][parsed.episode] = {
                file: fname,
                res: quality ?? null,
              };
            }
          }
        }
      }
    } catch (err) {
      errFlg = err;
    }
  };

  try {
    const showPath = tvDir + "/" + showFolderName;
    const fstat = fs.statSync(showPath);
    maxDate = fmtDateWithTZ(fstat.mtime);

    await recurs(showPath);

    if (errFlg) {
      unilog(545, `Error for ${showFolderName}:`, errFlg.message);
      return null;
    }

    return [maxDate, totalSize, diskByEp];
  } catch (err) {
    // Show folder doesn't exist or not accessible
    return null;
  }
};

// Single authoritative refresh of rec.episodeData from its two sources:
// TVDB (aired) and the disk scan (file name + resolution). The watched marks
// and resume points are the record's own, written by setEpisodeWatched and
// playProgress. `opts.sources` limits which sources run. Season 0 is sorted
// last into counted specials and extras (season0.js).
export async function refreshEpisodeData(showName, rec, opts = {}) {
  const sources = opts.sources || ["tvdb", "disk"];
  if (!Array.isArray(rec.episodeData)) rec.episodeData = [];
  const ed = rec.episodeData;

  const folder = showFolderFor(showName, rec);
  const folderDiffers = folder !== showName;

  // Episodes each source vouched for this pass, as "<season>.<episode>" keys,
  // plus a per-source ok flag. Together they decide which slots are ghosts —
  // see the prune step below.
  const seen = new Set();
  let tvdbOk = false;
  let diskOk = false;

  // 1. TVDB — an episode for every one it lists, dated or not, with its air
  // date, its TVDB id and its title. Season 0 is collected here and sorted at
  // the end, with each entry's runtime, its TVDB placement among the regular
  // episodes, and when TVDB last changed it.
  let tvdbMap = null;
  const freshSeason0 = new Map();
  if (sources.includes("tvdb") && rec.tvdbId) {
    try {
      tvdbMap = await tvdb.getSeriesMap(rec.tvdbId, showName);
      for (const [seasonNum, episodes] of tvdbMap || []) {
        if (!Number.isInteger(seasonNum)) continue;
        for (const [epNum, epData] of episodes) {
          if (!Number.isInteger(epNum) || epNum < 1) continue;
          seen.add(`${seasonNum}.${epNum}`);
          // An air date TVDB has dropped is left as it was.
          const fields = {
            tvdbId: epData?.tvdbId,
            title: epData?.title,
            airsBeforeSeason: epData?.airsBeforeSeason,
            airsBeforeEpisode: epData?.airsBeforeEpisode,
            airsAfterSeason: epData?.airsAfterSeason,
          };
          if (epData?.aired) fields.aired = epData.aired;
          if (seasonNum === 0) {
            freshSeason0.set(epNum, {
              ...fields,
              runtime: epData?.runtime,
              lastUpdated: epData?.lastUpdated,
            });
            continue;
          }
          epd.setEpisode(ed, seasonNum, epNum, fields);
        }
      }
      tvdbOk =
        Array.isArray(tvdbMap) && tvdbMap.length > 0 && !tvdbMap.partial;
    } catch (e) {
      unilog(30, `tvdb ${showName}: ${e.message}`);
    }
  }

  // Each fresh season 0 entry's TVDB tags, read for the entries TVDB has
  // changed since they were last read. Before the disk scan, so the sort below
  // runs with no wait between the scan and it.
  if (freshSeason0.size > 0) await season0.readTags(showName, rec, freshSeason0);

  // 2. Disk scan — authoritative file name + resolution, plus date/size/noFiles.
  let diskMs = 0;
  if (sources.includes("disk")) {
    const diskStart = Date.now();
    try {
      const diskInfo = await getShowDiskInfo(folder);
      if (diskInfo) {
        const [newDate, newSize, diskByEp] = diskInfo;
        rec.date = newDate;
        rec.size = newSize;
        rec.noFiles = false;
        // Clear files for episodes no longer present on disk.
        epd.forEachEpisode(ed, (s, e) => {
          if (epd.hasFile(ed, s, e) && !diskByEp[s]?.[e])
            epd.clearFile(ed, s, e);
        });
        for (const [sStr, eps] of Object.entries(diskByEp || {})) {
          const s = Number(sStr);
          for (const [eStr, info] of Object.entries(eps)) {
            const e = Number(eStr);
            const fileVal = folderDiffers
              ? `${folder}//${info.file}`
              : info.file;
            seen.add(`${s}.${e}`);
            epd.setEpisode(ed, s, e, {
              file: fileVal,
              res: info.res,
            });
          }
        }
      } else if (!rec.noFiles) {
        rec.noFiles = true;
        rec.date = null;
        rec.size = 0;
        // No folder on disk: clear all files.
        epd.forEachEpisode(ed, (s, e) => {
          if (epd.hasFile(ed, s, e)) epd.clearFile(ed, s, e);
        });
      }
      // A null diskInfo means the folder is genuinely absent, which is just as
      // authoritative as a successful scan — both vouch for zero extra files.
      diskOk = true;
    } catch (e) {
      unilog(32, `disk ${showName}: ${e.message}`);
    }
    diskMs = Date.now() - diskStart;
  }

  // Slow-path diagnostic: the map pane refresh has been seen taking several
  // seconds; log it when a single refresh is slow so it is captured without
  // flooding the periodic sweep.
  if (diskMs > 1500) {
    unilog(2515, `slow refreshEpisodeData ${showName}: disk=${diskMs}ms sources=${sources.join("+")}`);
  }

  // Shows out of the library never keep files: each episode loses its file,
  // res and pos, and keeps everything else.
  if (!rec.inLibrary) epd.stripFileFacts(ed);

  // Season 0 sorted by the counting rule: counted specials stay in the
  // episodes, the rest go to the show's extras. Nothing awaits between here
  // and the disk scan's writes, so no one ever sees the show half sorted.
  season0.sortSeason0(rec, freshSeason0, tvdbOk);

  // Prune ghost episodes: slots left behind by an episode that has since
  // vanished from TVDB and the disk, which nothing else ever removed. Only
  // safe when both sources ran and answered — a TVDB outage would leave `seen`
  // short and eat real episodes.
  if (sources.includes("tvdb") && sources.includes("disk") && tvdbOk && diskOk) {
    const ghosts = epd.pruneGhosts(ed, seen);
    if (ghosts.length > 0) {
      const list = ghosts
        .map(
          ({ season, episode }) =>
            `s${String(season).padStart(2, "0")}e${String(episode).padStart(2, "0")}`,
        )
        .join(" ");
      unilog(1939, `pruned ${ghosts.length} ghost episode(s) from ${showName}: ${list}`);
    }
  }

  // The show's computed values follow its fresh episodes.
  tvdb.refreshDerived(showName);

  return ed;
}
