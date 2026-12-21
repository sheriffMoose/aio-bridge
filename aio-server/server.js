// GET /v1/metrics[?ping=<host>] for the PC Stats glasses plugin (via AIO Bridge). Samplers run only while it is being polled.
const http = require('http');
const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { Metrics } = require('./lib/metrics');
const { createTailnet } = require('./lib/tailnet');
const { hostOk, isSelf, pairAddresses, pairPage } = require('./lib/pair');

const qrScript = fs.readFileSync(path.join(__dirname, 'lib', 'vendor', 'qrcode.js'));

const send = (res, code, obj) => {
  res.writeHead(code, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify(obj));
};

function createHandler({ token, metrics, allowed = () => true, pair }) {
  const same = (a, b) => {
    a = Buffer.from(a);
    b = Buffer.from(b);
    return a.length === b.length && crypto.timingSafeEqual(a, b);
  };
  return (req, res) => {
    const route = req.url.split('?')[0];
    if (pair && req.method === 'GET' && (route === '/pair' || route === '/pair/qrcode.js')) {
      if (!pair.isSelf(req.socket.remoteAddress) || !hostOk(req.headers.host))
        return send(res, 403, { error: 'not your device' });
      const js = route !== '/pair';
      res.writeHead(200, {
        'Content-Type': js ? 'application/javascript' : 'text/html; charset=utf-8',
        'Cache-Control': 'no-store',
      });
      return res.end(js ? qrScript : pair.page());
    }
    if (!allowed(req.socket.remoteAddress)) return send(res, 403, { error: 'not your device' });
    if (!same(req.headers.authorization || '', `Bearer ${token}`)) return send(res, 401, { error: 'unauthorized' });
    if (req.method === 'GET' && route === '/v1/metrics') {
      metrics.touch(new URL(req.url, 'http://x').searchParams.get('ping')); // validated by Metrics
      return send(res, 200, metrics.snapshot());
    }
    send(res, 404, { error: 'not found' });
  };
}

async function main() {
  const file = path.join(__dirname, 'token.txt');
  if (!fs.existsSync(file)) fs.writeFileSync(file, crypto.randomBytes(32).toString('hex'));
  const token = fs.readFileSync(file, 'utf8').trim();
  const port = Number(process.env.PORT || 18795);
  const metrics = new Metrics();
  process.on('exit', () => metrics.stop()); // also ends the PresentMon ETW session
  for (const sig of ['SIGINT', 'SIGTERM']) process.on(sig, () => process.exit());
  let allowed;
  if (process.env.AIO_TAILNET === '1') {
    const tailnet = createTailnet({ filter: (d) => d.os === 'android' });
    await tailnet.refresh();
    console.log(
      tailnet.available() ? `tailnet: on, ${tailnet.devices().length} devices` : 'tailnet: unavailable, token only',
    );
    const stop = tailnet.start({ app: 'pc', port, token });
    process.on('exit', stop);
    allowed = tailnet.allowed;
  }
  const tailnetOnly = process.env.AIO_TAILNET === '1';
  const page = () =>
    pairPage({
      app: 'pc',
      title: 'aio-server',
      panel: 'PC Stats',
      host: os.hostname(),
      token,
      addresses: pairAddresses({ port, tailnetOnly }),
    });
  http.createServer(createHandler({ token, metrics, allowed, pair: { page, isSelf } })).listen(port, '0.0.0.0', () => {
    console.log(`aio-server on http://0.0.0.0:${port}/v1/metrics`);
    console.log(`pair: open http://127.0.0.1:${port}/pair on this PC`);
  });
}

if (require.main === module) main();

module.exports = { createHandler };
