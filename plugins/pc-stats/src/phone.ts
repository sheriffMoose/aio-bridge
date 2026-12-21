import { parseLayout, type Layout } from "./layout";
import { METRICS } from "./metrics";

const esc = (t: string) =>
  t.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

const dims = (id: string, label: string, n: number) =>
  `<label>${label} <select id="${id}">${[1, 2, 3, 4]
    .map((v) => `<option${v === n ? " selected" : ""}>${v}</option>`)
    .join("")}</select></label>`;

/** The Even app's phone page: what the glasses show, then the layout editor. */
export function phoneHtml(layout: Layout, status: string): string {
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
