import type { Layout } from "./layout";
import { METRICS, type MetricKey } from "./metrics";

/** What aio-server's /v1/metrics returns. */
export type Snapshot = {
  ts: number;
  values: Record<MetricKey, number | null>;
  history: Record<MetricKey, (number | null)[]>;
};

/** One string per column (cells top to bottom, "\n"-joined): the glasses font is proportional, so each column gets its own text container. */
export function textGrid(layout: Layout, snap: Snapshot): string[] {
  return Array.from({ length: layout.cols }, (_, c) =>
    Array.from({ length: layout.rows }, (_, r) => {
      const key = layout.cells[r * layout.cols + c];
      const m = METRICS.find((x) => x.key === key);
      return m ? `${m.label} ${m.fmt(snap.values[m.key])}${m.unit}` : "";
    }).join("\n"),
  );
}
