import { describe, expect, it } from "vitest";
import {
  controlsText,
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
    expect(getTextWidth(progressText(102_000, 200_000))).toBeLessThanOrEqual(
      528,
    );
  });
  it("controlsText", () => {
    expect(controlsText(1, true, 80)).toMatch(/^\|◀ +【‖】 +▶\| +− 80% \+$/);
    expect(controlsText(4, false, 0)).toMatch(/▶ .*【\+】$/);
    expect(controlsText(3, false, 5)).toContain("【−】");
    expect(getTextWidth(controlsText(1, true, 80))).toBeLessThanOrEqual(528);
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
