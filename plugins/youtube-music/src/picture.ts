import { canvasPng } from "./cover";

export const PIC_W = 288; // the widest image the glasses take
export const PIC_H = 64;
const FONT = 24;
const LINE = 30;

/**
 * Text the glasses font can't draw (Arabic), drawn by the phone's web view: right-aligned, right to left.
 * "\n" splits title from artist (the second line dimmer); a single line wraps onto a second one.
 */
export async function textPicture(text: string): Promise<number[]> {
  const c = document.createElement("canvas");
  c.width = PIC_W;
  c.height = PIC_H;
  const g = c.getContext("2d")!;
  g.fillStyle = "#000";
  g.fillRect(0, 0, PIC_W, PIC_H);
  g.font = `${FONT}px sans-serif`;
  g.direction = "rtl";
  g.textAlign = "right";
  g.textBaseline = "middle";
  const titled = text.includes("\n");
  const lines = titled ? text.split("\n") : wrap(g, text);
  lines.slice(0, 2).forEach((l, i) => {
    g.fillStyle = titled && i ? "#999" : "#fff";
    g.fillText(ellipsize(g, l), PIC_W - 2, LINE / 2 + 2 + i * LINE);
  });
  return canvasPng(g, PIC_W, PIC_H);
}

/** Words onto two lines; whatever is left joins the second (ellipsized when drawn). */
function wrap(g: CanvasRenderingContext2D, text: string): string[] {
  const words = text.split(/\s+/).filter(Boolean);
  let first = "";
  while (words.length) {
    const next = first ? `${first} ${words[0]}` : words[0];
    if (first && g.measureText(next).width > PIC_W - 4) break;
    first = next;
    words.shift();
  }
  return [first, words.join(" ")];
}

function ellipsize(g: CanvasRenderingContext2D, l: string): string {
  if (g.measureText(l).width <= PIC_W - 4) return l;
  while (l && g.measureText(l + "…").width > PIC_W - 4) l = l.slice(0, -1);
  return l + "…";
}
