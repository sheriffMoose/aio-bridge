// Local-only /pair page: QR codes the AIO Bridge phone app scans to pair this PC app. Shared verbatim with even-agent.
const os = require('os');

const isTailscale = (ip) => {
  const [a, b] = ip.split('.').map(Number);
  return a === 100 && b >= 64 && b <= 127;
};

const ipv4s = (interfaces) =>
  Object.entries(interfaces).flatMap(([name, list]) =>
    (list || []).filter((i) => i && i.family === 'IPv4' && !i.internal).map((i) => ({ name, ip: i.address })),
  );

const isApipa = (ip) => ip.startsWith('169.254.');
const isVirtual = (name) => /^(vEthernet|VirtualBox|VMware)/i.test(name) || /WSL/i.test(name);

function isSelf(ip, interfaces = os.networkInterfaces()) {
  if (!ip) return false;
  ip = ip.replace(/^::ffff:/, '');
  if (ip === '::1' || ip === '127.0.0.1') return true;
  return Object.values(interfaces)
    .flat()
    .some((i) => i && i.family === 'IPv4' && i.address === ip);
}

// Blocks DNS rebinding: a browser sends the attacker's hostname in Host; only localhost or an IP literal passes.
function hostOk(hostHeader) {
  const m = /^(\[[0-9a-f:.]+\]|[^:]+)(:\d+)?$/i.exec(hostHeader || '');
  if (!m) return false;
  const h = m[1].toLowerCase();
  return h === 'localhost' || h.startsWith('[') || /^\d{1,3}(\.\d{1,3}){3}$/.test(h);
}

function pairAddresses({ port, tailnetOnly = false, interfaces = os.networkInterfaces() }) {
  const all = ipv4s(interfaces).filter((i) => !isApipa(i.ip));
  const entry = (label, ip) => ({ label, url: `http://${ip}:${port}` });
  const out = all.filter((i) => isTailscale(i.ip)).map((i) => entry('Tailscale', i.ip));
  if (!tailnetOnly) {
    const lan = all.filter((i) => !isTailscale(i.ip));
    // Stable sort: real adapters first, Hyper-V/WSL/VM adapters last.
    lan.sort((x, y) => isVirtual(x.name) - isVirtual(y.name));
    out.push(...lan.map((i) => entry(i.name, i.ip)));
  }
  return out;
}

const pairPayload = ({ app, url, token, host }) =>
  `aiobridge:pair?app=${encodeURIComponent(app)}&url=${encodeURIComponent(url)}&token=${encodeURIComponent(token)}` +
  `&host=${encodeURIComponent(host)}`;

const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);

function pairPage({ app, title, panel, host, token, addresses }) {
  const items = addresses.map((a) => ({
    label: a.label,
    url: a.url,
    payload: pairPayload({ app, url: a.url, token, host }),
  }));
  const data = JSON.stringify(items).replace(/</g, '\\u003c');
  const options = items.map((a, i) => `<option value="${i}">${esc(a.label)} · ${esc(a.url)}</option>`).join('');
  const picker = items.length > 1 ? `<select id="pick">${options}</select>` : '';
  const body = items.length
    ? `${picker}<div id="qr"></div><p id="addr"></p>`
    : '<p>No network address found for this PC.</p>';
  return `<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(title)} pairing</title>
<style>body{background:#111;color:#eee;font:16px system-ui,sans-serif;text-align:center;padding:2em}
#qr{background:#fff;display:inline-block;padding:16px;margin:1em 0}#qr svg{width:280px;height:280px}
select{font:inherit;padding:.4em;display:block;margin:1em auto}</style></head>
<body><h1>${esc(title)}</h1>
<p>On your phone: AIO Bridge, ${esc(panel)}, Scan QR code.</p>
${body}
<script src="/pair/qrcode.js"></script>
<script>
var items = ${data};
function draw(i) {
  var q = qrcode(0, 'M');
  q.addData(items[i].payload);
  q.make();
  document.getElementById('qr').innerHTML = q.createSvgTag(8, 0);
  document.getElementById('addr').textContent = items[i].url;
}
if (items.length) {
  draw(0);
  var pick = document.getElementById('pick');
  if (pick) pick.onchange = function () { draw(Number(pick.value)); };
}
</script></body></html>`;
}

module.exports = { hostOk, isSelf, pairAddresses, pairPayload, pairPage };
