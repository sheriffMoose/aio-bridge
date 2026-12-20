import { gauges, type Gauge } from "./gauges";
import { symbol } from "./symbols";

/** The Even app's phone page: every device as a card, or first what to do when something is missing. */
export function phoneHtml(
  s: Parameters<typeof gauges>[0],
  note: string,
  idle: string,
): string {
  const list = gauges(s, Infinity, (n) => n);
  const top =
    note === idle
      ? `<p class="live">${symbol("sensors")}Live on your glasses</p>`
      : `<section class="todo">${symbol("info")}<p>${esc(note)}</p></section>`;
  return `${top}<div class="grid">${list.map(card).join("")}</div>
<section class="help"><h2>How to use</h2><ul>
<li>Open Battery Status on your glasses: the same gauges show there.</li>
<li>Double tap the temple or the ring to exit.</li>
<li>Needs the AIO Bridge app running on this phone. To see earbuds, allow Nearby devices in AIO Bridge.</li>
</ul></section>`;
}

const R = 34;
const C = 2 * Math.PI * R;
// A 270° arc like the glasses' gauge, open at the bottom.
const arc = (frac: number, cls: string) =>
  `<circle class="${cls}" cx="40" cy="40" r="${R}" stroke-dasharray="${(C * 0.75 * frac).toFixed(1)} ${C.toFixed(1)}" transform="rotate(135 40 40)"/>`;

function card(g: Gauge): string {
  const p = g.percent;
  const value = p === null ? "" : arc(p / 100, p <= 15 ? "low" : "level");
  return `<div class="card"><svg viewBox="0 0 80 80">${arc(1, "track")}${value}
<text x="40" y="46">${p === null ? "–" : `${p}%`}</text></svg>
<div class="name">${esc(g.name)}</div>${g.charging ? `<div class="charging">${symbol("bolt")}Charging</div>` : ""}</div>`;
}

const esc = (t: string) =>
  t.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
