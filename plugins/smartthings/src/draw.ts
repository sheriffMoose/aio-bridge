import {
  iconCentre,
  iconSize,
  perPage,
  type Icon,
  type Layout,
} from "./devices";
import { greyPng } from "./png";
import { PATHS } from "./symbols";

const SHAPE = {
  on: "lightbulb_fill",
  off: "lightbulb",
  offline: "cloud_off",
} as const;

type Rect = { x: number; y: number; w: number; h: number };

/** Where the images go (4 at most), so every icon sits wholly in one image (a toggle resends one image) and images
 *  stay small (20–288 x 20–144): one square per icon, except 3 x 2, where per row a strip holds the first two icons. */
export function imageRects(l: Layout): Rect[] {
  const s = iconSize(l);
  const box = (k: number) => {
    const c = iconCentre(k, l);
    return { x: c.x - s / 2, y: c.y - s / 2, w: s, h: s };
  };
  const n = perPage(l);
  if (n <= 4) return [...Array(n).keys()].map(box);
  if (l.cols !== 3 || l.rows !== 2)
    throw new Error("more than 4 icons are cut for 3 x 2 only");
  return [0, 3].flatMap((first) => {
    const [a, b] = [box(first), box(first + 1)];
    return [{ ...a, w: b.x + s - a.x }, box(first + 2)];
  });
}

/** Which image (index into imageRects) holds tile k's icon. */
export function imageOf(k: number, l: Layout) {
  const i = k % perPage(l);
  return perPage(l) <= 4 ? i : Math.floor(i / 3) * 2 + (i % 3 === 2 ? 1 : 0);
}

async function cut(g: CanvasRenderingContext2D, r: Rect) {
  const d = g.getImageData(r.x, r.y, r.w, r.h).data;
  const grey = new Uint8Array(r.w * r.h).map(
    (_, i) =>
      Math.round(
        (d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) / 17,
      ) * 17, // the glasses show 16 greys
  );
  return Array.from(await greyPng(grey, r.w, r.h));
}

/** The page's icons on one 576x288 canvas (black elsewhere), cut into the images of imageRects, as greyscale PNGs. */
export async function drawIcons(
  icons: Icon[],
  layout: Layout,
): Promise<number[][]> {
  const c = document.createElement("canvas");
  c.width = 576;
  c.height = 288;
  const g = c.getContext("2d")!;
  g.fillStyle = "#000";
  g.fillRect(0, 0, 576, 288);
  const s = iconSize(layout);
  icons.forEach((icon, i) => {
    const { x, y } = iconCentre(i, layout);
    g.save();
    g.translate(x - s / 2, y + s / 2); // the symbols' viewBox is 0 -960 960 960
    g.scale(s / 960, s / 960);
    g.fillStyle = icon === "on" ? "#fff" : "#999"; // off and offline a step dimmer
    g.fill(new Path2D(PATHS[SHAPE[icon]]));
    g.restore();
  });
  return Promise.all(imageRects(layout).map((r) => cut(g, r)));
}
