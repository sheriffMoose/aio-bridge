import { METRICS, type MetricKey } from "./metrics";

export type Layout = {
  cols: 1 | 2 | 3 | 4;
  rows: 1 | 2 | 3 | 4;
  cells: (MetricKey | null)[];
};

export const DEFAULT_LAYOUT: Layout = {
  cols: 3,
  rows: 4,
  cells: METRICS.map((m) => m.key),
};

const KEYS = new Set<string>(METRICS.map((m) => m.key));
const dim = (n: unknown): n is 1 | 2 | 3 | 4 =>
  n === 1 || n === 2 || n === 3 || n === 4;

/** Never throws: anything unusable yields the default layout. */
export function parseLayout(json: string | null): Layout {
  try {
    const o = JSON.parse(json ?? "");
    if (!o || !dim(o.cols) || !dim(o.rows) || !Array.isArray(o.cells))
      return DEFAULT_LAYOUT;
    const seen = new Set<string>();
    const cells = Array.from(
      { length: o.cols * o.rows },
      (_, i): MetricKey | null => {
        const k = o.cells[i];
        if (typeof k !== "string" || !KEYS.has(k) || seen.has(k)) return null;
        seen.add(k);
        return k as MetricKey;
      },
    );
    return { cols: o.cols, rows: o.rows, cells };
  } catch {
    return DEFAULT_LAYOUT;
  }
}

/** The dashboard widget's tiles: the first four metrics on the grid (AIO Bridge fills up the rest). */
export const widgetKeys = (l: Layout) =>
  l.cells.filter((k): k is MetricKey => k !== null).slice(0, 4);

/** Cell i on the 576x288 screen; floor sizes, last col/row absorbs the remainder. */
export function cellRect(l: Layout, i: number) {
  const c = i % l.cols;
  const r = Math.floor(i / l.cols);
  const w = Math.floor(576 / l.cols);
  const h = Math.floor(288 / l.rows);
  return {
    x: c * w,
    y: r * h,
    w: c === l.cols - 1 ? 576 - c * w : w,
    h: r === l.rows - 1 ? 288 - r * h : h,
  };
}
