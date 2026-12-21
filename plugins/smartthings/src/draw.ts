import { ICON, iconCentre, perPage, type Icon, type Layout } from "./devices";
import { greyPng } from "./png";
import { PATHS } from "./symbols";

const SHAPE = {
  on: "lightbulb_fill",
  off: "lightbulb",
  offline: "cloud_off",
} as const;

type Rect = { x: number; y: number; w: number; h: number };

/** Where the 4 images go: per row, one strip around the first two icons and one square around the third, so every
 *  icon sits wholly in one image (a toggle resends one image) and images stay small (20–288 x 20–144). */
export function imageRects(l: Layout): Rect[] {
  if (l.cols !== 3 || l.rows !== 2)
    throw new Error("images are cut for a 3 x 2 grid");
  return [0, 3].flatMap((first) => {
    const [a, b, c] = [0, 1, 2].map((k) => iconCentre(first + k, l));
    const y = a.y - ICON / 2;
    return [
      { x: a.x - ICON / 2, y, w: b.x - a.x + ICON, h: ICON },
      { x: c.x - ICON / 2, y, w: ICON, h: ICON },
    ];
  });
}

/** Which image (index into imageRects) holds tile k's icon. */
export const imageOf = (k: number, l: Layout) =>
  Math.floor((k % perPage(l)) / l.cols) * 2 + (k % l.cols === 2 ? 1 : 0);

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

/** The page's icons on one 576x288 canvas (black elsewhere), cut into the 4 images of imageRects, as greyscale PNGs. */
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
  icons.forEach((icon, i) => {
    const { x, y } = iconCentre(i, layout);
    g.save();
    g.translate(x - ICON / 2, y + ICON / 2); // the symbols' viewBox is 0 -960 960 960
    g.scale(ICON / 960, ICON / 960);
    g.fillStyle = icon === "on" ? "#fff" : "#999"; // off and offline a step dimmer
    g.fill(new Path2D(PATHS[SHAPE[icon]]));
    g.restore();
  });
  return Promise.all(imageRects(layout).map((r) => cut(g, r)));
}
