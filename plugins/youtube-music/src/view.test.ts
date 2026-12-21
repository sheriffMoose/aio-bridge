import { describe, expect, it } from "vitest";
import {
  controlsText,
  type Sel,
  fit,
  fmt,
  lyricAt,
  move,
  positionNow,
  progressText,
  volPct,
  wave,
} from "./view";
import { getTextWidth } from "@evenrealities/pretext";

const A = {
  available: true,
  positionMs: 1000,
  positionAt: 0,
  durationMs: 5000,
};

describe("view", () => {
  it("move wraps", () => {
    expect(move(4, 1)).toBe(0);
    expect(move(0, -1)).toBe(4);
  });
  it("positionNow", () => {
    expect(positionNow({ ...A, playing: false }, 9000)).toBe(1000);
    expect(positionNow({ ...A, playing: true }, 9000)).toBe(5000);
    expect(positionNow({ ...A, playing: true }, -50)).toBe(1000);
    expect(positionNow({ ...A, durationMs: 0, playing: true }, 9000)).toBe(
      10000,
    );
  });
  it("fmt", () => {
    expect(fmt(102_000)).toBe("1:42");
    expect(fmt(61 * 60_000 + 5000)).toBe("61:05");
  });
  it("wave", () => {
    expect(wave(0, 0, 18)).toBe("▁".repeat(18));
    expect(wave(100, 100, 18)).not.toContain("▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁");
    expect(wave(100, 100, 18)).toHaveLength(18);
    expect(wave(50, 100, 18).endsWith("▁".repeat(9))).toBe(true);
  });
  it("progressText", () => {
    expect(progressText(0, 0)).toMatch(/0:00$/);
    expect(progressText(0, 0)).not.toContain("/");
    expect(progressText(102_000, 200_000)).toMatch(/1:42 \/ 3:20$/);
    // every second of a long track fits the box less its margin (the simulator cut "3:20" off at 429 px)
    for (let ms = 0; ms <= 600_000; ms += 1_000)
      expect(getTextWidth(progressText(ms, 600_000))).toBeLessThanOrEqual(420);
  });
  it("pauseIsTwoRectanglesAndPlayKeepsItsWidth", () => {
    expect(controlsText(0, true, 50)).toContain("▌▌");
    const next = (playing: boolean) => {
      const [t] = controlsText(0, playing, 50).split("\n");
      return getTextWidth(t.slice(0, t.lastIndexOf("▶|")));
    };
    expect(Math.abs(next(true) - next(false))).toBeLessThanOrEqual(3);
  });
  it("controlsText: one button line for every selection, the bar under the selected one", () => {
    const [line] = controlsText(1, true, 80).split("\n");
    expect(line).toMatch(/^ *\|◀ +▌▌ +▶\| +▼ +80% +▲ *$/);
    for (const sel of [0, 1, 2, 3, 4] as const) {
      const [l, bar] = controlsText(sel, true, 80).split("\n");
      expect(l).toBe(line);
      expect(bar.trim()).toBe("━");
      expect(getTextWidth(l)).toBeLessThanOrEqual(420);
    }
    // the bar's centre is within a space of the button's centre
    const mid = (s: string, from: number, len: number) =>
      (getTextWidth(s.slice(0, from)) + getTextWidth(s.slice(0, from + len))) /
      2;
    const marks: [string, number][] = [
      ["|◀", 2],
      ["▌▌", 2],
      ["▶|", 2],
      ["▼", 1],
      ["▲", 1],
    ];
    marks.forEach(([m, len], sel) => {
      const [l, bar] = controlsText(sel as Sel, true, 80).split("\n");
      const b = bar.indexOf("━");
      expect(
        Math.abs(mid(bar, b, 1) - mid(l, l.lastIndexOf(m), len)),
      ).toBeLessThanOrEqual(5);
    });
    // the volume figure doesn't move "▼"
    const minus = (v: number) => {
      const [t] = controlsText(1, true, v).split("\n");
      return getTextWidth(t.slice(0, t.indexOf("▼")));
    };
    expect(Math.abs(minus(5) - minus(100))).toBeLessThanOrEqual(3);
  });
  it("volPct", () => {
    expect(volPct({ available: true, volume: 7, maxVolume: 15 })).toBe(47);
    expect(volPct({ available: true, volume: 7, maxVolume: 0 })).toBe(0);
  });
  it("lyricAt", () => {
    const l = [
      { ms: 1000, text: "a" },
      { ms: 2000, text: "b" },
    ];
    expect(lyricAt(l, 1500)).toEqual(["a", "b"]);
    expect(lyricAt(l, 500)).toEqual(["", ""]);
    expect(lyricAt(l, 2500)).toEqual(["b", ""]);
  });
  it("fit", () => {
    expect(fit("x".repeat(200), 300).endsWith("…")).toBe(true);
    expect(getTextWidth(fit("x".repeat(200), 300))).toBeLessThanOrEqual(300);
    expect(fit("hi", 300)).toBe("hi");
  });
  it("no forbidden glyphs", () => {
    for (const s of [wave(5, 10, 18), controlsText(0, true, 50)])
      // ▶ ◀ are Extended_Pictographic but allowed (G2 font): strip them first.
      expect(s.replace(/[▶◀]/g, "")).not.toMatch(
        /[⏮⏭⏯░]|\p{Extended_Pictographic}/u,
      );
  });
});
