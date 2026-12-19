export type Gesture = "tap" | "double" | "up" | "down" | "long";
export type Mode = "vertical" | "horizontal" | "volume" | "buttons";

/** The buttons row, left to right; in buttons mode swipes move the selection along it. */
export const BUTTON_KEYS = ["power", "home", "mute", "more"] as const; // "more" opens Exit / Disconnect

export const MENU = ["Exit", "Disconnect"] as const;

export type Action = { key: string } | { mode: Mode } | { select: number } | null;

// Hold cycles through every mode (tap + hold and double tap + hold belong to the glasses' system menu).
const NEXT: Record<Mode, Mode> = {
  vertical: "horizontal",
  horizontal: "volume",
  volume: "buttons",
  buttons: "vertical",
};

/** What a gesture does in a mode (`sel` is the selected button in buttons mode). Double tap is always Back. */
export function act(g: Gesture, mode: Mode, sel: number): Action {
  if (g === "double") return { key: "back" };
  if (g === "long") return { mode: NEXT[mode] };
  if (g === "tap") {
    if (mode === "volume") return null;
    return { key: mode === "buttons" ? BUTTON_KEYS[sel] : "ok" };
  }
  // shortcut: SCROLL_TOP_EVENT ("up") is assumed to be the swipe that means up; swap here if it feels reversed.
  const up = g === "up";
  if (mode === "vertical") return { key: up ? "up" : "down" };
  if (mode === "horizontal") return { key: up ? "left" : "right" };
  if (mode === "volume") return { key: up ? "volup" : "voldown" };
  const n = BUTTON_KEYS.length;
  return { select: (sel + (up ? n - 1 : 1)) % n };
}
