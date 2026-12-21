import type { Aio } from "./main";

type Track = { title: string; artist: string; artId: string; shade: number };
const TRACKS: Track[] = [
  {
    title: "Midnight Signal",
    artist: "The Night Radio",
    artId: "a",
    shade: 200,
  },
  { title: "Paper Lanterns", artist: "Test Artist", artId: "b", shade: 120 },
  { title: "أغنية تجريبية", artist: "فنان تجريبي", artId: "c", shade: 60 },
];
const LYRICS = [
  "one",
  "two",
  "three",
  "four",
  "five",
  "six",
  "seven",
  "eight",
].map((n, i) => ({
  ms: i * 4000,
  text: n === "three" ? "" : `Test lyric line ${n}`, // an instrumental break
}));
// Placeholder Arabic ("test line one" …), long enough to wrap onto the picture's second line.
const ARABIC = ["الأول", "الثاني", "الثالث", "الرابع"].map((n, i) => ({
  ms: i * 4000,
  text: `هذا هو السطر التجريبي ${n} في هذه الأغنية الطويلة`,
}));
const MAX = 15;

/** Dev only (`?fake`): an in-memory media module, since the simulator has no AIO Bridge. */
export function fakeAio(): Aio {
  let i = 0;
  let playing = true;
  let volume = 8;
  let pos = 0;
  let at = Date.now();
  let seq = 0;
  let wake: (() => void) | null = null;

  const here = () => (playing ? pos + Date.now() - at : pos);
  const state = () => ({
    available: true,
    title: TRACKS[i].title,
    artist: TRACKS[i].artist,
    album: "Test Album",
    durationMs: 200000,
    positionMs: here(),
    positionAt: Date.now(),
    playing,
    volume,
    maxVolume: MAX,
    artId: TRACKS[i].artId,
    app: "YouTube Music",
  });
  const art = () => {
    const c = document.createElement("canvas");
    c.width = c.height = 100;
    const g = c.getContext("2d")!;
    g.fillStyle = "#000";
    g.fillRect(0, 0, 100, 100);
    const v = TRACKS[i].shade;
    g.fillStyle = `rgb(${v},${v},${v})`;
    g.beginPath();
    g.arc(50, 50, 40, 0, Math.PI * 2);
    g.fill();
    return c.toDataURL("image/png").split(",")[1];
  };
  const control = (a: string) => {
    pos = here();
    at = Date.now();
    if (a === "toggle") playing = !playing;
    else if (a === "prev" || a === "next") {
      i = (i + (a === "next" ? 1 : TRACKS.length - 1)) % TRACKS.length;
      pos = 0;
    } else if (a === "volDown") volume = Math.max(0, volume - 1);
    else if (a === "volUp") volume = Math.min(MAX, volume + 1);
    seq++;
    wake?.();
    return state();
  };

  return {
    paired: async () => true,
    pair: async () => {},
    call: async (method: string, params: object = {}) => {
      if (method === "media.state") return state();
      if (method === "media.control")
        return control((params as { action: string }).action);
      if (method === "media.art") return { artId: TRACKS[i].artId, png: art() };
      if (method === "media.lyrics")
        return { source: "lrclib", lines: i === 2 ? ARABIC : LYRICS };
      throw new Error(`fake: ${method}`);
    },
    events: async (_topics, onEvent, signal) => {
      let seen = seq;
      while (!signal.aborted) {
        await new Promise<void>((r) => {
          wake = r;
          signal.addEventListener("abort", () => r(), { once: true });
        });
        if (seq !== seen) {
          seen = seq;
          onEvent("media.state", state());
        }
      }
    },
  } as Aio;
}
