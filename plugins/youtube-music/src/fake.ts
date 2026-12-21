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
  { title: "ليل المدينة", artist: "فرقة تجريبية", artId: "c", shade: 160 },
];
// Made-up lines (no real song's lyrics); an empty one is an instrumental break.
const LYRICS = [
  "Static on the dashboard, city fading out",
  "Every light a question I can't ask aloud",
  "",
  "Tune me to the frequency you left behind",
  "Midnight signal, play it one more time",
  "Running every red light just to hear you clear",
  "Midnight signal, are you still out there",
  "Hold the note until the morning finds us here",
].map((text, i) => ({ ms: i * 12000, text }));
// Made-up Arabic lines, long enough to wrap onto the picture's second line.
const ARABIC = [
  "أضواء المدينة تنام على كتف الليل الطويل",
  "وأنا أمشي وحدي أعدّ النجوم في السماء",
  "يا ليل خذني إلى حيث يبدأ الصباح",
  "واترك لي أغنية صغيرة في الطريق",
].map((text, i) => ({ ms: i * 12000, text }));
const MAX = 15;

/** Dev only (`?fake`): an in-memory media module, since the simulator has no AIO Bridge. */
export function fakeAio(): Aio {
  // ?track=2 starts on the Arabic track, ?at=9000 at 0:09 (for store screenshots).
  const q = new URLSearchParams(location.search);
  let i = +(q.get("track") ?? 0) % TRACKS.length;
  let playing = true;
  let volume = 8;
  let pos = +(q.get("at") ?? 0);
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
  // A record: grooves around a light label, one shade per track.
  const art = () => {
    const c = document.createElement("canvas");
    c.width = c.height = 100;
    const g = c.getContext("2d")!;
    g.fillStyle = "#000";
    g.fillRect(0, 0, 100, 100);
    const ring = (r: number, v: number) => {
      g.fillStyle = `rgb(${v},${v},${v})`;
      g.beginPath();
      g.arc(50, 50, r, 0, Math.PI * 2);
      g.fill();
    };
    for (let r = 48; r > 18; r -= 3) ring(r, r % 2 ? 70 : 40);
    ring(17, TRACKS[i].shade + 60);
    ring(3, 0);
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
