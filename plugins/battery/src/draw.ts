// shortcut: borrows TV Remote's PNG encoder; move png.ts to a shared folder if a third plugin needs it.
import { greyPng } from "../../tv-remote/src/png";
import type { Gauge, Kind } from "./gauges";

// The glasses drop images bigger than ~200x100, so the 400 px row of gauges goes as two halves.
export const W = 200;
export const H = 100; // gauges
export const NAMES_H = 32; // names under them
const SLOT = 100;

function canvas(h: number) {
  const c = document.createElement("canvas");
  c.width = 2 * W;
  c.height = h;
  const g = c.getContext("2d")!;
  g.fillStyle = "#000";
  g.fillRect(0, 0, c.width, h);
  g.textAlign = "center";
  g.textBaseline = "middle";
  g.strokeStyle = g.fillStyle = "#fff";
  g.lineCap = g.lineJoin = "round";
  return g;
}

/** Splits the 400 px row into the two 200 px images, greyscale snapped to the display's 16 levels. */
async function halves(
  g: CanvasRenderingContext2D,
  h: number,
): Promise<[number[], number[]]> {
  const half = async (x: number) => {
    const d = g.getImageData(x, 0, W, h).data;
    const grey = new Uint8Array(W * h).map(
      (_, i) =>
        Math.round(
          (d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) / 17,
        ) * 17,
    );
    return Array.from(await greyPng(grey, W, h));
  };
  return [await half(0), await half(W)];
}

/** Centre x of each slot: fewer than four gauges sit in the middle. */
const centres = (n: number) =>
  Array.from(
    { length: n },
    (_, i) => (2 * W - n * SLOT) / 2 + SLOT * i + SLOT / 2,
  );

/** Line icons drawn around (x, y), about 26 px. */
function icon(g: CanvasRenderingContext2D, kind: Kind, x: number, y: number) {
  g.lineWidth = 2.2;
  g.beginPath();
  switch (kind) {
    case "phone":
      g.roundRect(x - 7, y - 12, 14, 24, 3);
      g.moveTo(x - 2, y + 8);
      g.lineTo(x + 2, y + 8);
      break;
    case "glasses":
      g.arc(x - 8, y + 1, 6, 0, Math.PI * 2);
      g.moveTo(x + 14, y + 1);
      g.arc(x + 8, y + 1, 6, 0, Math.PI * 2);
      g.moveTo(x - 2, y);
      g.quadraticCurveTo(x, y - 3, x + 2, y);
      g.moveTo(x - 14, y);
      g.lineTo(x - 15, y - 4);
      g.moveTo(x + 14, y);
      g.lineTo(x + 15, y - 4);
      break;
    case "ring":
      g.ellipse(x, y, 11, 7, 0, 0, Math.PI * 2);
      g.moveTo(x + 7, y + 1);
      g.ellipse(x, y + 1, 7, 4, 0, 0, Math.PI * 2);
      break;
    case "audio": // two earbuds
      for (const dx of [-6, 6]) {
        g.moveTo(x + dx + 4, y - 5);
        g.arc(x + dx, y - 5, 4, 0, Math.PI * 2);
        g.moveTo(x + dx, y - 1);
        g.lineTo(x + dx, y + 9);
      }
      break;
    case "watch":
      g.roundRect(x - 8, y - 8, 16, 16, 4);
      g.moveTo(x - 4, y - 8);
      g.lineTo(x - 3, y - 13);
      g.lineTo(x + 3, y - 13);
      g.lineTo(x + 4, y - 8);
      g.moveTo(x - 4, y + 8);
      g.lineTo(x - 3, y + 13);
      g.lineTo(x + 3, y + 13);
      g.lineTo(x + 4, y + 8);
      break;
    default:
      g.arc(x, y, 3, 0, Math.PI * 2);
  }
  g.stroke();
}

/** A small lightning bolt for "charging", left of (x, y). */
function bolt(g: CanvasRenderingContext2D, x: number, y: number) {
  g.beginPath();
  g.moveTo(x + 2, y - 7);
  g.lineTo(x - 4, y + 1);
  g.lineTo(x, y + 1);
  g.lineTo(x - 2, y + 7);
  g.lineTo(x + 4, y - 1);
  g.lineTo(x, y - 1);
  g.closePath();
  g.fill();
}

/** The gauges row: a 270° track open at the bottom, the level as a bright arc, icon inside, percent in the gap. */
export async function gaugeRow(list: Gauge[]): Promise<[number[], number[]]> {
  const g = canvas(H);
  const cy = 44;
  const r = 34;
  centres(list.length).forEach((cx, i) => {
    const d = list[i];
    g.lineWidth = 6;
    g.strokeStyle = "#222"; // the display lifts dark greys: keep the empty track faint
    g.beginPath();
    g.arc(cx, cy, r, Math.PI * 0.75, Math.PI * 2.25);
    g.stroke();
    if (d.percent !== null) {
      g.strokeStyle = "#fff";
      g.beginPath();
      g.arc(
        cx,
        cy,
        r,
        Math.PI * 0.75,
        Math.PI * (0.75 + 1.5 * (d.percent / 100)),
      );
      g.stroke();
    }
    g.strokeStyle = g.fillStyle = d.percent === null ? "#888" : "#fff";
    icon(g, d.kind, cx, cy - 2);
    g.font = "bold 18px sans-serif";
    const text = d.percent === null ? "–" : `${d.percent}`;
    g.fillText(text, cx, cy + r + 4);
    if (d.charging) bolt(g, cx - g.measureText(text).width / 2 - 8, cy + r + 4);
  });
  return halves(g, H);
}

/** Device names under the gauges. */
export async function nameRow(list: Gauge[]): Promise<[number[], number[]]> {
  const g = canvas(NAMES_H);
  g.font = "15px sans-serif";
  g.fillStyle = "#bbb";
  centres(list.length).forEach((cx, i) =>
    g.fillText(list[i].name, cx, NAMES_H / 2),
  );
  return halves(g, NAMES_H);
}
