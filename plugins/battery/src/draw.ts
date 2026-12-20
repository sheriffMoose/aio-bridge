// png.ts is a copy of TV Remote's: each plugin is packaged on its own, so it can't import across plugins.
import { greyPng } from "./png";
import { fitName, type Gauge, type Kind } from "./gauges";

import { BOARD_H, BOARD_W, layout } from "./layout";

/** One tile of the board, as the glasses take it: 200x100, greyscale snapped to the display's 16 levels. */
export const W = BOARD_W / 2;
export const H = BOARD_H / 2;

async function tile(g: CanvasRenderingContext2D, x: number, y: number) {
  const d = g.getImageData(x, y, W, H).data;
  const grey = new Uint8Array(W * H).map(
    (_, i) =>
      Math.round(
        (d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) / 17,
      ) * 17,
  );
  return Array.from(await greyPng(grey, W, H));
}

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

/** The board: a 270° track open at the bottom per device, the level as a bright arc, icon inside, percent in the
 * gap, name below; sized by [layout]. Returns the four tiles: top-left, top-right, bottom-left, bottom-right. */
export async function board(list: Gauge[]): Promise<number[][]> {
  const c = document.createElement("canvas");
  c.width = BOARD_W;
  c.height = BOARD_H;
  const g = c.getContext("2d")!;
  g.fillStyle = "#000";
  g.fillRect(0, 0, BOARD_W, BOARD_H);
  g.textAlign = "center";
  g.textBaseline = "middle";
  g.lineCap = g.lineJoin = "round";
  const { cx: xs, cy, r, s, nameY } = layout(list.length);
  xs.forEach((cx, i) => {
    const d = list[i];
    g.lineWidth = 6 * s;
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
    g.save();
    g.translate(cx, cy - 2 * s);
    g.scale(s, s);
    icon(g, d.kind, 0, 0);
    g.restore();
    g.font = `bold ${Math.round(18 * s)}px sans-serif`;
    const text = d.percent === null ? "–" : `${d.percent}`;
    g.fillText(text, cx, cy + r + 4 * s);
    if (d.charging) {
      g.save();
      g.translate(cx - g.measureText(text).width / 2 - 8 * s, cy + r + 4 * s);
      g.scale(s, s);
      bolt(g, 0, 0);
      g.restore();
    }
    const name = fitName(
      d.name,
      BOARD_W / list.length - 6,
      Math.round(15 * Math.min(s, 1.3)),
      (t, px) => ((g.font = `${px}px sans-serif`), g.measureText(t).width),
    );
    g.font = `${name.px}px sans-serif`;
    g.fillStyle = "#bbb";
    g.fillText(name.text, cx, nameY);
  });
  return Promise.all([
    tile(g, 0, 0),
    tile(g, W, 0),
    tile(g, 0, H),
    tile(g, W, H),
  ]);
}
