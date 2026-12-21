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
/** The layouts he can pick on the phone page. At most 6 tiles: a page allows 8 text boxes (tiles + the hidden gesture
 *  box + the error bar). The first is the default. */
export const LAYOUTS: Layout[] = [
  { cols: 3, rows: 2 },
  { cols: 2, rows: 2 },
  { cols: 3, rows: 1 },
  { cols: 2, rows: 1 },
];
export const GRID = LAYOUTS[0];
export const layoutName = (l: Layout) => `${l.cols}x${l.rows}`;
/** The saved layout ("3x2"); anything else means the default. */
export const parseLayout = (raw: string | null) =>
  LAYOUTS.find((l) => layoutName(l) === raw) ?? GRID;
const W = 576;
const GAP = 2;
/** Tiles live above the error bar's spot (y 245, as in the agent plugin), so the bar never covers them. */
export const AREA_H = 243;
/** Border (1) + padding (4) on each side of a tile's text box. */
export const INSET = 5;
const LINE = 27; // the firmware's fixed line height
/** Lines per tile: the name, room for the icon (drawn in the image behind), a status word. 4 in two rows, 8 in one. */
export const linesOf = (l: Layout) =>
  Math.floor(
    (Math.floor((AREA_H + 2 * GAP) / l.rows) - 2 * GAP - 2 * INSET) / LINE,
  );
/** The icon's size in px: it fits the middle lines (and an image is at most 144 px tall). */
export const iconSize = (l: Layout) => (l.rows === 1 ? 128 : 48);
// Brackets round the selected tile's name: a text change, so moving it needs no page rebuild (a border would).
const OPEN = "【 ";
const CLOSE = " 】";
const UNDERLINE = "━━━━━"; // the selected tile's bottom line, when it has no status word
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

/** What one tile's text box says, centred in `width` (its inner width): the name (in 【】 when selected), empty lines
 *  over the icon, then a status word on the last of `lines` lines. The on/off state itself is the icon. */
export function tileText(
  d: Device,
  pending: Pending | undefined,
  width: number,
  selected = false,
  lines = 4,
): string {
  const marks = selected ? getTextWidth(OPEN + CLOSE) : 0;
  const label = pxTruncate(d.label, width - marks);
  const name = selected ? OPEN + label + CLOSE : label;
  const status =
    pending === "busy"
      ? "…"
      : pending === "failed"
        ? "failed"
        : !d.online
          ? "offline"
          : d.on === null
            ? "?"
            : selected
              ? UNDERLINE
              : "";
  return `${centre(name, width)}${"\n".repeat(lines - 1)}${status ? centre(status, width) : " "}`;
}

/** Which icon a tile shows in the image behind its text. */
export type Icon = "on" | "off" | "offline";
export const iconOf = (d: Device): Icon =>
  !d.online ? "offline" : d.on ? "on" : "off";

/** The centre of tile `i`'s icon: middle of the tile, over its empty lines. */
export function iconCentre(i: number, l: Layout) {
  const r = tileRect(i, l);
  return {
    x: r.x + r.w / 2,
    y: r.y + INSET + LINE + ((linesOf(l) - 2) * LINE) / 2,
  };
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
  const h = linesOf(l) * LINE + 2 * INSET;
  const step = h + 2 * GAP;
  const top = Math.floor((AREA_H - (l.rows * step - 2 * GAP)) / 2);
  return {
    x: (k % l.cols) * w + GAP,
    y: top + Math.floor(k / l.cols) * step,
    w: w - 2 * GAP,
    h,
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
