// The glasses show at most 4 images of about 200x100 each, so the largest board is a 2x2 grid of them: 400x200.
export const BOARD_W = 400;
export const BOARD_H = 200;

/**
 * Where n gauges go on the board: one row, each ring as big as its column and the board's height allow.
 * `s` scales icons and text with the ring (1 = the original 34 px ring); `nameY` is the name's centre line.
 */
export function layout(n: number) {
  const col = BOARD_W / Math.max(n, 1);
  // Height: ring (2r) + its 6 px stroke + percent and name below, which take ~1.2r together at this scale.
  const r = Math.floor(Math.min(col / 2 - 10, (BOARD_H - 12) / 3.25));
  const s = r / 34;
  const block = 2 * r + 1.25 * r;
  const cy = Math.round((BOARD_H - block) / 2 + r + 4);
  const cx = Array.from({ length: n }, (_, i) => Math.round(col * i + col / 2));
  return { cx, cy, r, s, nameY: Math.round(cy + r + 24 * s) };
}
