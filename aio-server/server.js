// GET /v1/metrics[?ping=<host>] for the PC Stats glasses plugin (via AIO Bridge). Samplers run only while it is being polled.
const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const { Metrics } = require('./lib/metrics');

const send = (res, code, obj) => {
  res.writeHead(code, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify(obj));
};

function createHandler({ token, metrics }) {
  const same = (a, b) => {
    a = Buffer.from(a);
    b = Buffer.from(b);
    return a.length === b.length && crypto.timingSafeEqual(a, b);
  };
  return (req, res) => {
    if (!same(req.headers.authorization || '', `Bearer ${token}`)) return send(res, 401, { error: 'unauthorized' });
    if (req.method === 'GET' && req.url.split('?')[0] === '/v1/metrics') {
      metrics.touch(new URL(req.url, 'http://x').searchParams.get('ping')); // validated by Metrics
      return send(res, 200, metrics.snapshot());
    }
    send(res, 404, { error: 'not found' });
  };
}

function main() {
  const file = path.join(__dirname, 'token.txt');
  if (!fs.existsSync(file)) fs.writeFileSync(file, crypto.randomBytes(32).toString('hex'));
  const token = fs.readFileSync(file, 'utf8').trim();
  const port = Number(process.env.PORT || 18795);
  const metrics = new Metrics();
  process.on('exit', () => metrics.stop()); // also ends the PresentMon ETW session
  for (const sig of ['SIGINT', 'SIGTERM']) process.on(sig, () => process.exit());
  http
    .createServer(createHandler({ token, metrics }))
    .listen(port, '0.0.0.0', () => console.log(`aio-server on http://0.0.0.0:${port}/v1/metrics`));
}

if (require.main === module) main();

module.exports = { createHandler };
