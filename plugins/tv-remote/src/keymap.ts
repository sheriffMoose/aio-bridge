export type Gesture = "tap" | "double" | "up" | "down" | "long";
export type Mode = "vertical" | "horizontal" | "volume" | "buttons";

/** The selectable buttons, top row then second row; in buttons mode swipes move the ring along them. */
export const BUTTON_KEYS = ["power", "connect", "disconnect", "back", "home", "mute"] as const; // connect/disconnect go to the bridge
const STAY = ["back", "mute"]; // often pressed again, so they keep buttons mode

/** A key press may also switch mode afterwards (back to navigating after Home, Power, Disconnect). */
export type Action =
  { key: string; mode?: Mode } | { mode: Mode } | { select: number } | { exit: true } | null;

// Hold cycles through every mode (tap + hold and double tap + hold belong to the glasses' system menu).
const NEXT: Record<Mode, Mode> = {
  horizontal: "vertical", // ↔ is the starting mode
  vertical: "volume",
  volume: "buttons",
  buttons: "horizontal",
};

/** What a gesture does in a mode (`sel` is the selected button in buttons mode). Double tap always exits (Even Hub rule). */
export function act(g: Gesture, mode: Mode, sel: number): Action {
  if (g === "double") return { exit: true };
  if (g === "long") return { mode: NEXT[mode] };
  if (g === "tap") {
    if (mode === "volume") return { key: "mute" };
    if (mode !== "buttons") return { key: "ok" };
    const key = BUTTON_KEYS[sel];
    return STAY.includes(key) ? { key } : { key, mode: "horizontal" };
  }
  // shortcut: SCROLL_TOP_EVENT ("up") is assumed to be the swipe that means up; swap here if it feels reversed.
  const up = g === "up";
  if (mode === "vertical") return { key: up ? "up" : "down" };
  if (mode === "horizontal") return { key: up ? "left" : "right" };
  if (mode === "volume") return { key: up ? "volup" : "voldown" };
  const n = BUTTON_KEYS.length;
  return { select: (sel + (up ? n - 1 : 1)) % n };
}
