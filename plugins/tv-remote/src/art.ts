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

const R = 97; // full-size D-pad: the volume row is text boxes below it
const CY = 100;

/** The round D-pad; navigation modes outline the line the swipes drive. */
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
  const d = R - 27;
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
      key === lit ? 40 : 34,
      key === lit ? "#fff" : active ? "#ccc" : "#555",
    );
  }
  g.beginPath();
  g.arc(c, CY, 40, 0, Math.PI * 2);
  g.fillStyle = lit === "ok" ? "#fff" : nav ? "#777" : "#555";
  g.fill();
  g.fillStyle = lit === "ok" ? "#000" : nav ? "#fff" : "#999";
  g.font = "bold 18px sans-serif";
  g.fillText("OK", c, CY + 1);
  if (mode === "vertical") outline(g, c - 30, CY - R + 2, 60, 2 * R - 4);
  if (mode === "horizontal") outline(g, c - R + 2, CY - 30, 2 * R - 4, 60);
  return [await png(g, 0), await png(g, H)];
}

type Pill = { key: string; x: number; y: number; w: number };

/** One button: a pill, ringed when selected, with its icon (or the TV name for Connection). */
function pill(g: CanvasRenderingContext2D, p: Pill, active: boolean, selected: boolean, label = "") {
  g.fillStyle = "#333";
  g.beginPath();
  g.roundRect(p.x - p.w / 2, p.y - 13, p.w, 26, 13);
  g.fill();
  if (selected) {
    g.strokeStyle = "#fff";
    g.lineWidth = 3;
    g.stroke();
  }
  const color = active ? "#fff" : "#999";
  if (p.key === "power") power(g, p.x, p.y, color);
  else if (p.key === "connect") {
    g.fillStyle = color;
    g.font = "13px sans-serif";
    g.fillText(label, p.x, p.y + 1, p.w - 10);
  } else icon(g, BUTTON_ICONS[p.key], p.x, p.y, 22, color);
}

const BUTTON_ICONS: Record<string, keyof typeof ICONS> = {
  disconnect: "tv_off",
  back: "arrow_back",
  home: "home",
  mute: "volume_off",
  voldown: "volume_down",
  volup: "volume_up",
};

// Row 1, in the top image above the hints: Power · Connection · Disconnect.
const TOP: Pill[] = [
  { key: "power", x: 26, y: 20, w: 40 },
  { key: "connect", x: 100, y: 20, w: 96 },
  { key: "disconnect", x: 174, y: 20, w: 40 },
];
// Rows 2 and 3, in the buttons image: Back · Home · Mute, then Vol − · (empty) · Vol +.
const ROWS: Pill[] = [
  { key: "back", x: 36, y: 25, w: 60 },
  { key: "home", x: 100, y: 25, w: 60 },
  { key: "mute", x: 164, y: 25, w: 60 },
  { key: "voldown", x: 36, y: 75, w: 60 },
  { key: "volup", x: 164, y: 75, w: 60 },
];

/** Row 1 (Power, Connection showing `connection`, Disconnect) over the two hint lines. */
export async function top(mode: Mode, sel: number, connection: string, hintText: string): Promise<number[]> {
  const g = canvas(W, H);
  const on = mode === "buttons";
  if (on) outline(g, 1, 3, W - 2, 34);
  for (const p of TOP) pill(g, p, on, on && BUTTON_KEYS[sel] === p.key, connection);
  g.fillStyle = "#bbb";
  g.font = "14px sans-serif";
  hintText.split("\n").forEach((line, i) => g.fillText(line, W / 2, 60 + i * 22, W - 4));
  return png(g);
}

/** Rows 2 and 3; buttons mode outlines row 2 and rings the selection, volume mode outlines row 3. */
export async function buttons(mode: Mode, sel: number): Promise<number[]> {
  const g = canvas(W, H);
  if (mode === "buttons") outline(g, 1, 4, W - 2, 42);
  if (mode === "volume") outline(g, 1, 54, W - 2, 42);
  for (const p of ROWS) {
    const active = p.y > 50 ? mode === "volume" : mode === "buttons";
    pill(g, p, active, mode === "buttons" && BUTTON_KEYS[sel] === p.key);
  }
  return png(g);
}
