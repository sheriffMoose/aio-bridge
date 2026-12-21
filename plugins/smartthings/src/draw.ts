import { ICON, iconCentre, type Icon, type Layout } from "./devices";
import { greyPng } from "./png";
import { PATHS } from "./symbols";

const W = 288;
const H = 144;
const SHAPE = {
  on: "lightbulb_fill",
  off: "lightbulb",
  offline: "cloud_off",
} as const;

async function quad(g: CanvasRenderingContext2D, x: number, y: number) {
  const d = g.getImageData(x, y, W, H).data;
  const grey = new Uint8Array(W * H).map(
    (_, i) =>
      Math.round(
        (d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) / 17,
      ) * 17, // the glasses show 16 greys
  );
  return Array.from(await greyPng(grey, W, H));
}

/** The page's icons on one 576x288 canvas (black elsewhere), as four greyscale PNGs: TL, TR, BL, BR. */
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
  return Promise.all([
    quad(g, 0, 0),
    quad(g, W, 0),
    quad(g, 0, H),
    quad(g, W, H),
  ]);
}
