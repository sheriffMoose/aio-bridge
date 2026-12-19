export const ERRORS = {
  bridge_down: "Bridge not running – open AIO Bridge",
  not_paired: "Pair your TV in AIO Bridge",
  tv_unreachable: "TV offline",
} as const;

export const LABELS: Record<string, string> = {
  up: "Up",
  down: "Down",
  left: "Left",
  right: "Right",
  ok: "OK",
  back: "Back",
  home: "Home",
  playpause: "Play/Pause",
  volup: "Vol +",
  voldown: "Vol −",
  mute: "Mute",
  power: "Power",
};

export type ScreenState = {
  tvName: string | null;
  last: { key: string; ok: boolean } | null;
  error: string | null;
};

const MODE_HINTS = {
  vertical: "↕ Navigate · hold ↔ · 2×tap+hold Volume",
  horizontal: "↔ Navigate · hold ↕ · 2×tap+hold Volume",
  volume: "Volume · hold Buttons · 2×tap+hold Nav",
  buttons: "Buttons · swipe pick · tap press · hold Vol",
} as const;

/** The gesture cheat sheet for the current mode. */
export const hints = (mode: keyof typeof MODE_HINTS) => `${MODE_HINTS[mode]}\n2×tap Back   3×tap Connection`;

/** Text for the TV-name pill and the status line. */
export function render(s: ScreenState): { header: string; status: string } {
  return {
    header: `${s.tvName ?? "No TV"}  ${s.error ? "○" : "●"}`,
    status: s.error ?? (s.last ? `${LABELS[s.last.key] ?? s.last.key}  ${s.last.ok ? "✓" : "✗"}` : "Ready"),
  };
}
