const test = require('node:test');
const assert = require('node:assert');
const { EventEmitter } = require('node:events');
const { parseSmi, parseTypeperf, parseVsb, parsePing, FpsCounter, Metrics } = require('../lib/metrics');

const KEYS = 'cpu_pct cpu_temp cpu_w ram_pct ram_gb ping_ms vram_pct vram_gb fps gpu_pct gpu_temp gpu_w'.split(' ');

test('parseSmi', () => {
  assert.deepStrictEqual(parseSmi('4, 48, 28.85, 8556, 16303'), {
    gpu_pct: 4,
    gpu_temp: 48,
    gpu_w: 28.9,
    vram_pct: 52,
    vram_gb: 8.4,
  });
  const na = parseSmi('[N/A], [N/A], [N/A], [N/A], [N/A]');
  assert.deepStrictEqual(Object.values(na), [null, null, null, null, null]);
});

test('parseTypeperf', () => {
  assert.strictEqual(parseTypeperf('"12/20/2026 10:00:01.000","49420.16"'), 49.4);
  assert.strictEqual(parseTypeperf('"(PDH-CSV 4.0)","\\\\PC\\Energy Meter(rapl_package0_pkg)\\Power"'), null);
});

const vsb = (extra) => `
HKEY_CURRENT_USER\\Software\\HWiNFO64\\VSB
    Label0    REG_SZ    Core Clocks
    ValueRaw0    REG_SZ    4500.0
${extra}`;

test('parseVsb', () => {
  assert.strictEqual(parseVsb(vsb('    Label3    REG_SZ    CPU Package\n    ValueRaw3    REG_SZ    46.0\n')), 46);
  assert.strictEqual(parseVsb(vsb('')), null);
  // a power sensor named like the package temp is not a temperature
  const power =
    '    Label3    REG_SZ    CPU Package Power\n    Value3    REG_SZ    35.0 W\n    ValueRaw3    REG_SZ    35.0\n';
  assert.strictEqual(parseVsb(vsb(power)), null);
});

test('parsePing', () => {
  assert.strictEqual(parsePing('Reply from 142.250.80.36: bytes=32 time=15ms TTL=117\r\n'), 15);
  assert.strictEqual(parsePing('Reply from 192.168.1.1: bytes=32 time<1ms TTL=64'), 1);
  assert.strictEqual(parsePing('Antwort von 1.1.1.1: Bytes=32 Zeit=9ms TTL=57'), 9);
  assert.strictEqual(parsePing('Request timed out.'), null);
  assert.strictEqual(parsePing('Ping request could not find host nope. Please check the name and try again.'), null);
  assert.strictEqual(parsePing(''), null);
  const unreachable =
    'Reply from 192.168.1.1: Destination host unreachable.\r\n\r\nPing statistics for 8.8.8.8:\r\n    Packets: Sent = 1, Received = 1, Lost = 0 (0% loss),\r\nApproximate round trip times in milli-seconds:\r\n    Minimum = 0ms, Maximum = 0ms, Average = 0ms\r\n';
  assert.strictEqual(parsePing(unreachable), null);
});

test('FpsCounter counts the busiest non-dwm app in the last second', () => {
  const f = new FpsCounter();
  for (let i = 0; i < 60; i++) f.add('game.exe', 5000 + i);
  for (let i = 0; i < 200; i++) f.add('dwm.exe', 5000 + (i % 60));
  assert.strictEqual(f.fps(5999), 60);
  assert.strictEqual(f.fps(7000), null);
});

function fakeChild() {
  const c = new EventEmitter();
  c.stdout = new EventEmitter();
  c.killed = false;
  c.kill = () => (c.killed = true);
  return c;
}

function setup(over = {}) {
  const t = { now: 1000 };
  const children = [];
  const m = new Metrics({
    spawn: (cmd, args) => {
      const c = fakeChild();
      c.cmd = cmd;
      c.args = args;
      children.push(c);
      return c;
    },
    now: () => t.now,
    regQuery: async () => {
      throw new Error('no HWiNFO');
    },
    ping: async () => 12,
    setInterval: () => 1,
    clearInterval: () => {},
    ...over,
  });
  return { t, children, m };
}

test('Metrics: no HWiNFO and silent samplers leave nulls, the rest keeps working', async () => {
  const { t, m } = setup();
  m.touch();
  for (let i = 0; i < 70; i++) {
    t.now += 1000;
    m.touch();
    await m.tick();
  }
  const s = m.snapshot();
  assert.deepStrictEqual(Object.keys(s.values), KEYS);
  assert.strictEqual(s.values.cpu_temp, null);
  assert.strictEqual(s.values.gpu_pct, null);
  assert.strictEqual(typeof s.values.ram_pct, 'number');
  assert.strictEqual(s.values.ping_ms, 12);
  for (const k of KEYS) assert.ok(s.history[k].length <= 60);
  assert.strictEqual(s.history.ram_pct.length, 60);
});

test('Metrics: smi and typeperf lines become values, stale ones become null', async () => {
  const { t, children, m } = setup();
  m.touch();
  const smi = children.find((c) => c.cmd === 'nvidia-smi');
  smi.stdout.emit('data', Buffer.from('4, 48, 28.85, 8556, 16303\n'));
  children.find((c) => c.cmd === 'typeperf').stdout.emit('data', Buffer.from('"t","49420.16"\n'));
  m.touch();
  let v = m.snapshot().values;
  assert.strictEqual(v.gpu_temp, 48);
  assert.strictEqual(v.cpu_w, 49.4);
  t.now += 3500;
  v = m.snapshot().values;
  assert.strictEqual(v.gpu_temp, null);
  assert.strictEqual(v.cpu_w, null);
});

test('Metrics: PresentMon rows give fps by Application column', async () => {
  const { t, children, m } = setup();
  m.touch();
  const pm = children.find((c) => c.cmd.endsWith('PresentMon.exe'));
  pm.stdout.emit('data', Buffer.from('Application,ProcessID,TimeInSeconds\n'));
  for (let i = 0; i < 30; i++) pm.stdout.emit('data', Buffer.from('game.exe,1,0.1\n'));
  await m.tick();
  assert.strictEqual(m.snapshot().values.fps, 30);
});

test('Metrics: a sampler that exits is spawned again on the next touch', () => {
  const { children, m } = setup();
  m.touch();
  const n = children.length;
  children[0].emit('exit');
  m.touch();
  assert.strictEqual(children.length, n + 1);
  m.touch();
  assert.strictEqual(children.length, n + 1);
});

test('Metrics: a spawn error (missing exe) is not fatal and respawns later', () => {
  const { children, m } = setup();
  m.touch();
  children[0].emit('error', new Error('ENOENT'));
  assert.doesNotThrow(() => m.touch());
});

const isEnd = (c) => c.args.includes('--terminate_existing_session');
const END_ARGS = ['--terminate_existing_session', '--session_name', 'even-pcstats'];

async function idleStop(t, m) {
  t.now += 11000;
  await m.tick();
}

test('Metrics: idle stop kills children and ends the PresentMon session', async () => {
  const { t, children, m } = setup();
  m.touch();
  t.now += 9000;
  await m.tick();
  assert.ok(children.every((c) => !c.killed));
  const running = [...children];
  t.now += 2000;
  await m.tick();
  assert.ok(running.every((c) => c.killed));
  const ends = children.filter(isEnd);
  assert.strictEqual(ends.length, 1);
  assert.ok(ends[0].cmd.endsWith('PresentMon.exe'));
  assert.deepStrictEqual(ends[0].args, END_ARGS);
});

test('Metrics: PresentMon is not respawned while the session is being ended', async () => {
  const { t, children, m } = setup();
  m.touch();
  await idleStop(t, m);
  const pmCount = () => children.filter((c) => c.cmd.endsWith('PresentMon.exe') && !isEnd(c)).length;
  assert.strictEqual(pmCount(), 1);
  m.touch();
  assert.strictEqual(pmCount(), 1);
  assert.ok(children.some((c) => c.cmd === 'nvidia-smi' && !c.killed)); // others restart as usual
  children.find(isEnd).emit('exit');
  m.touch();
  assert.strictEqual(pmCount(), 2);
});

test('Metrics: no terminate when PresentMon never ran', async () => {
  const { t, children, m } = setup();
  m.touch();
  children.find((c) => c.cmd.endsWith('PresentMon.exe')).emit('exit');
  await idleStop(t, m);
  assert.strictEqual(children.filter(isEnd).length, 0);
});

test('Metrics: idle stop empties the history', async () => {
  const { t, m } = setup();
  m.touch();
  t.now += 1000;
  await m.tick();
  assert.strictEqual(m.snapshot().history.ram_pct.length, 1);
  await idleStop(t, m);
  for (const k of KEYS) assert.deepStrictEqual(m.snapshot().history[k], []);
  assert.strictEqual(m.cpuPrev, null);
});

test('Metrics: pings the default host, then a valid ?ping host; resets ping history on change', async () => {
  const hosts = [];
  const { t, m } = setup({ ping: async (h) => (hosts.push(h), 20) });
  m.touch();
  const flush = () => new Promise(setImmediate); // let the ping promise settle
  for (let i = 0; i < 3; i++) {
    t.now += 2000;
    await m.tick();
    await flush();
  }
  assert.strictEqual(hosts[0], 'www.google.com');
  assert.ok(m.snapshot().history.ping_ms.length > 0);
  for (const bad of ['-t', 'a b', 'x;calc', 'A'.repeat(254), '']) m.touch(bad);
  m.touch(null);
  assert.strictEqual(m.pingHost, 'www.google.com');
  m.touch('1.1.1.1');
  assert.deepStrictEqual(m.snapshot().history.ping_ms, []);
  assert.strictEqual(m.snapshot().values.ping_ms, null);
  t.now += 2000;
  await m.tick();
  await flush();
  assert.strictEqual(hosts.at(-1), '1.1.1.1');
  assert.strictEqual(m.snapshot().values.ping_ms, 20);
});
