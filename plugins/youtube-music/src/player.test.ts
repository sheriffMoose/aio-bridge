import { describe, expect, it } from "vitest";
import { Player } from "./player";

const track = (artId: string, title: string) => ({
  available: true,
  title,
  artist: "Artist",
  durationMs: 200_000,
  positionMs: 10_000,
  positionAt: 0,
  playing: false,
  volume: 8,
  maxVolume: 10,
  artId,
});
const A = track("a", "Song A");
const B = track("b", "Song B");

describe("Player", () => {
  it("startsOnToggle", () => {
    const p = new Player();
    p.apply(A);
    expect(p.sel).toBe(1);
    expect(p.render(0).controls).toMatch(/\|◀ +▶ +▶\|/);
  });
  it("swipeWraps", () => {
    const p = new Player();
    p.apply(A);
    p.swipe(-1);
    p.swipe(-1);
    expect(p.sel).toBe(4);
    p.swipe(1);
    expect(p.sel).toBe(0);
  });
  it("pressMapsAction", () => {
    const p = new Player();
    expect(p.press()).toBeNull(); // nothing playing
    p.apply(A);
    expect(p.press()).toBe("toggle");
    p.swipe(1);
    expect(p.press()).toBe("next");
    p.swipe(1);
    expect(p.press()).toBe("volDown");
    p.swipe(1);
    expect(p.press()).toBe("volUp");
    p.swipe(1);
    expect(p.press()).toBe("prev");
  });
  it("staleLyricsIgnored", () => {
    const p = new Player();
    p.apply(A);
    p.apply(B);
    p.lyricsFor("a", { source: "lrclib", lines: [{ ms: 0, text: "old" }] });
    const r = p.render(0);
    expect([r.lyric1, r.lyric2]).toEqual(["", ""]);
    expect(r.meta).toContain("Song B");
    p.lyricsFor("b", { source: "ytmusic", lines: [{ ms: 0, text: "new" }] });
    expect(p.render(0).lyric1).toBe("new");
  });
  it("lyricsReplyForAnotherTrackDropped", () => {
    const p = new Player();
    p.apply(B);
    // asked while B showed, but the phone answered for A (the track moved during the lookup)
    p.lyricsFor("b", {
      artId: "a",
      source: "lrclib",
      lines: [{ ms: 0, text: "old" }],
    });
    expect(p.render(0).lyric1).toBe("");
    p.lyricsFor("b", {
      artId: "b",
      source: "lrclib",
      lines: [{ ms: 0, text: "new" }],
    });
    expect(p.render(0).lyric1).toBe("new");
  });
  it("mediaOffMessage", () => {
    const p = new Player();
    p.apply(A);
    p.failed(-32601); // switched off: the hub no longer lists media
    expect(p.render(0).message).toBe("Media is off in AIO Bridge");
    p.failed(-32001);
    expect(p.render(0).message).toBe("Media is off in AIO Bridge");
    p.failed(2);
    expect(p.render(0).message).toBe("Nothing playing on your phone");
    p.failed(-32601);
    p.apply(A);
    expect(p.render(0).message).toBe("");
  });
  it("noLyricsText", () => {
    const p = new Player();
    p.apply(A);
    p.lyricsFor("a", { source: null, lines: [] });
    expect(p.render(0).lyric1).toBe("No lyrics");
  });
  it("notAvailableMessage", () => {
    const p = new Player();
    p.apply({ available: false });
    const r = p.render(0);
    expect(r.message).toBe("Nothing playing on your phone");
    expect([
      r.meta,
      r.progress,
      r.controls,
      r.lyric1,
      r.lyric2,
      r.error,
    ]).toEqual(["", "", "", "", "", ""]);
  });
  it("accessOffMessage", () => {
    const p = new Player();
    p.apply(A);
    p.failed(1);
    const r = p.render(0);
    expect(r.message).toBe("Allow notification access in AIO Bridge");
    expect(r.meta).toBe("");
    p.apply(A);
    expect(p.render(0).message).toBe("");
  });
  it("errorClearsAfter3s", () => {
    const p = new Player();
    p.apply(A);
    p.controlFailed("toggle", 1000);
    expect(p.render(3999).error).toBe("failed: play/pause");
    expect(p.render(4000).error).toBe("");
    p.controlFailed("volUp", 0);
    expect(p.render(0).error).toBe("failed: volume");
  });
  it("arabicTitleGoesToPicture", () => {
    const p = new Player();
    p.apply({ ...A, title: "بلبطة", artist: "حسين الجسمي" });
    expect(p.render(0).meta).toBe("");
    expect(p.pictures(0).title).toBe("بلبطة\nحسين الجسمي");
    p.apply(A);
    expect(p.render(0).meta).toContain("Song A");
    expect(p.pictures(0).title).toBe("");
  });
  it("arabicLyricsGoToPicture", () => {
    const p = new Player();
    p.apply({ ...A, playing: true, positionMs: 0, positionAt: 0 });
    p.lyricsFor("a", {
      source: "ytmusic",
      lines: [
        { ms: 0, text: "سطر أول" },
        { ms: 5000, text: "English line" },
      ],
    });
    // any Arabic line puts the whole song in picture mode, English lines included
    expect(p.render(0).lyric1).toBe("");
    expect(p.render(0).lyric2).toBe("");
    expect(p.pictures(1000).lyric).toBe("سطر أول");
    expect(p.pictures(9000).lyric).toBe("English line");
  });
  it("latinLyricsStayText", () => {
    const p = new Player();
    p.apply(A);
    p.lyricsFor("a", { source: "lrclib", lines: [{ ms: 0, text: "Hello" }] });
    expect(p.render(1000).lyric1).toBe("Hello");
    expect(p.pictures(1000).lyric).toBe("");
  });
  it("messageBlanksPictures", () => {
    const p = new Player();
    p.apply({ ...A, title: "بلبطة" });
    p.note = "Connecting…";
    expect(p.pictures(0)).toEqual({ title: "", lyric: "" });
  });
  it("emptyLyricLineIsANote", () => {
    const p = new Player();
    p.apply(A);
    p.lyricsFor("a", {
      source: "lrclib",
      lines: [
        { ms: 0, text: "hello" },
        { ms: 5000, text: "  " },
      ],
    });
    expect(p.lines![1].text).toBe("♪"); // an instrumental break, not a blank
  });
});
