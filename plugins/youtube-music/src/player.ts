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
export type Lyrics = {
  artId?: string; // the track the phone looked up
  source: "ytmusic" | "lrclib" | null;
  lines: Line[];
};
export type Boxes = {
  meta: string;
  progress: string;
  controls: string;
  lyric1: string;
  lyric2: string;
  error: string;
  message: string;
};

/** The glasses font draws no Arabic or Hebrew; such text goes out as a picture (main.ts draws it). */
const rtl = (t: string) => /[\p{Script=Arabic}\p{Script=Hebrew}]/u.test(t);

const META_W = 428;
const LYRIC_W = 544;
const FAILED_MS = 3000;
const WHAT: Record<Action | "seek", string> = {
  seek: "seek",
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
  source: Lyrics["source"] = null;
  error = "";
  off = ""; // the message for a media.* error, until the next state
  note = ""; // connection or pairing text from main.ts; shown instead of everything
  private errorUntil = 0;

  apply(s: State) {
    if (s.artId !== this.state.artId) {
      this.lines = null;
      this.source = null;
    }
    this.state = s;
    this.off = "";
  }

  /** A media.* error: 1 is notification access off, -32601/-32001 the module switched off or gone (hub codes), else nothing playing. */
  failed(code: number) {
    this.apply({ available: false });
    if (code === 1) this.off = "Allow notification access in AIO Bridge";
    else if (code === -32601 || code === -32001)
      this.off = "Media is off in AIO Bridge";
  }

  /** The action a tap runs, or null when only a message shows. */
  press(): Action | null {
    return this.message() ? null : ACTIONS[this.sel];
  }

  swipe(dir: 1 | -1) {
    if (!this.message()) this.sel = move(this.sel, dir);
  }

  controlFailed(a: Action | "seek", now: number) {
    this.error = `failed: ${WHAT[a]}`;
    this.errorUntil = now + FAILED_MS;
  }

  /** Lyrics asked for `artId` (the reply says which track the phone looked up); dropped when the track changed meanwhile. */
  lyricsFor(artId: string | undefined, r: Lyrics) {
    if ((r.artId ?? artId) === this.state.artId) {
      // An empty line is an instrumental break: a note, so it shows (and highlights) rather than a blank.
      this.lines = r.source
        ? r.lines.map((l) => (l.text.trim() ? l : { ...l, text: "♪" }))
        : [];
      this.source = r.source;
    }
  }

  message(): string {
    if (this.note) return this.note;
    if (this.off) return this.off;
    return this.state.available ? "" : "Nothing playing on your phone";
  }

  private titlePic = () =>
    rtl(this.state.title ?? "") || rtl(this.state.artist ?? "");
  /** Any RTL line puts the whole song in picture mode, so the lyric doesn't flip between picture and text. */
  private lyricPic = () => !!this.lines?.some((l) => rtl(l.text));

  /** Text for the title and lyric pictures; "" = black (the text box shows instead). */
  pictures(now: number): { title: string; lyric: string } {
    if (this.message()) return { title: "", lyric: "" };
    const s = this.state;
    return {
      title: this.titlePic() ? `${s.title ?? ""}\n${s.artist ?? ""}` : "",
      lyric: this.lyricPic()
        ? lyricAt(this.lines!, positionNow(s, now))[0]
        : "",
    };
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
    const lyricPic = this.lyricPic();
    return {
      meta: this.titlePic()
        ? ""
        : `${fit(s.title ?? "", META_W)}\n${fit(s.artist ?? "", META_W)}`,
      progress: progressText(pos, s.durationMs ?? 0),
      controls: controlsText(this.sel, !!s.playing, volPct(s)),
      lyric1: lyricPic ? "" : fit(l1, LYRIC_W),
      lyric2: lyricPic ? "" : fit(l2, LYRIC_W),
      error: now < this.errorUntil ? this.error : "",
      message: "",
    };
  }
}
