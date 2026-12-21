import { getTextWidth, pxTruncate } from "@evenrealities/pretext";

export type Sel = 0 | 1 | 2 | 3 | 4; // prev, toggle, next, volDown, volUp
export type State = {
  available: boolean;
  title?: string;
  artist?: string;
  album?: string;
  durationMs?: number;
  positionMs?: number;
  positionAt?: number;
  playing?: boolean;
  volume?: number;
  maxVolume?: number;
  artId?: string;
};
export type Line = { ms: number; text: string };
export const ACTIONS = ["prev", "toggle", "next", "volDown", "volUp"] as const;

const WIDTH = 428 - 8; // the progress and controls boxes (x 132 → 560), less a margin for firmware rounding
const PATTERN = "▃▅▇▅▄▆▂▅▇▄";

export const move = (sel: Sel, dir: 1 | -1): Sel =>
  ((sel + dir + 5) % 5) as Sel;

export function positionNow(s: State, now: number): number {
  const pos = s.positionMs ?? 0;
  const dur = s.durationMs ?? 0;
  const p = s.playing ? pos + Math.max(0, now - (s.positionAt ?? now)) : pos;
  return Math.max(0, dur > 0 ? Math.min(p, dur) : p);
}

export function fmt(ms: number): string {
  const s = Math.floor(Math.max(0, ms) / 1000);
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

export function wave(pos: number, dur: number, cols: number): string {
  const n = dur > 0 ? Math.min(cols, Math.round((cols * pos) / dur)) : 0;
  let played = "";
  for (let i = 0; i < n; i++) played += PATTERN[i % PATTERN.length];
  return played + "▁".repeat(cols - n);
}

/** `left`, then spaces, then `right` ending at ≤ width px. */
function rightAlign(left: string, right: string, width: number): string {
  // Whole-line measure: kerning makes the parts' sum differ from the line (the simulator cut "3:20" off).
  let gap = 1;
  while (getTextWidth(left + " ".repeat(gap + 1) + right) <= width) gap++;
  return left + " ".repeat(gap) + right;
}

export function progressText(pos: number, dur: number): string {
  const right = dur > 0 ? `${fmt(pos)} / ${fmt(dur)}` : fmt(pos);
  let cols = 30;
  while (cols > 1 && getTextWidth("▇".repeat(cols) + "  " + right) > WIDTH)
    cols--;
  return rightAlign(wave(pos, dur, cols), right, WIDTH);
}

export function controlsText(
  sel: Sel,
  playing: boolean,
  volPct: number,
): string {
  const w = (i: Sel, t: string) => (sel === i ? `【${t}】` : t);
  const left = `|${w(0, "◀")} ${w(1, playing ? "‖" : "▶")} ${w(2, "▶")}|`;
  return rightAlign(left, `${w(3, "−")} ${volPct}% ${w(4, "+")}`, WIDTH);
}

export const volPct = (s: State): number =>
  s.maxVolume ? Math.round(((s.volume ?? 0) / s.maxVolume) * 100) : 0;

export function lyricAt(lines: Line[], ms: number): [string, string] {
  let i = -1;
  while (i + 1 < lines.length && lines[i + 1].ms <= ms) i++;
  return i < 0 ? ["", ""] : [lines[i].text, lines[i + 1]?.text ?? ""];
}

export function fit(text: string, width: number): string {
  if (getTextWidth(text) <= width) return text;
  let s = text;
  while (s && getTextWidth(s + "…") > width) s = s.slice(0, -1);
  return s + "…";
}
