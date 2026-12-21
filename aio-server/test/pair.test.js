const test = require('node:test');
const assert = require('node:assert');
const { hostOk, isSelf, pairAddresses, pairPayload, pairPage } = require('../lib/pair');

const interfaces = {
  lo: [{ family: 'IPv4', address: '127.0.0.1', internal: true }],
  Tailscale: [
    { family: 'IPv6', address: 'fd7a::1', internal: false },
    { family: 'IPv4', address: '100.84.78.41', internal: false },
  ],
  'vEthernet (WSL)': [{ family: 'IPv4', address: '172.20.0.1', internal: false }],
  'Local Area Connection* 3': [{ family: 'IPv4', address: '169.254.3.4', internal: false }],
  'Wi-Fi': [{ family: 'IPv4', address: '192.168.1.20', internal: false }],
};

test('isSelf: loopback and own interface addresses only', () => {
  for (const ip of ['127.0.0.1', '::1', '::ffff:127.0.0.1', '192.168.1.20', '::ffff:100.84.78.41'])
    assert.strictEqual(isSelf(ip, interfaces), true, ip);
  assert.strictEqual(isSelf('100.118.44.69', interfaces), false);
  assert.strictEqual(isSelf(undefined, interfaces), false);
});

test('pairAddresses: Tailscale first, named LAN, virtual adapters last, no APIPA, tailnetOnly drops LAN', () => {
  assert.deepStrictEqual(pairAddresses({ port: 18795, interfaces }), [
    { label: 'Tailscale', url: 'http://100.84.78.41:18795' },
    { label: 'Wi-Fi', url: 'http://192.168.1.20:18795' },
    { label: 'vEthernet (WSL)', url: 'http://172.20.0.1:18795' },
  ]);
  assert.deepStrictEqual(pairAddresses({ port: 18795, tailnetOnly: true, interfaces }), [
    { label: 'Tailscale', url: 'http://100.84.78.41:18795' },
  ]);
});

test('pairPayload round-trips through URL', () => {
  const input = { app: 'pc', url: 'http://100.84.78.41:18795', token: 'ab&c=d', host: 'MY PC' };
  const raw = pairPayload(input);
  assert.ok(!raw.includes('http://'));
  const u = new URL(raw);
  assert.strictEqual(u.protocol, 'aiobridge:');
  for (const k of Object.keys(input)) assert.strictEqual(u.searchParams.get(k), input[k]);
});

test('pairPage embeds each payload and the QR script', () => {
  const addresses = pairAddresses({ port: 18795, interfaces });
  const args = { app: 'pc', title: 'aio-server', panel: 'PC Stats', host: 'H', token: 't' };
  const html = pairPage({ ...args, addresses });
  for (const a of addresses) assert.ok(html.includes(pairPayload({ ...args, url: a.url })), a.url);
  assert.ok(html.includes('/pair/qrcode.js'));
  assert.ok(html.includes('<select'));
  assert.ok(!pairPage({ ...args, addresses: addresses.slice(0, 1) }).includes('<select'));
});

test('hostOk: localhost or IP literal only', () => {
  for (const h of ['127.0.0.1:18795', 'localhost:18795', '100.84.78.41:18795', '[::1]:18795', '[::1]'])
    assert.strictEqual(hostOk(h), true, h);
  for (const h of ['evil.example.com', 'evil.example.com:18795', '', undefined])
    assert.strictEqual(hostOk(h), false, String(h));
});
