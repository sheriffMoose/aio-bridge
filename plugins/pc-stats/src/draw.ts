import type { Layout } from "./layout";
import { cellRect } from "./layout";
import { METRICS, type Metric } from "./metrics";
import { greyPng } from "./png";
import type { Snapshot } from "./text";

const W = 288;
const H = 144;

async function quad(g: CanvasRenderingContext2D, x: number, y: number) {
  const d = g.getImageData(x, y, W, H).data;
  const grey = new Uint8Array(W * H).map(
    (_, i) =>
      Math.round(
        (d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) / 17,
      ) * 17,
  );
  return Array.from(await greyPng(grey, W, H));
}

function tile(
  g: CanvasRenderingContext2D,
  m: Metric,
  snap: Snapshot,
  r: { x: number; y: number; w: number; h: number },
) {
  const v = snap.values[m.key];
  const pad = Math.max(4, r.h * 0.06);
  const labelPx = Math.min(14, Math.round(r.h * 0.2));
  g.textBaseline = "top";
  g.textAlign = "left";
  g.fillStyle = "#bbb";
  g.font = `${labelPx}px sans-serif`;
  g.fillText(m.label, r.x + pad, r.y + pad);

  // Value fits the width and the middle third; the unit follows it, smaller.
  const num = m.fmt(v);
  let px = Math.round(r.h * 0.4);
  const width = (p: number) => {
    g.font = `bold ${p}px sans-serif`;
    const n = g.measureText(num).width;
    g.font = `${Math.round(p * 0.5)}px sans-serif`;
    return n + 3 + g.measureText(m.unit).width;
  };
  while (px > 8 && width(px) > r.w - 2 * pad) px--;
  const vy = r.y + pad + labelPx + 1;
  g.fillStyle = v === null ? "#888" : "#fff";
  g.font = `bold ${px}px sans-serif`;
  g.fillText(num, r.x + pad, vy);
  const nw = g.measureText(num).width;
  g.font = `${Math.round(px * 0.5)}px sans-serif`;
  g.fillStyle = "#bbb";
  g.fillText(m.unit, r.x + pad + nw + 3, vy + px * 0.4);

  // Sparkline in the bottom third; % metrics on 0-100, others min..max of history.
  const pts = snap.history[m.key] ?? [];
  const real = pts.filter((p): p is number => p !== null);
  if (real.length > 1) {
    const pct = m.key.endsWith("_pct");
    const lo = pct ? 0 : Math.min(...real);
    const hi = pct ? 100 : Math.max(...real);
    const top = r.y + (r.h * 2) / 3;
    const bot = r.y + r.h - pad;
    const sw = r.w - 2 * pad;
    g.strokeStyle = "#fff";
    g.lineWidth = 1.5;
    g.beginPath();
    let pen = false;
    pts.forEach((p, i) => {
      if (p === null) return void (pen = false);
      const px2 = r.x + pad + (i / Math.max(1, pts.length - 1)) * sw;
      const py = bot - ((p - lo) / (hi - lo || 1)) * (bot - top);
      pen ? g.lineTo(px2, py) : g.moveTo(px2, py);
      pen = true;
    });
    g.stroke();
  }

  if (m.hot(v)) {
    g.strokeStyle = "#fff";
    g.lineWidth = 4;
    g.strokeRect(r.x + 2, r.y + 2, r.w - 4, r.h - 4);
  }
}

/** The grid on one 576x288 canvas, returned as four greyscale PNGs: TL, TR, BL, BR. */
export async function drawGrid(
  layout: Layout,
  snap: Snapshot,
): Promise<number[][]> {
  const c = document.createElement("canvas");
  c.width = 576;
  c.height = 288;
  const g = c.getContext("2d")!;
  g.fillStyle = "#000";
  g.fillRect(0, 0, 576, 288);
  g.lineJoin = "round";
  layout.cells.forEach((key, i) => {
    const r = cellRect(layout, i);
    g.strokeStyle = "#222"; // the display lifts dark greys: keep separators faint
    g.lineWidth = 1;
    g.strokeRect(r.x + 0.5, r.y + 0.5, r.w - 1, r.h - 1);
    const m = METRICS.find((x) => x.key === key);
    if (m) tile(g, m, snap, r);
  });
  return Promise.all([
    quad(g, 0, 0),
    quad(g, W, 0),
    quad(g, 0, H),
    quad(g, W, H),
  ]);
}
