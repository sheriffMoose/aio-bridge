import { describe, expect, it } from "vitest";
import { act } from "./keymap";

describe("act", () => {
  it("navigation: swipes move, tap is OK, hold flips the axis, 2×tap+hold goes to volume", () => {
    expect([act("up", "vertical", 0), act("down", "vertical", 0)]).toEqual([{ key: "up" }, { key: "down" }]);
    expect([act("up", "horizontal", 0), act("down", "horizontal", 0)]).toEqual([
      { key: "left" },
      { key: "right" },
    ]);
    expect(act("tap", "vertical", 0)).toEqual({ key: "ok" });
    expect(act("tap", "horizontal", 0)).toEqual({ key: "ok" });
    expect(act("long", "vertical", 0)).toEqual({ mode: "horizontal" });
    expect(act("long", "horizontal", 0)).toEqual({ mode: "vertical" });
    expect(act("doublehold", "vertical", 0)).toEqual({ mode: "volume" });
    expect(act("doublehold", "horizontal", 0)).toEqual({ mode: "volume" });
  });

  it("volume: swipes change volume, tap is OK, hold goes to buttons, 2×tap+hold back to navigation", () => {
    expect([act("up", "volume", 0), act("down", "volume", 0)]).toEqual([
      { key: "volup" },
      { key: "voldown" },
    ]);
    expect(act("tap", "volume", 0)).toEqual({ key: "ok" });
    expect(act("long", "volume", 0)).toEqual({ mode: "buttons" });
    expect(act("doublehold", "volume", 0)).toEqual({ mode: "vertical" });
  });

  it("buttons: swipes move the selection (wrapping), tap presses it, hold goes to volume, 2×tap+hold back to navigation", () => {
    expect(act("down", "buttons", 0)).toEqual({ select: 1 });
    expect(act("down", "buttons", 2)).toEqual({ select: 0 });
    expect(act("up", "buttons", 0)).toEqual({ select: 2 });
    expect([0, 1, 2].map((i) => act("tap", "buttons", i))).toEqual([
      { key: "power" },
      { key: "home" },
      { key: "mute" },
    ]);
    expect(act("long", "buttons", 1)).toEqual({ mode: "volume" });
    expect(act("doublehold", "buttons", 1)).toEqual({ mode: "vertical" });
  });

  it.each(["vertical", "horizontal", "volume", "buttons"] as const)("double tap is Back in %s", (mode) => {
    expect(act("double", mode, 0)).toEqual({ key: "back" });
  });
});
