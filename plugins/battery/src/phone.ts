import { gauges, type Gauge } from "./gauges";
import { symbol } from "./symbols";

/** The Even app's phone page: every device as a card, or first what to do when something is missing. */
// Material Symbols (Apache 2.0): touch-app, touch-long, touch-double
const ICONS = {
  tap: "M10.475 22q-.7 0-1.312-.3t-1.038-.85l-5.45-6.925l.475-.5q.5-.525 1.2-.625t1.3.275L7.5 14.2V6q0-.425.288-.712T8.5 5t.725.288t.3.712v5H17q1.25 0 2.125.875T20 14v4q0 1.65-1.175 2.825T16 22zm-6.3-13.5q-.325-.55-.5-1.187T3.5 6q0-2.075 1.463-3.537T8.5 1t3.538 1.463T13.5 6q0 .675-.175 1.313t-.5 1.187l-1.725-1q.2-.35.3-.712T11.5 6q0-1.25-.875-2.125T8.5 3t-2.125.875T5.5 6q0 .425.1.788t.3.712z",
  long: "M8.475 0q2.5 0 4.25 1.75T14.475 6q0 .825-.213 1.588t-.612 1.437l-1.3-.75q.3-.5.463-1.075t.162-1.2q0-1.875-1.312-3.187T8.474 1.5T5.288 2.813T3.975 6q0 .625.15 1.2t.45 1.075L3.275 9q-.4-.65-.6-1.412T2.475 6q0-2.5 1.75-4.25T8.475 0m0 2.5q1.45 0 2.475 1.025T11.975 6q0 .5-.125.938t-.375.837l-1.3-.75q.125-.225.2-.488T10.45 6q0-.825-.587-1.412T8.45 4q-.85 0-1.425.588T6.45 6q0 .275.075.538t.2.487l-1.3.75q-.225-.4-.337-.838T4.975 6q0-1.45 1.013-2.475T8.475 2.5m2 19.5q-.7 0-1.312-.3t-1.038-.85l-5.45-6.925l.475-.5q.5-.525 1.2-.625t1.3.275L7.5 14.2V6q0-.425.288-.712T8.5 5t.725.288t.3.712v5H17q1.25 0 2.125.875T20 14v4q0 1.65-1.175 2.825T16 22z",
  double:
    "m13.975 3.4l1-1.75q1.175.65 1.85 1.825T17.5 6q0 .675-.175 1.313t-.5 1.187l-1.725-1q.2-.35.3-.712T15.5 6q0-.8-.413-1.5t-1.112-1.1m-3.5 18.6q-.7 0-1.312-.3t-1.038-.85l-5.45-6.925l.475-.5q.5-.525 1.2-.625t1.3.275L7.5 14.2V6q0-.425.288-.712T8.5 5t.725.288t.3.712v5H17q1.25 0 2.125.875T20 14v4q0 1.65-1.175 2.825T16 22zm-6.3-13.5q-.325-.55-.5-1.187T3.5 6q0-2.075 1.463-3.537T8.5 1t3.538 1.463T13.5 6q0 .675-.175 1.313t-.5 1.187l-1.725-1q.2-.35.3-.712T11.5 6q0-1.25-.875-2.125T8.5 3t-2.125.875T5.5 6q0 .425.1.788t.3.712z",
};
const icon = (k: keyof typeof ICONS) =>
  `<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="${ICONS[k]}"/></svg>`;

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
<section class="help"><h2>How to use</h2>
<p>Open Battery Status on your glasses: the same gauges show there.</p><ul>
<li>${icon("double")}<span>Double tap the temple or the ring to exit.</span></li>
</ul><p>Needs the AIO Bridge app running on this phone. To see earbuds, allow Nearby devices in AIO Bridge.</p></section>`;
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
