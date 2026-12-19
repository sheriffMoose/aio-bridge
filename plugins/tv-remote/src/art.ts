import { ICONS } from "./icons";
import { BUTTON_KEYS, type Mode } from "./keymap";
import { greyPng } from "./png";

// The glasses drop images bigger than ~200x100, so the 200x200 D-pad is sent as two strips.
export const W = 200;
export const H = 100;

function canvas(w: number, h: number) {
  const c = document.createElement("canvas");
  c.width = w;
  c.height = h;
  const g = c.getContext("2d")!;
  g.fillStyle = "#000";
  g.fillRect(0, 0, w, h);
  g.textAlign = "center";
  g.textBaseline = "middle";
  return g;
}

async function png(g: CanvasRenderingContext2D, y = 0, h = H): Promise<number[]> {
  const d = g.getImageData(0, y, W, h).data;
  // luminance, snapped to the display's 16 levels
  const grey = new Uint8Array(W * h).map(
    (_, i) => Math.round((d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) / 17) * 17,
  );
  return Array.from(await greyPng(grey, W, h));
}

/** Draws a Material Symbol centred on (x, y). */
function icon(
  g: CanvasRenderingContext2D,
  name: keyof typeof ICONS,
  x: number,
  y: number,
  size: number,
  color: string,
) {
  g.save();
  g.translate(x - size / 2, y + size / 2); // the symbols' viewBox is 0 -960 960 960
  g.scale(size / 960, size / 960);
  g.fillStyle = color;
  g.fill(new Path2D(ICONS[name]));
  g.restore();
}

/** The round D-pad (like the Google TV remote), top and bottom strips, with the pressed part lit. */
/** Rounded outline around the active row. */
function outline(g: CanvasRenderingContext2D, x: number, y: number, w: number, h: number) {
  g.strokeStyle = "#fff";
  g.lineWidth = 2;
  g.beginPath();
  g.roundRect(x, y, w, h, Math.min(w, h) / 2);
  g.stroke();
}

/** The power symbol (not among the copied icons): an open ring with a bar. */
function power(g: CanvasRenderingContext2D, x: number, y: number, color: string) {
  g.strokeStyle = color;
  g.lineWidth = 2.5;
  g.lineCap = "round";
  g.beginPath();
  g.arc(x, y + 1, 8, -Math.PI / 2 + 0.7, -Math.PI / 2 - 0.7 + Math.PI * 2);
  g.moveTo(x, y - 9);
  g.lineTo(x, y);
  g.stroke();
}

const R = 72; // D-pad radius: the volume row sits under it in the same 200x200 image
const CY = 76; // D-pad centre height
const VOL = [
  { key: "voldown", x: 50, icon: "volume_down" },
  { key: "volup", x: 150, icon: "volume_up" },
] as const;
const VOL_Y = 170; // with the pad image at y 88 this lines up with the status card (236–280)

/** Disconnect (not among the copied icons): a TV outline with a slash through it. */
function tvOff(g: CanvasRenderingContext2D, x: number, y: number, color: string) {
  g.strokeStyle = color;
  g.lineWidth = 2.5;
  g.lineCap = "round";
  g.beginPath();
  g.roundRect(x - 10, y - 8, 20, 14, 2);
  g.moveTo(x - 5, y + 10);
  g.lineTo(x + 5, y + 10);
  g.moveTo(x - 12, y - 11);
  g.lineTo(x + 12, y + 11);
  g.stroke();
}

/** The round D-pad with Vol− / Vol+ under it; the active mode's line or row is outlined. */
export async function dpad(lit: string | null, mode: Mode): Promise<[number[], number[]]> {
  const g = canvas(W, 2 * H);
  const c = W / 2;
  const nav = mode === "vertical" || mode === "horizontal";
  g.fillStyle = "#333";
  g.beginPath();
  g.arc(c, CY, R, 0, Math.PI * 2);
  g.fill();
  g.strokeStyle = "#777";
  g.lineWidth = 2;
  g.stroke();
  const d = R - 22;
  const arrows = [
    ["up", c, CY - d],
    ["right", c + d, CY],
    ["down", c, CY + d],
    ["left", c - d, CY],
  ] as const;
  for (const [key, x, y] of arrows) {
    const active = key === "up" || key === "down" ? mode === "vertical" : mode === "horizontal";
    icon(
      g,
      `keyboard_arrow_${key}`,
      x,
      y,
      key === lit ? 34 : 28,
      key === lit ? "#fff" : active ? "#ccc" : "#555",
    );
  }
  g.beginPath();
  g.arc(c, CY, 28, 0, Math.PI * 2);
  g.fillStyle = lit === "ok" ? "#fff" : nav ? "#777" : "#555";
  g.fill();
  g.fillStyle = lit === "ok" ? "#000" : nav ? "#fff" : "#999";
  g.font = "bold 15px sans-serif";
  g.fillText("OK", c, CY + 1);
  if (mode === "vertical") outline(g, c - 24, CY - R + 2, 48, 2 * R - 4);
  if (mode === "horizontal") outline(g, c - R + 2, CY - 24, 2 * R - 4, 48);
  for (const v of VOL) {
    g.fillStyle = v.key === lit ? "#fff" : "#333";
    g.beginPath();
    g.roundRect(v.x - 30, VOL_Y - 15, 60, 30, 15);
    g.fill();
    icon(g, v.icon, v.x, VOL_Y, 22, v.key === lit ? "#000" : mode === "volume" ? "#fff" : "#999");
  }
  if (mode === "volume") outline(g, 15, VOL_Y - 20, 170, 40); // 5 px around the pills
  return [await png(g, 0), await png(g, H)];
}

// Power · Home · Mute on top, Disconnect below; buttons mode outlines the block and rings the selection.
const BUTTONS: { key: string; x: number; y: number; w: number }[] = [
  { key: "power", x: 36, y: 26, w: 60 },
  { key: "home", x: 100, y: 26, w: 60 },
  { key: "mute", x: 164, y: 26, w: 60 },
  { key: "disconnect", x: 100, y: 74, w: 60 }, // under Home
];
const BUTTON_ICONS: Record<string, keyof typeof ICONS> = { home: "home", mute: "volume_off" };

/** Power / Home / Mute and Disconnect. */
export async function buttons(lit: string | null, mode: Mode, sel: number): Promise<number[]> {
  const g = canvas(W, H);
  if (mode === "buttons") outline(g, 1, 4, W - 2, 92);
  for (const b of BUTTONS) {
    const on = b.key === lit;
    const active = mode === "buttons";
    const selected = mode === "buttons" && BUTTON_KEYS[sel] === b.key;
    g.fillStyle = on ? "#fff" : "#333";
    g.beginPath();
    g.roundRect(b.x - b.w / 2, b.y - 15, b.w, 30, 15);
    g.fill();
    if (selected) {
      g.strokeStyle = "#fff";
      g.lineWidth = 3;
      g.stroke();
    }
    const color = on ? "#000" : active ? "#fff" : "#999";
    if (b.key === "power") power(g, b.x, b.y, color);
    else if (b.key === "disconnect") tvOff(g, b.x, b.y, color);
    else icon(g, BUTTON_ICONS[b.key], b.x, b.y, 22, color);
  }
  return png(g);
}

export const HINTS_H = 64;

/** The gesture hints as an image: a text box here scrolled on every swipe. */
export async function hintsImage(text: string): Promise<number[]> {
  const g = canvas(W, HINTS_H);
  g.fillStyle = "#bbb";
  g.font = "14px sans-serif";
  text
    .split("\n")
    .forEach((line, i, all) => g.fillText(line, W / 2, HINTS_H / 2 + (i - (all.length - 1) / 2) * 22));
  return png(g, 0, HINTS_H);
}
