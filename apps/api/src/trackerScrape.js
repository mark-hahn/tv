// Ask public UDP trackers (BEP 15 scrape) how many seeds a torrent has.
// Public indexes (Limetorrents, EZTV) show seed counts that can be years old.
// Check: node trackerScrape.js <40-hex info hash>

import dgram from "node:dgram";
import crypto from "node:crypto";

// Added to magnets built from a bare hash, and always asked when scraping.
export const PUBLIC_TRACKERS = [
  "udp://tracker.opentrackr.org:1337/announce",
  "udp://open.demonii.com:1337/announce",
  "udp://open.stealth.si:80/announce",
  "udp://tracker.torrent.eu.org:451/announce",
  "udp://explodie.org:6969/announce",
];

const SCRAPE_TIMEOUT_MS = 4000;
const PROTOCOL_ID = Buffer.from("0000041727101980", "hex");

function u32(n) {
  const b = Buffer.alloc(4);
  b.writeUInt32BE(n);
  return b;
}

// Seeds one tracker reports, or null when it doesn't answer.
function scrapeOne(trackerUrl, hashHex) {
  const m = /^udp:\/\/([^:/]+):(\d+)/i.exec(trackerUrl);
  if (!m) return Promise.resolve(null);
  const host = m[1];
  const port = Number(m[2]);
  return new Promise((resolve) => {
    const sock = dgram.createSocket("udp4");
    const tid = crypto.randomBytes(4);
    let finished = false;
    const done = (v) => {
      if (finished) return;
      finished = true;
      clearTimeout(timer);
      sock.close();
      resolve(v);
    };
    const timer = setTimeout(() => done(null), SCRAPE_TIMEOUT_MS);
    const send = (buf) =>
      sock.send(buf, port, host, (err) => err && done(null));
    sock.on("error", () => done(null));
    sock.on("message", (msg) => {
      if (msg.length < 8 || !msg.subarray(4, 8).equals(tid)) return;
      const action = msg.readUInt32BE(0);
      if (action === 0 && msg.length >= 16) {
        const connId = msg.subarray(8, 16);
        send(Buffer.concat([connId, u32(2), tid, Buffer.from(hashHex, "hex")]));
      } else if (action === 2 && msg.length >= 20) {
        done(msg.readUInt32BE(8));
      } else {
        done(null);
      }
    });
    send(Buffer.concat([PROTOCOL_ID, u32(0), tid]));
  });
}

// { checked, answered, seeds }: seeds is the most any answering tracker reports.
export async function scrapeSeeds(hashHex, trackers) {
  const udp = [...new Set([...trackers, ...PUBLIC_TRACKERS])].filter((t) =>
    /^udp:\/\//i.test(t),
  );
  const results = await Promise.all(udp.map((t) => scrapeOne(t, hashHex)));
  const answered = results.filter((r) => r !== null);
  return {
    checked: udp.length,
    answered: answered.length,
    seeds: answered.length ? Math.max(...answered) : 0,
  };
}

if (import.meta.url === `file://${process.argv[1]}`) {
  console.log(await scrapeSeeds(process.argv[2], [])); // no-unilog
}
