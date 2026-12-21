import { describe, expect, it } from "vitest";
import { DEFAULT_LAYOUT, cellRect, parseLayout, widgetKeys } from "./layout";
import { METRICS } from "./metrics";

const m = (k: string) => METRICS.find((x) => x.key === k)!;

describe("layout", () => {
  it("widget keys are the first four metrics, skipping empty cells", () => {
    expect(widgetKeys(DEFAULT_LAYOUT)).toEqual([
      "cpu_pct",
      "cpu_temp",
      "cpu_w",
      "ram_pct",
    ]);
    const l = parseLayout(
      '{"cols":2,"rows":2,"cells":[null,"fps",null,"gpu_w"]}',
    );
    expect(widgetKeys(l)).toEqual(["fps", "gpu_w"]);
  });
  it("default is 3x4 in spec order", () => {
    expect(DEFAULT_LAYOUT.cols).toBe(3);
    expect(DEFAULT_LAYOUT.rows).toBe(4);
    expect(DEFAULT_LAYOUT.cells).toEqual(METRICS.map((x) => x.key));
  });
  it("falls back on null / corrupt / out-of-range", () => {
    expect(parseLayout(null)).toEqual(DEFAULT_LAYOUT);
    expect(parseLayout("{bad")).toEqual(DEFAULT_LAYOUT);
    expect(parseLayout("null")).toEqual(DEFAULT_LAYOUT);
    expect(parseLayout('{"cols":5,"rows":2,"cells":[]}')).toEqual(
      DEFAULT_LAYOUT,
    );
  });
  it("nulls duplicates and unknown keys, resizes cells", () => {
    const l = parseLayout(
      JSON.stringify({
        cols: 2,
        rows: 2,
        cells: ["fps", "fps", "bogus", "cpu_pct", "gpu_w", "ram_gb"],
      }),
    );
    expect(l.cells).toEqual(["fps", null, null, "cpu_pct"]);
    const s = parseLayout('{"cols":2,"rows":2,"cells":["fps"]}');
    expect(s.cells).toEqual(["fps", null, null, null]);
  });
  it("cellRect tiles 576x288 with integers", () => {
    const l = { cols: 3, rows: 4, cells: [] } as never;
    expect(cellRect(l, 0)).toEqual({ x: 0, y: 0, w: 192, h: 72 });
    const l2 = { cols: 4, rows: 3, cells: [] } as never;
    expect(cellRect(l2, 3)).toEqual({ x: 432, y: 0, w: 144, h: 96 });
    const l3 = { cols: 1, rows: 1, cells: [] } as never;
    expect(cellRect(l3, 0)).toEqual({ x: 0, y: 0, w: 576, h: 288 });
  });
});

describe("metrics", () => {
  it("has 12 in order", () => {
    expect(METRICS.map((x) => x.key).join()).toBe(
      "cpu_pct,cpu_temp,cpu_w,ram_pct,ram_gb,ping_ms,vram_pct,vram_gb,fps,gpu_pct,gpu_temp,gpu_w",
    );
  });
  it("fmt", () => {
    expect(m("cpu_temp").fmt(46.2)).toBe("46");
    expect(m("ram_gb").fmt(18.44)).toBe("18.4");
    expect(m("cpu_pct").fmt(null)).toBe("--");
  });
  it("hot", () => {
    expect(m("fps").hot(25)).toBe(true);
    expect(m("fps").hot(60)).toBe(false);
    expect(m("fps").hot(null)).toBe(false);
    expect(m("cpu_temp").hot(90)).toBe(true);
    expect(m("gpu_temp").hot(82)).toBe(false);
    expect(m("ping_ms").hot(80)).toBe(true);
    expect(m("ram_pct").hot(95)).toBe(true);
    expect(m("ram_gb").hot(99)).toBe(false);
  });
});
