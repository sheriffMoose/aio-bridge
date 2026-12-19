import { describe, expect, it } from "vitest";
import { BOARD_H, BOARD_W, layout } from "./layout";

describe("layout", () => {
  it("makes gauges bigger when there are fewer of them", () => {
    const sizes = [1, 2, 3, 4].map((n) => layout(n).r);
    expect(sizes[1]).toBeGreaterThan(sizes[2]);
    expect(sizes[2]).toBeGreaterThan(sizes[3]);
    expect(sizes[3]).toBeGreaterThanOrEqual(34); // never smaller than before
  });

  it("keeps every ring, percentage and name on the board", () => {
    for (const n of [1, 2, 3, 4]) {
      const l = layout(n);
      for (const cx of l.cx) {
        expect(cx - l.r - 4).toBeGreaterThanOrEqual(0);
        expect(cx + l.r + 4).toBeLessThanOrEqual(BOARD_W);
      }
      expect(l.cy - l.r - 4).toBeGreaterThanOrEqual(0);
      expect(l.nameY + 10 * l.s).toBeLessThanOrEqual(BOARD_H);
    }
  });
});
