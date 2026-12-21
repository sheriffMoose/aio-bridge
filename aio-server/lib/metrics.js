const os = require('os');
const cp = require('child_process');

const KEYS = 'cpu_pct cpu_temp cpu_w ram_pct ram_gb ping_ms vram_pct vram_gb fps gpu_pct gpu_temp gpu_w'.split(' ');
const STALE_MS = 3000; // a value older than this is null
const IDLE_MS = 10000; // samplers stop this long after the last touch
const HISTORY = 60;
const SESSION = 'even-pcstats';
const PRESENTMON = 'C:\\Tools\\PresentMon\\PresentMon.exe';
// A host name or IPv4; no leading "-" so it can't be read as a ping.exe option.
const HOST = /^[a-z0-9][a-z0-9.-]{0,252}$/;

const round1 = (n) => Math.round(n * 10) / 10;
const num = (s) => {
  const t = String(s).trim();
  const n = Number(t);
  return t === '' || !Number.isFinite(n) ? null : n; // "[N/A]" and headers -> null
};

function parseSmi(line) {
  const [util, temp, power, used, total] = line.split(',').map(num);
  return {
    gpu_pct: util,
    gpu_temp: temp === null ? null : round1(temp),
    gpu_w: power === null ? null : round1(power),
    vram_pct: used === null || !total ? null : Math.round((used / total) * 100),
    vram_gb: used === null ? null : round1(used / 1024),
  };
}

// Energy Meter reports milliwatts.
function parseTypeperf(line) {
  const n = num(line.split(',').pop().replace(/"/g, ''));
  return n === null ? null : round1(n / 1000);
}

// HWiNFO "Gadget" export: Label<n> / Value<n> ("46.0 °C") / ValueRaw<n>. Take the CPU Package temperature.
function parseVsb(text) {
  const f = {};
  for (const m of text.matchAll(/^\s*(Label|Value|ValueRaw)(\d+)\s+REG_SZ\s+(.*?)\s*$/gm)) f[m[1] + m[2]] = m[3];
  for (const k of Object.keys(f)) {
    const i = k.match(/^Label(\d+)$/)?.[1];
    if (!i || !/CPU Package/i.test(f[k])) continue;
    const isTemp = f['Value' + i] !== undefined ? /C$/.test(f['Value' + i]) : !/power/i.test(f[k]);
    const v = isTemp ? num(f['ValueRaw' + i]) : null;
    if (v !== null) return v;
  }
  return null;
}

// ping.exe reply line: "time=15ms" or "time<1ms" (any language). No reply -> null.
function parsePing(out) {
  const reply = out.split(/\r?\n/).find((l) => /TTL=/i.test(l)); // "Destination host unreachable" replies have no TTL
  if (!reply) return null;
  if (/<\s*1\s*ms/i.test(reply)) return 1;
  const m = reply.match(/=\s*(\d+)\s*ms/i);
  return m ? Number(m[1]) : null;
}

class FpsCounter {
  constructor() {
    this.rows = []; // [app, time]
  }
  add(app, now) {
    this.rows.push([app, now]);
  }
  fps(now) {
    this.rows = this.rows.filter(([, t]) => t > now - 1000);
    const per = {};
    for (const [app] of this.rows) if (app.toLowerCase() !== 'dwm.exe') per[app] = (per[app] ?? 0) + 1;
    return Math.max(0, ...Object.values(per)) || null;
  }
}

function realDeps() {
  return {
    spawn: (cmd, args) => cp.spawn(cmd, args, { windowsHide: true, stdio: ['ignore', 'pipe', 'ignore'] }),
    regQuery: () =>
      new Promise((resolve, reject) =>
        cp.execFile('reg', ['query', 'HKCU\\Software\\HWiNFO64\\VSB'], { windowsHide: true, timeout: 900 }, (e, out) =>
          e ? reject(e) : resolve(out),
        ),
      ),
    // argument array, no shell: the host is never interpreted
    ping: (host) =>
      new Promise((resolve) =>
        cp.execFile('ping', ['-n', '1', '-w', '1000', host], { windowsHide: true, timeout: 3000 }, (e, out) =>
          resolve(parsePing(String(out ?? ''))),
        ),
      ),
    now: Date.now,
    setInterval,
    clearInterval,
  };
}

const lineSplitter = (onLine) => {
  let buf = '';
  return (data) => {
    buf += data;
    const parts = buf.split(/\r?\n/);
    buf = parts.pop();
    parts.forEach((l) => l.trim() && onLine(l));
  };
};

class Metrics {
  constructor(deps = {}) {
    Object.assign(this, realDeps(), deps);
    this.vals = {}; // key -> {v, at}
    this.history = Object.fromEntries(KEYS.map((k) => [k, []]));
    this.children = {}; // sampler name -> child
    this.fps = new FpsCounter();
    this.timer = null;
    this.lastTouch = 0;
    this.lastPing = -Infinity;
    this.pinging = false;
    this.pingHost = 'www.google.com';
    this.cpuPrev = null;
    this.terminating = null; // running --terminate_existing_session child
    let header = null; // PresentMon: index of the Application column
    this.samplers = {
      smi: [
        'nvidia-smi',
        [
          '--query-gpu=utilization.gpu,temperature.gpu,power.draw,memory.used,memory.total',
          '--format=csv,noheader,nounits',
          '-lms',
          '1000',
        ],
        (l) => Object.entries(parseSmi(l)).forEach(([k, v]) => this.set(k, v)),
      ],
      typeperf: [
        'typeperf',
        ['\\Energy Meter(rapl_package0_pkg)\\Power', '-si', '1'],
        (l) => this.set('cpu_w', parseTypeperf(l)),
      ],
      presentmon: [
        PRESENTMON,
        ['--output_stdout', '--stop_existing_session', '--session_name', SESSION],
        (l) => {
          const cols = l.split(',');
          if (cols.includes('Application')) header = cols.indexOf('Application');
          else if (header !== null && cols[header]) this.fps.add(cols[header], this.now());
        },
      ],
    };
  }

  set(key, v) {
    if (v !== null && v !== undefined) this.vals[key] = { v, at: this.now() };
  }

  snapshot() {
    const now = this.now();
    const fresh = (k) => (this.vals[k] && now - this.vals[k].at <= STALE_MS ? this.vals[k].v : null);
    return { ts: now, values: Object.fromEntries(KEYS.map((k) => [k, fresh(k)])), history: this.history };
  }

  // Called per request: starts missing samplers and keeps them alive. [ping] is the ping target, if valid.
  touch(ping) {
    this.lastTouch = this.now();
    if (typeof ping === 'string' && HOST.test(ping) && ping !== this.pingHost) {
      this.pingHost = ping;
      this.history.ping_ms = []; // don't mix hosts
      delete this.vals.ping_ms;
    }
    for (const [name, [cmd, args, onLine]] of Object.entries(this.samplers)) {
      if (this.children[name] || (name === 'presentmon' && this.terminating)) continue; // not while its session is being ended
      try {
        const child = this.spawn(cmd, args);
        const gone = () => {
          if (this.children[name] === child) delete this.children[name]; // respawned on the next touch
        };
        child.on('exit', gone);
        child.on('error', gone);
        child.stdout?.on('data', lineSplitter(onLine));
        this.children[name] = child;
      } catch {} // missing exe: its metrics stay null
    }
    if (!this.timer) {
      this.timer = this.setInterval(() => this.tick().catch(() => {}), 1000);
      this.timer.unref?.();
    }
  }

  stop() {
    const hadPresentMon = !!this.children.presentmon;
    for (const c of Object.values(this.children)) c.kill();
    this.children = {};
    if (hadPresentMon)
      try {
        // A hard-killed PresentMon can leave its ETW session running (costing FPS): end it explicitly, and
        // don't restart PresentMon until that finishes or it would end the new session.
        const end = this.spawn(PRESENTMON, ['--terminate_existing_session', '--session_name', SESSION]);
        const done = () => {
          if (this.terminating === end) this.terminating = null;
        };
        end.on('exit', done);
        end.on('error', done);
        this.terminating = end;
      } catch {}
    this.clearInterval(this.timer);
    this.timer = null;
    // the next session starts fresh: no sparkline joining hours-old samples to now
    this.history = Object.fromEntries(KEYS.map((k) => [k, []]));
    this.cpuPrev = null;
  }

  async tick() {
    const now = this.now();
    if (now - this.lastTouch > IDLE_MS) return this.stop();

    const cpus = os
      .cpus()
      .reduce(
        (a, c) => ({ idle: a.idle + c.times.idle, total: a.total + Object.values(c.times).reduce((x, y) => x + y, 0) }),
        { idle: 0, total: 0 },
      );
    if (this.cpuPrev && cpus.total > this.cpuPrev.total)
      this.set('cpu_pct', Math.round((1 - (cpus.idle - this.cpuPrev.idle) / (cpus.total - this.cpuPrev.total)) * 100));
    this.cpuPrev = cpus;
    const total = os.totalmem();
    const used = total - os.freemem();
    this.set('ram_pct', Math.round((used / total) * 100));
    this.set('ram_gb', round1(used / 2 ** 30));
    this.set('fps', this.fps.fps(now));

    if (now - this.lastPing >= 2000 && !this.pinging) {
      this.lastPing = now;
      this.pinging = true;
      const host = this.pingHost;
      this.ping(host)
        .then((ms) => host === this.pingHost && this.set('ping_ms', ms)) // null (no reply) -> stale -> null
        .catch(() => {})
        .finally(() => (this.pinging = false));
    }
    try {
      this.set('cpu_temp', parseVsb(await this.regQuery()));
    } catch {} // HWiNFO not running or Gadget reporting off

    const { values } = this.snapshot();
    for (const k of KEYS) {
      const h = this.history[k];
      h.push(values[k]);
      if (h.length > HISTORY) h.shift();
    }
  }
}

module.exports = { KEYS, parseSmi, parseTypeperf, parseVsb, parsePing, FpsCounter, Metrics };
