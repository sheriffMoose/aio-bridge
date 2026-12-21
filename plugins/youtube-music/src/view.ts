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
  app?: string; // the player app's name (AIO Bridge 1.0.8+)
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

const BL = getTextWidth("【");
const BR = getTextWidth("】");

/** Pause as two rectangles (left half blocks); play padded to its width, so toggling moves nothing. */
const PAUSE = "  ▌▌"; // ▌ fills the left half of its cell: two spaces in front balance the empty half after the second bar
const PLAY = (() => {
  const half = " ".repeat(
    Math.round(
      (getTextWidth(PAUSE) - getTextWidth("▶")) / 2 / getTextWidth(" "),
    ),
  );
  return `${half}▶${half}`;
})();

/** Spaces filling about `px` (the font has no thinner space). */
const pad = (px: number) =>
  " ".repeat(Math.max(0, Math.round(px / getTextWidth(" "))));

/** `left`, then spaces, then `right` ending at ≤ width px. */
function rightAlign(left: string, right: string, width: number): string {
  return left + " ".repeat(gapFor(left, right, width)) + right;
}

/** Spaces between `left` and `right` so the line ends at ≤ width px. */
function gapFor(left: string, right: string, width: number): number {
  // Whole-line measure: kerning makes the parts' sum differ from the line (the simulator cut "3:20" off).
  let gap = 1;
  while (getTextWidth(left + " ".repeat(gap + 1) + right) <= width) gap++;
  return gap;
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
  // An unselected button sits in spaces as wide as 【 】, so moving the selection moves nothing else.
  const w = (on: Sel | -1, i: Sel, t: string) =>
    on === i ? `【${t}】` : `${pad(BL)}${t}${pad(BR)}`;
  const left = (on: Sel | -1) =>
    `${w(on, 0, "|◀")} ${w(on, 1, playing ? PAUSE : PLAY)} ${w(on, 2, "▶|")}`;
  const right = (on: Sel | -1, vol: string) =>
    `${w(on, 3, "−")} ${vol} ${w(on, 4, "+")}`;
  // "−" sits where it would with nothing selected at 100%, so neither the selection nor the volume moves it
  // (kerning would shift the right group a space); then "+" is pushed right, as far as the box allows.
  const head =
    left(sel) +
    " ".repeat(gapFor(left(-1), right(-1, "100%"), WIDTH)) +
    w(sel, 3, "−");
  return rightAlign(head + ` ${volPct}%`, w(sel, 4, "+"), WIDTH);
}

export const volPct = (s: State): number =>
  s.maxVolume ? Math.round(((s.volume ?? 0) / s.maxVolume) * 100) : 0;

/** The line playing at `ms` (the last one started), or -1 before the first. */
export function currentIndex(lines: Line[], ms: number): number {
  let i = -1;
  while (i + 1 < lines.length && lines[i + 1].ms <= ms) i++;
  return i;
}

export function lyricAt(lines: Line[], ms: number): [string, string] {
  const i = currentIndex(lines, ms);
  return i < 0 ? ["", ""] : [lines[i].text, lines[i + 1]?.text ?? ""];
}

export function fit(text: string, width: number): string {
  if (getTextWidth(text) <= width) return text;
  let s = text;
  while (s && getTextWidth(s + "…") > width) s = s.slice(0, -1);
  return s + "…";
}
