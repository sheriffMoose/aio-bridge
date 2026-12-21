import { describe, expect, it } from "vitest";
import { DEFAULT_LAYOUT } from "./layout";
import { METRICS, type MetricKey } from "./metrics";
import { textGrid, type Snapshot } from "./text";

const values = Object.fromEntries(
  METRICS.map((m) => [m.key, null]),
) as Snapshot["values"];
const snap = (v: Partial<Snapshot["values"]>): Snapshot => ({
  ts: 0,
  values: { ...values, ...v },
  history: {} as Snapshot["history"],
});

describe("textGrid", () => {
  it("one string per column, cells top to bottom", () => {
    const s = snap({ cpu_pct: 19, ram_pct: 18, vram_pct: 40, gpu_pct: 5 });
    const cols = textGrid(DEFAULT_LAYOUT, s);
    expect(cols).toHaveLength(3);
    expect(cols[0].split("\n")).toEqual([
      "CPU 19%",
      "RAM 18%",
      "VRAM 40%",
      "GPU 5%",
    ]);
  });

  it("formats units, empty cell and null", () => {
    const l = {
      cols: 2 as const,
      rows: 2 as const,
      cells: ["ram_gb", null, "cpu_temp", "fps"] as (MetricKey | null)[],
    };
    const cols = textGrid(l, snap({ ram_gb: 18.4, fps: 60 }));
    expect(cols[0]).toBe("RAM 18.4GB\nCPU --°C");
    expect(cols[1]).toBe("\nFPS 60");
  });
});
