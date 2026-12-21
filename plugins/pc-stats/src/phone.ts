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
export const WIDGET_REFRESHES: [number, string][] = [
  [15, "15 s"],
  [30, "30 s"],
  [60, "1 min"],
  [300, "5 min"],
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

const refreshCard = (refresh: number, widget: number) =>
  `<section class="card"><h2>Glasses refresh</h2>${choice("refresh", REFRESHES, refresh)}</section>
<section class="card"><h2>Widget refresh</h2>${choice("widget-refresh", WIDGET_REFRESHES, widget)}
<p class="note">The Even app shows the widget's newest copy about once a minute.</p></section>`;

/** The refresh selects: glasses poll and widget push intervals, in seconds. */
export function readRefresh(root: HTMLElement) {
  const v = (id: string) =>
    root.querySelector<HTMLSelectElement>(`#${id}`)!.value;
  return {
    refresh: seconds(v("refresh"), REFRESHES, 1),
    widgetRefresh: seconds(v("widget-refresh"), WIDGET_REFRESHES, 60),
  };
}

/** The Even app's phone page: what the glasses show, the layout editor, the ping server, then the refresh rates. */
export function phoneHtml(
  layout: Layout,
  status: string,
  ping = DEFAULT_PING,
  custom = false,
  error = false,
  typed = "",
  refresh = 1,
  widgetRefresh = 60,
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
${refreshCard(refresh, widgetRefresh)}
<section class="help"><h2>How to use</h2><ul>
<li>Tap the temple or the ring to switch between tiles and plain text.</li>
<li>Double tap to exit.</li>
<li>Needs AIO Bridge on this phone and aio-server on the PC.</li>
</ul></section>`;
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
