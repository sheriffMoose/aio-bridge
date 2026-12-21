const test = require('node:test');
const assert = require('node:assert');
const { parseStatus, createTailnet } = require('../lib/tailnet');
const fixture = require('./fixtures/tailscale-status.json');

const PHONE = '100.118.44.69';
const android = (d) => d.os === 'android';
const make = (opts = {}) => createTailnet({ status: async () => fixture, filter: android, log: () => {}, ...opts });

test('parseStatus keeps self and same-user peers', () => {
  const { self, devices } = parseStatus(fixture);
  assert.deepStrictEqual(self, { name: 'DESKTOP-ORION', ip: '100.84.78.41' });
  assert.strictEqual(devices.length, 4);
  assert.ok(!devices.some((d) => d.ip === '100.99.0.9'));
  assert.deepStrictEqual(
    devices.find((d) => d.os === 'android'),
    {
      name: "Mostafa's Z Fold7",
      os: 'android',
      ip: PHONE,
      online: true,
    },
  );
});

test('allowed with android filter', async () => {
  const t = make();
  await t.refresh();
  for (const ip of [PHONE, `::ffff:${PHONE}`, '127.0.0.1']) assert.strictEqual(t.allowed(ip), true, ip);
  for (const ip of ['100.76.204.58', '100.99.0.9', '192.168.1.5']) assert.strictEqual(t.allowed(ip), false, ip);
});

test('allowed refuses a foreign-user peer', async () => {
  const t = make({ filter: () => true });
  await t.refresh();
  assert.strictEqual(t.allowed('100.99.0.9'), false);
  assert.strictEqual(t.allowed('100.76.204.58'), true);
});

test('refused IP logged once per hour', async () => {
  const lines = [];
  let clock = 1000;
  const t = make({ log: (m) => lines.push(m), now: () => clock });
  await t.refresh();
  t.allowed('192.168.1.5');
  t.allowed('192.168.1.5');
  assert.strictEqual(lines.length, 1);
  clock += 3600001;
  t.allowed('192.168.1.5');
  assert.strictEqual(lines.length, 2);
});

test('unavailable means token-only', async () => {
  const t = make({ status: async () => Promise.reject(new Error('no tailscale')) });
  assert.strictEqual(await t.refresh(), false);
  assert.strictEqual(t.available(), false);
  assert.strictEqual(t.allowed('1.2.3.4'), true);
});

test('refresh failure keeps the last good list for one cycle then falls back', async () => {
  let ok = true;
  const t = make({ status: async () => (ok ? fixture : Promise.reject(new Error('down'))) });
  assert.strictEqual(await t.refresh(), true);
  ok = false;
  assert.strictEqual(await t.refresh(), false);
  assert.strictEqual(t.available(), true);
  assert.strictEqual(t.allowed(PHONE), true);
  assert.strictEqual(t.allowed('1.2.3.4'), false);
  await t.refresh();
  assert.strictEqual(t.available(), false);
  assert.strictEqual(t.allowed('1.2.3.4'), true);
});

test('self and devices expose the last good status', async () => {
  const t = make();
  assert.strictEqual(t.self(), null);
  assert.deepStrictEqual(t.devices(), []);
  await t.refresh();
  assert.deepStrictEqual(t.self(), { name: 'DESKTOP-ORION', ip: '100.84.78.41' });
  assert.strictEqual(t.devices().length, 4);
});

test('offer posts to online android devices until acked', async () => {
  const calls = [];
  let reply = 200;
  const post = async (url, body) => {
    calls.push({ url, body });
    if (reply === 'throw') throw new Error('timeout');
    return reply;
  };
  const t = make({ post });
  await t.refresh();
  const token = 't'.repeat(64);
  await t.offer({ app: 'pc', port: 18795, token });
  assert.strictEqual(calls.length, 1);
  assert.strictEqual(calls[0].url, `http://${PHONE}:8772/v1/offer`);
  assert.deepStrictEqual(calls[0].body, {
    app: 'pc',
    url: 'http://100.84.78.41:18795',
    token,
    host: 'DESKTOP-ORION',
  });
  await t.offer({ app: 'pc', port: 18795, token });
  assert.strictEqual(calls.length, 1);
  await t.offer({ app: 'pc', port: 18795, token: 'u'.repeat(64) });
  assert.strictEqual(calls.length, 2);
  for (const r of ['throw', 500]) {
    reply = r;
    const tok = String(r).repeat(20);
    await t.offer({ app: 'pc', port: 18795, token: tok });
    const n = calls.length;
    reply = 200;
    await t.offer({ app: 'pc', port: 18795, token: tok });
    assert.strictEqual(calls.length, n + 1, `retried after ${r}`);
  }
});

test('a stopped daemon is a failure, not an empty list', async () => {
  const t = make({ status: async () => ({ ...fixture, BackendState: 'Stopped' }) });
  assert.strictEqual(await t.refresh(), false);
  await t.refresh();
  assert.strictEqual(t.available(), false);
  assert.throws(() => parseStatus({ ...fixture, BackendState: 'Stopped' }));
});

test('an offline android device gets no offer', async () => {
  const calls = [];
  const peer = { HostName: 'old-phone', OS: 'android', TailscaleIPs: ['100.70.0.1'], Online: false };
  const status = async () => ({
    ...fixture,
    Peer: { ...fixture.Peer, off: { ...peer, UserID: fixture.Self.UserID } },
  });
  const t = make({ status, post: async (url) => (calls.push(url), 200) });
  await t.refresh();
  await t.offer({ app: 'pc', port: 1, token: 't'.repeat(20) });
  assert.deepStrictEqual(calls, [`http://${PHONE}:8772/v1/offer`]);
});
