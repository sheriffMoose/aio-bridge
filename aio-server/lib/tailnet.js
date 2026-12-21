// Tailscale device list + offers to the phone. Self-contained (Node built-ins only): copied verbatim into even-agent.
const { execFile } = require('child_process');

const WIN_PATH = 'C:\\Program Files\\Tailscale\\tailscale.exe';
const OFFER_PORT = 8772;
const LOG_EVERY_MS = 3600000;
const ACK_TTL_MS = 600000;

const ipv4 = (d) => (d.TailscaleIPs || []).find((a) => /^\d+\.\d+\.\d+\.\d+$/.test(a));
const toDevice = (d) => ({ name: d.HostName, os: d.OS, ip: ipv4(d), online: !!d.Online });

function parseStatus(json) {
  if (json.BackendState && json.BackendState !== 'Running') throw new Error(`tailscale ${json.BackendState}`);
  const self = json.Self;
  const peers = Object.values(json.Peer || {}).filter((p) => p.UserID === self.UserID);
  return {
    self: { name: self.HostName, ip: ipv4(self) },
    devices: [self, ...peers].map(toDevice),
  };
}

function runOnce(bin) {
  return new Promise((resolve, reject) =>
    execFile(bin, ['status', '--json'], { timeout: 5000, maxBuffer: 8 * 1024 * 1024 }, (err, out) => {
      if (err) return reject(err);
      try {
        resolve(JSON.parse(out));
      } catch (e) {
        reject(e);
      }
    }),
  );
}

// `tailscale` from PATH, else the default Windows install.
const runStatus = () => runOnce('tailscale').catch(() => runOnce(WIN_PATH));

async function defaultPost(url, body) {
  const res = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(3000),
  });
  return res.status;
}

function createTailnet({ status = runStatus, post = defaultPost, filter, log = console.log, now = Date.now }) {
  let state = null; // last good parseStatus result
  let fails = 0;
  const acked = new Map(); // key -> time of the 200 ack; expires so a restarted phone is re-offered
  const badReply = new Set(); // ips already logged for a non-200/202 reply
  let wasOn = null; // last logged mode; null until the first refresh (main() logs the start mode)
  const logged = new Map(); // ip -> time of last "refused" log

  async function refresh() {
    let ok = true;
    try {
      state = parseStatus(await status());
      fails = 0;
    } catch {
      // One missed poll is not an outage: keep the previous list once.
      if (++fails >= 2) state = null;
      ok = false;
    }
    const on = state !== null;
    if (wasOn !== null && on !== wasOn) {
      log(on ? `tailnet: on, ${state.devices.length} devices` : 'tailnet: unavailable, token only');
    }
    wasOn = on;
    return ok;
  }

  const available = () => state !== null;

  function allowed(ip) {
    const addr = String(ip).replace(/^::ffff:/, '');
    if (addr === '127.0.0.1' || !state) return true;
    if (state.devices.some((d) => d.ip === addr && filter(d))) return true;
    const t = now();
    if (t - (logged.get(addr) ?? -Infinity) > LOG_EVERY_MS) {
      logged.set(addr, t);
      log(`tailnet: refused ${addr}`);
    }
    return false;
  }

  async function offer({ app, port, token }) {
    if (!state?.self.ip) return;
    const url = `http://${state.self.ip}:${port}`;
    for (const d of state.devices) {
      if (d.os !== 'android' || !d.online) continue;
      const key = `${d.ip}|${token}|${url}`;
      if (now() - (acked.get(key) ?? -Infinity) < ACK_TTL_MS) continue;
      try {
        const code = await post(`http://${d.ip}:${OFFER_PORT}/v1/offer`, { app, url, token, host: state.self.name });
        if (code === 200) acked.set(key, now());
        else if (code !== 202 && !badReply.has(d.ip)) {
          badReply.add(d.ip);
          log(`tailnet: offer to ${d.ip} got ${code}`);
        }
      } catch {
        // retried on the next offer
      }
    }
  }

  function start(cfg, everyMs = 60000) {
    let busy = false;
    const tick = async () => {
      if (busy) return;
      busy = true;
      try {
        await refresh();
        await offer(cfg);
      } finally {
        busy = false;
      }
    };
    tick();
    const timer = setInterval(tick, everyMs);
    timer.unref();
    return () => clearInterval(timer);
  }

  return {
    refresh,
    available,
    allowed,
    offer,
    start,
    self: () => state?.self ?? null,
    devices: () => state?.devices ?? [],
  };
}

module.exports = { parseStatus, runStatus, createTailnet };
