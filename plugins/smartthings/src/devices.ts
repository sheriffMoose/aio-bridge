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
/** 4 x 2: the glasses allow 8 text boxes per page, and he wants a symmetric grid. */
export const GRID: Layout = { cols: 4, rows: 2 };
const W = 576;
const H = 288;
const GAP = 2;
const NAME_MAX = 40;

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

/** What one tile says: the name, a blank line, then the state. */
export function tileText(d: Device, pending?: Pending): string {
  const name =
    d.label.length > NAME_MAX ? d.label.slice(0, NAME_MAX - 1) + "…" : d.label;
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
  return `${name}\n\n${state}`;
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

/** Where tile `i` sits on the 576x288 screen (every page uses the same spots). */
export function tileRect(i: number, l: Layout) {
  const k = i % perPage(l);
  const w = Math.floor(W / l.cols);
  const h = Math.floor(H / l.rows);
  return {
    x: (k % l.cols) * w + GAP,
    y: Math.floor(k / l.cols) * h + GAP,
    w: w - 2 * GAP,
    h: h - 2 * GAP,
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
