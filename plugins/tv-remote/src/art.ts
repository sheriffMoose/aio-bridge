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

/** The round D-pad; navigation modes outline the line the swipes drive. */
export async function dpad(lit: string | null, mode: Mode): Promise<[number[], number[]]> {
  const g = canvas(W, 2 * H);
  const c = W / 2;
  const nav = mode === "vertical" || mode === "horizontal";
  g.fillStyle = "#333";
  g.beginPath();
  g.arc(c, c, 97, 0, Math.PI * 2);
  g.fill();
  g.strokeStyle = "#777";
  g.lineWidth = 2;
  g.stroke();
  const arrows = [
    ["up", c, 30],
    ["right", W - 30, c],
    ["down", c, W - 30],
    ["left", 30, c],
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
  g.arc(c, c, 40, 0, Math.PI * 2);
  g.fillStyle = lit === "ok" ? "#fff" : nav ? "#777" : "#555";
  g.fill();
  g.fillStyle = lit === "ok" ? "#000" : nav ? "#fff" : "#999";
  g.font = "bold 18px sans-serif";
  g.fillText("OK", c, c + 1);
  if (mode === "vertical") outline(g, c - 30, 5, 60, W - 10);
  if (mode === "horizontal") outline(g, 5, c - 30, W - 10, 60);
  return [await png(g, 0), await png(g, H)];
}

// Symmetric grid: the buttons row on top (Power, Home, Mute, More), the volume row below (Vol−, gap, Vol+).
const BUTTONS: { key: string; x: number; y: number; w: number }[] = [
  { key: "power", x: 25, y: 24, w: 42 },
  { key: "home", x: 75, y: 24, w: 42 },
  { key: "mute", x: 125, y: 24, w: 42 },
  { key: "more", x: 175, y: 24, w: 42 },
  { key: "voldown", x: 25, y: 74, w: 42 }, // under Power
  { key: "volup", x: 175, y: 74, w: 42 }, // under More; the middle stays empty
];
const BUTTON_ICONS: Record<string, keyof typeof ICONS> = {
  home: "home",
  mute: "volume_off",
  voldown: "volume_down",
  volup: "volume_up",
};

/** Power / Home / Mute / More and Vol− / Vol+. The active row is outlined; in buttons mode the selected button gets a ring. */
export async function buttons(lit: string | null, mode: Mode, sel: number): Promise<number[]> {
  const g = canvas(W, H);
  if (mode === "buttons") outline(g, 1, 4, W - 2, 40); // 5 px around the pills on every side
  if (mode === "volume") outline(g, 1, 54, W - 2, 40);
  for (const b of BUTTONS) {
    const on = b.key === lit;
    const row = b.y < 50 ? "buttons" : "volume";
    const active = row === mode;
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
    else if (b.key === "more") {
      g.fillStyle = color;
      for (const dx of [-7, 0, 7]) {
        g.beginPath();
        g.arc(b.x + dx, b.y, 2.2, 0, Math.PI * 2);
        g.fill();
      }
    } else icon(g, BUTTON_ICONS[b.key], b.x, b.y, 22, color);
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
