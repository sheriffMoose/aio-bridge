export type Gesture = "tap" | "double" | "up" | "down" | "long" | "doublehold";
export type Mode = "vertical" | "horizontal" | "volume" | "buttons";

/** The buttons row, left to right; in buttons mode swipes move the selection along it. */
export const BUTTON_KEYS = ["power", "home", "mute"] as const;

export const MENU = ["Exit", "Disconnect"] as const;

export type Action = { key: string } | { mode: Mode } | { select: number } | null;

// Hold switches within a pair (↕/↔, volume/buttons); double tap + hold jumps between the pairs (tap + hold is the system menu).
const NEXT: Record<Mode, Mode> = {
  vertical: "horizontal",
  horizontal: "vertical",
  volume: "buttons",
  buttons: "volume",
};

/** What a gesture does in a mode (`sel` is the selected button in buttons mode). Double tap is always Back. */
export function act(g: Gesture, mode: Mode, sel: number): Action {
  if (g === "double") return { key: "back" };
  if (g === "doublehold")
    return { mode: mode === "vertical" || mode === "horizontal" ? "volume" : "vertical" };
  if (g === "long") return { mode: NEXT[mode] };
  if (g === "tap") return { key: mode === "buttons" ? BUTTON_KEYS[sel] : "ok" };
  // shortcut: SCROLL_TOP_EVENT ("up") is assumed to be the swipe that means up; swap here if it feels reversed.
  const up = g === "up";
  if (mode === "vertical") return { key: up ? "up" : "down" };
  if (mode === "horizontal") return { key: up ? "left" : "right" };
  if (mode === "volume") return { key: up ? "volup" : "voldown" };
  const n = BUTTON_KEYS.length;
  return { select: (sel + (up ? n - 1 : 1)) % n };
}
