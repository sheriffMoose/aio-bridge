import { parseLayout, type Layout } from "./layout";
import { METRICS } from "./metrics";

const esc = (t: string) =>
  t.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

const dims = (id: string, label: string, n: number) =>
  `<label>${label} <select id="${id}">${[1, 2, 3, 4]
    .map((v) => `<option${v === n ? " selected" : ""}>${v}</option>`)
    .join("")}</select></label>`;

export const DEFAULT_PING = "www.google.com";
const PINGS = [
  [DEFAULT_PING, "Google"],
  ["1.1.1.1", "Cloudflare"],
  ["8.8.8.8", "Google DNS"],
];

/** A host name or IPv4 from what he typed (a URL keeps only its host), or null. Same rule as aio-server. */
export function cleanHost(input: string): string | null {
  let t = input.trim().toLowerCase();
  if (t.includes("://")) {
    try {
      t = new URL(t).hostname;
    } catch {
      return null;
    }
  } else t = t.split(/[/:]/)[0];
  return /^[a-z0-9][a-z0-9.-]{0,252}$/.test(t) ? t : null;
}

const pingCard = (
  ping: string,
  custom: boolean,
  error: boolean,
  typed: string,
) => {
  custom ||= !PINGS.some(([h]) => h === ping);
  const opts = PINGS.map(
    ([h, label]) =>
      `<option value="${h}"${!custom && h === ping ? " selected" : ""}>${label}</option>`,
  ).join("");
  const own = esc(typed || (PINGS.some(([h]) => h === ping) ? "" : ping)); // his text stays, even invalid
  return `<section class="card"><h2>Ping server</h2>
<select id="ping">${opts}<option value="custom"${custom ? " selected" : ""}>Custom…</option></select>
${custom ? `<input id="ping-custom" value="${own}" placeholder="Host or URL" autocapitalize="off">` : ""}
${error ? `<p class="error">Not a valid host name</p>` : ""}
</section>`;
};

export const REFRESHES: [number, string][] = [
  [1, "1 s"],
  [2, "2 s"],
  [5, "5 s"],
];

/** Seconds from storage or the page if it is one of [opts], else [def]. */
export const seconds = (v: unknown, opts: [number, string][], def: number) =>
  opts.find(([n]) => n === Number(v))?.[0] ?? def;

const choice = (id: string, opts: [number, string][], v: number) =>
  `<select id="${id}">${opts
    .map(
      ([n, label]) =>
        `<option value="${n}"${n === v ? " selected" : ""}>${label}</option>`,
    )
    .join("")}</select>`;

const refreshCard = (refresh: number) =>
  `<section class="card"><h2>Glasses refresh</h2>${choice("refresh", REFRESHES, refresh)}</section>`;

/** The glasses poll interval select, in seconds. */
export const readRefresh = (root: HTMLElement) =>
  seconds(
    root.querySelector<HTMLSelectElement>("#refresh")!.value,
    REFRESHES,
    1,
  );

/** The Even app's phone page: what the glasses show, the layout editor, the ping server, then the refresh rate. */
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
  layout: Layout,
  status: string,
  ping = DEFAULT_PING,
  custom = false,
  error = false,
  typed = "",
  refresh = 1,
): string {
  const cell = (key: string | null) =>
    `<select class="cell"><option value="">empty</option>${METRICS.map(
      (m) =>
        `<option value="${m.key}"${m.key === key ? " selected" : layout.cells.includes(m.key) ? " disabled" : ""}>${esc(`${m.label} ${m.unit}`.trim())}</option>`,
    ).join("")}</select>`;
  return `<p class="status">${esc(status)}</p>
<section class="card"><h2>Layout</h2>
<div class="dims">${dims("cols", "Columns", layout.cols)}${dims("rows", "Rows", layout.rows)}</div>
<div class="cells" style="grid-template-columns: repeat(${layout.cols}, 1fr)">${layout.cells.map(cell).join("")}</div>
</section>
${pingCard(ping, custom, error, typed)}
${refreshCard(refresh)}
<section class="help"><h2>How to use</h2><ul>
<li>${icon("tap")}<span>Tap the temple or the ring to switch between tiles and plain text, or to wake the display.</span></li>
<li>${icon("long")}<span>Swipe down (or tap, then hold) to turn the display off.</span></li>
<li>${icon("double")}<span>Double tap to exit.</span></li>
</ul><p>Needs AIO Bridge on this phone and aio-server on the PC.</p></section>`;
}

/** The form back as a layout; new cols/rows keep the existing cells in reading order (parseLayout resizes). */
export function readEditor(root: HTMLElement): Layout {
  const num = (id: string) =>
    Number(root.querySelector<HTMLSelectElement>(`#${id}`)!.value);
  const cells = [
    ...root.querySelectorAll<HTMLSelectElement>("select.cell"),
  ].map((s) => s.value || null);
  return parseLayout(
    JSON.stringify({ cols: num("cols"), rows: num("rows"), cells }),
  );
}

/**
 * The ping form: custom chosen, the host to use (null: keep the old one), whether to show the error and the typed
 * text. A typed preset host picks that preset.
 */
export function readPing(root: HTMLElement) {
  const v = root.querySelector<HTMLSelectElement>("#ping")!.value;
  if (v !== "custom")
    return { custom: false, host: v, error: false, typed: "" };
  const typed =
    root.querySelector<HTMLInputElement>("#ping-custom")?.value.trim() ?? "";
  const host = typed ? cleanHost(typed) : null;
  if (PINGS.some(([h]) => h === host))
    return { custom: false, host, error: false, typed: "" };
  return { custom: true, host, error: !!typed && !host, typed };
}
