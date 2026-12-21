import { describe, expect, it } from "vitest";
import { phoneHtml, type Phone } from "./phone";

const base: Phone = {
  status: "Connected to AIO Bridge",
  problem: false,
  state: {
    available: true,
    title: "Song <A>",
    artist: "حسين الجسمي",
    app: "YouTube Music",
    durationMs: 200_000,
    positionMs: 42_000,
    positionAt: 0,
    playing: false,
    volume: 8,
    maxVolume: 15,
    artId: "a",
  },
  lines: [
    { ms: 0, text: "one" },
    { ms: 40_000, text: "two" },
    { ms: 50_000, text: "three" },
  ],
  source: "ytmusic",
  cover: "data:image/png;base64,AAAA",
  now: 0,
};

describe("phoneHtml", () => {
  it("nowPlaying", () => {
    const h = phoneHtml(base);
    expect(h).toContain("Song &lt;A&gt;"); // escaped
    expect(h).toContain("حسين الجسمي");
    expect(h).toContain("YouTube Music");
    expect(h).toContain("0:42 / 3:20");
    expect(h).toContain("53%");
    expect(h).toContain('aria-label="Play"'); // paused: the button plays
    expect(h).toContain('src="data:image/png;base64,AAAA"');
    expect(h).toMatch(/type="range"[^>]*max="200000"[^>]*value="42000"/); // drag to seek
  });
  it("currentLyricMarked", () => {
    const h = phoneHtml(base);
    expect(h).toMatch(/<li aria-current="true"[^>]*>two<\/li>/);
    expect(h).toContain("from YouTube Music");
    expect(h.match(/aria-current/g)).toHaveLength(1);
  });
  it("lyricsPendingAndNone", () => {
    expect(phoneHtml({ ...base, lines: null })).toContain("Looking for lyrics");
    expect(phoneHtml({ ...base, lines: [], source: null })).toContain(
      "No lyrics for this song",
    );
  });
  it("problemHidesCards", () => {
    const h = phoneHtml({
      ...base,
      status: "Open AIO Bridge on your phone",
      problem: true,
      state: { available: false },
    });
    expect(h).toContain('class="status off"');
    expect(h).not.toContain("Lyrics");
    expect(h).not.toContain("data-action");
  });
});
