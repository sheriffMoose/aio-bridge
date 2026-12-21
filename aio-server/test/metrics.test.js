const test = require('node:test');
const assert = require('node:assert');
const { EventEmitter } = require('node:events');
const { parseSmi, parseTypeperf, parseVsb, FpsCounter, Metrics } = require('../lib/metrics');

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
    tcpPing: async () => 12,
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

test('Metrics: children are killed 10 s after the last touch', async () => {
  const { t, children, m } = setup();
  m.touch();
  t.now += 9000;
  await m.tick();
  assert.ok(children.every((c) => !c.killed));
  t.now += 2000;
  await m.tick();
  assert.ok(children.slice(0, 3).every((c) => c.killed));
  const end = children[3];
  assert.ok(end.cmd.endsWith('PresentMon.exe'));
  assert.deepStrictEqual(end.args, ['--terminate_existing_session', '--session_name', 'even-pcstats']);
});
