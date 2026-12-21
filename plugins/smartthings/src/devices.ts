import { getTextWidth, pxTruncate } from "@evenrealities/pretext";

/** A switchable SmartThings device, as AIO Bridge's `smartthings.devices` returns it. */
export type Device = {
  id: string;
  label: string;
  room: string;
  on: boolean | null;
  online: boolean;
};

/** A toggle in flight, or one that just failed. */
export type Pending = "busy" | "failed";

/** Columns and rows of tiles on the glasses. */
export type Layout = { cols: number; rows: number };

export const MAX_FAVORITES = 20;
/** 3 x 2: a page allows 8 text boxes; 6 tiles + the hidden gesture box + the error bar. Symmetric, as he wants. */
export const GRID: Layout = { cols: 3, rows: 2 };
const W = 576;
const GAP = 2;
/** Tiles live above the error bar's spot (y 245, as in the agent plugin), so the bar never covers them. */
export const AREA_H = 243;
/** Border + padding on each side; the selected tile trades padding for a thicker border so text doesn't move. */
export const INSET = 11;
const LINE = 27; // the firmware's fixed line height
/** Name, a blank line, the state: the box is exactly that tall, so the text sits centred vertically. */
export const TILE_H = 3 * LINE + 2 * INSET;
const SPACE = getTextWidth(" ");

/** The saved picks: a JSON array of device ids; anything else means none. */
export function parseFavorites(raw: string | null): string[] {
  try {
    const v: unknown = JSON.parse(raw ?? "[]");
    if (!Array.isArray(v) || !v.every((x) => typeof x === "string")) return [];
    return [...new Set(v as string[])].slice(0, MAX_FAVORITES);
  } catch {
    return [];
  }
}

/** The picked devices in picked order; ids SmartThings no longer has are dropped. */
export function favorites(all: Device[], ids: string[]): Device[] {
  const byId = new Map(all.map((d) => [d.id, d]));
  return ids.flatMap((id) => byId.get(id) ?? []);
}

/** One line centred in `width` px with leading spaces (text boxes can't align). */
export const centre = (line: string, width: number) =>
  " ".repeat(
    Math.max(0, Math.round((width - getTextWidth(line)) / 2 / SPACE)),
  ) + line;

/** What one tile says, each line centred in `width` (the box's inner width): the name, a blank line, the state. */
export function tileText(
  d: Device,
  pending: Pending | undefined,
  width: number,
): string {
  const name = pxTruncate(d.label, width);
  const state =
    pending === "busy"
      ? "…"
      : pending === "failed"
        ? "failed"
        : !d.online
          ? "offline"
          : d.on === null
            ? "?"
            : d.on
              ? "● On"
              : "○ Off";
  return `${centre(name, width)}\n\n${centre(state, width)}`;
}

export function toggleFavorite(ids: string[], id: string): string[] {
  if (ids.includes(id)) return ids.filter((x) => x !== id);
  return ids.length >= MAX_FAVORITES ? ids : [...ids, id];
}

export function move(ids: string[], id: string, by: -1 | 1): string[] {
  const i = ids.indexOf(id);
  const j = i + by;
  if (i < 0 || j < 0 || j >= ids.length) return ids;
  const out = [...ids];
  [out[i], out[j]] = [out[j], out[i]];
  return out;
}

export const perPage = (l: Layout) => l.cols * l.rows;

/** Where tile `i` sits: columns across the 576 px width, rows centred in the area above the error bar. */
export function tileRect(i: number, l: Layout) {
  const k = i % perPage(l);
  const w = Math.floor(W / l.cols);
  const step = TILE_H + 2 * GAP;
  const top = Math.floor((AREA_H - (l.rows * step - 2 * GAP)) / 2);
  return {
    x: (k % l.cols) * w + GAP,
    y: top + Math.floor(k / l.cols) * step,
    w: w - 2 * GAP,
    h: TILE_H,
  };
}

export const pageOf = (selected: number, l: Layout) =>
  Math.floor(selected / perPage(l));

/** The next selection after a swipe, wrapping around; safe when the list shrank. */
export function step(selected: number, count: number, dir: -1 | 1): number {
  if (count === 0) return 0;
  const from = Math.min(selected, count - 1);
  return (from + dir + count) % count;
}
