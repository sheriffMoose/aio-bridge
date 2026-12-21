import {
  ACTIONS,
  controlsText,
  fit,
  lyricAt,
  move,
  positionNow,
  progressText,
  volPct,
  type Line,
  type Sel,
  type State,
} from "./view";

export type Action = (typeof ACTIONS)[number];
export type Lyrics = { source: "ytmusic" | "lrclib" | null; lines: Line[] };
export type Boxes = {
  meta: string;
  progress: string;
  controls: string;
  lyric1: string;
  lyric2: string;
  error: string;
  message: string;
};

const META_W = 428;
const LYRIC_W = 544;
const FAILED_MS = 3000;
const WHAT: Record<Action, string> = {
  prev: "prev",
  toggle: "play/pause",
  next: "next",
  volDown: "volume",
  volUp: "volume",
};

/** What the page shows, with no SDK or network: main.ts feeds it states and draws `render`. */
export class Player {
  state: State = { available: false };
  sel: Sel = 1; // toggle
  lines: Line[] | null = null; // null until this track's lyrics arrive
  error = "";
  accessOff = false;
  note = ""; // connection or pairing text from main.ts; shown instead of everything
  private errorUntil = 0;

  apply(s: State) {
    if (s.artId !== this.state.artId) this.lines = null;
    this.state = s;
    this.accessOff = false;
  }

  /** A media.* error: code 1 is notification access off, anything else nothing playing. */
  failed(code: number) {
    this.apply({ available: false });
    this.accessOff = code === 1;
  }

  /** The action a tap runs, or null when only a message shows. */
  press(): Action | null {
    return this.message() ? null : ACTIONS[this.sel];
  }

  swipe(dir: 1 | -1) {
    if (!this.message()) this.sel = move(this.sel, dir);
  }

  controlFailed(a: Action, now: number) {
    this.error = `failed: ${WHAT[a]}`;
    this.errorUntil = now + FAILED_MS;
  }

  /** Lyrics fetched for `artId`; dropped when the track changed meanwhile. */
  lyricsFor(artId: string | undefined, r: Lyrics) {
    if (artId === this.state.artId) this.lines = r.source ? r.lines : [];
  }

  private message(): string {
    if (this.note) return this.note;
    if (this.accessOff) return "Allow notification access in AIO Bridge";
    return this.state.available ? "" : "Nothing playing on your phone";
  }

  render(now: number): Boxes {
    const message = this.message();
    if (message)
      return {
        meta: "",
        progress: "",
        controls: "",
        lyric1: "",
        lyric2: "",
        error: "",
        message,
      };
    const s = this.state;
    const pos = positionNow(s, now);
    const [l1, l2] =
      this.lines === null
        ? ["", ""]
        : this.lines.length
          ? lyricAt(this.lines, pos)
          : ["No lyrics", ""];
    return {
      meta: `${fit(s.title ?? "", META_W)}\n${fit(s.artist ?? "", META_W)}`,
      progress: progressText(pos, s.durationMs ?? 0),
      controls: controlsText(this.sel, !!s.playing, volPct(s)),
      lyric1: fit(l1, LYRIC_W),
      lyric2: fit(l2, LYRIC_W),
      error: now < this.errorUntil ? this.error : "",
      message: "",
    };
  }
}
