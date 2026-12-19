import { describe, expect, it } from "vitest";
import { act } from "./keymap";

describe("act", () => {
  it("navigation: swipes move, tap is OK, hold goes to the next mode", () => {
    expect([act("up", "vertical", 0), act("down", "vertical", 0)]).toEqual([{ key: "up" }, { key: "down" }]);
    expect([act("up", "horizontal", 0), act("down", "horizontal", 0)]).toEqual([
      { key: "left" },
      { key: "right" },
    ]);
    expect(act("tap", "vertical", 0)).toEqual({ key: "ok" });
    expect(act("tap", "horizontal", 0)).toEqual({ key: "ok" });
    expect(act("long", "horizontal", 0)).toEqual({ mode: "vertical" }); // ↔ comes first
    expect(act("long", "vertical", 0)).toEqual({ mode: "volume" });
  });

  it("volume: swipes change volume, tap is Mute, hold goes to buttons", () => {
    expect([act("up", "volume", 0), act("down", "volume", 0)]).toEqual([
      { key: "volup" },
      { key: "voldown" },
    ]);
    expect(act("tap", "volume", 0)).toEqual({ key: "mute" });
    expect(act("long", "volume", 0)).toEqual({ mode: "buttons" });
  });

  it("buttons: swipes move the selection (wrapping), tap presses it, hold goes back to navigation", () => {
    expect(act("down", "buttons", 0)).toEqual({ select: 1 });
    expect(act("down", "buttons", 5)).toEqual({ select: 0 });
    expect(act("up", "buttons", 0)).toEqual({ select: 5 });
    // top row Power · Connection · Disconnect, then Back · Home · Mute
    expect([0, 1, 2, 3, 4, 5].map((i) => act("tap", "buttons", i))).toEqual([
      { key: "power", mode: "horizontal" },
      { key: "connect", mode: "horizontal" },
      { key: "disconnect", mode: "horizontal" },
      { key: "back" }, // Back and Mute stay: they are often pressed again
      { key: "home", mode: "horizontal" },
      { key: "mute" },
    ]);
    expect(act("long", "buttons", 1)).toEqual({ mode: "horizontal" });
  });

  it.each(["vertical", "horizontal", "volume", "buttons"] as const)("double tap exits in %s", (mode) => {
    expect(act("double", mode, 0)).toEqual({ exit: true });
  });
});
