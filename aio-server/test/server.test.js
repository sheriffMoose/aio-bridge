const test = require('node:test');
const assert = require('node:assert');
const http = require('node:http');
const { createHandler } = require('../server');

test('GET /v1/metrics: auth, route, touch', async () => {
  let touched = 0;
  let pinged;
  const snap = { ts: 1, values: { cpu_pct: 3 }, history: {} };
  const metrics = { touch: (p) => (touched++, (pinged = p)), snapshot: () => snap };
  const server = http.createServer(createHandler({ token: 'secret', metrics }));
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const get = (path, auth) =>
    new Promise((resolve, reject) =>
      http
        .get(
          { port: server.address().port, host: '127.0.0.1', path, headers: auth ? { authorization: auth } : {} },
          (res) => {
            let b = '';
            res.on('data', (d) => (b += d));
            res.on('end', () => resolve({ code: res.statusCode, body: b }));
          },
        )
        .on('error', reject),
    );
  try {
    const ok = await get('/v1/metrics', 'Bearer secret');
    assert.strictEqual(ok.code, 200);
    assert.deepStrictEqual(JSON.parse(ok.body), snap);
    assert.strictEqual(touched, 1);
    assert.strictEqual(pinged, null);
    await get('/v1/metrics?ping=1.1.1.1', 'Bearer secret');
    assert.strictEqual(pinged, '1.1.1.1');
    assert.strictEqual((await get('/v1/metrics')).code, 401);
    assert.strictEqual((await get('/v1/metrics', 'Bearer nope')).code, 401);
    assert.strictEqual((await get('/x', 'Bearer secret')).code, 404);
    assert.strictEqual(touched, 2);
  } finally {
    server.close();
  }
});

async function call(allowed, auth) {
  const metrics = { touch() {}, snapshot: () => ({}) };
  const server = http.createServer(createHandler({ token: 'secret', metrics, allowed }));
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  try {
    return await new Promise((resolve, reject) =>
      http
        .get(
          { port: server.address().port, host: '127.0.0.1', path: '/v1/metrics', headers: { authorization: auth } },
          (res) => {
            let b = '';
            res.on('data', (d) => (b += d));
            res.on('end', () => resolve({ code: res.statusCode, body: b }));
          },
        )
        .on('error', reject),
    );
  } finally {
    server.close();
  }
}

test('refuses a non-allowed caller before the token', async () => {
  const r = await call(() => false, 'Bearer secret');
  assert.strictEqual(r.code, 403);
  assert.deepStrictEqual(JSON.parse(r.body), { error: 'not your device' });
});

test("allowed caller keeps today's auth", async () => {
  assert.strictEqual((await call(() => true, 'Bearer nope')).code, 401);
  assert.strictEqual((await call(() => true, 'Bearer secret')).code, 200);
});

test("allowed gets the caller's address", async () => {
  const seen = [];
  await call((ip) => (seen.push(ip), true), 'Bearer secret');
  assert.match(seen[0], /^(::ffff:)?127\.0\.0\.1$/);
});
