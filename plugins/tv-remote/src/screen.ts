export const ERRORS = {
  bridge_down: "Open AIO Bridge", // short: the status card fits ~25 characters
  not_paired: "Pair TV in AIO Bridge",
  tv_unreachable: "TV offline",
  allow: "Tap Allow on your phone", // AIO Bridge asks before a plugin may use the TV
  denied: "Not allowed · tap to ask",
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
  disconnected?: boolean; // the user pressed Disconnect; the next key reconnects
};

const MODE_HINTS = {
  horizontal: "↔ Navigate · hold ↕",
  vertical: "↕ Navigate · hold Vol",
  volume: "Volume · tap Mute · hold Buttons",
  buttons: "Buttons · hold ↔",
} as const;

/** The gesture cheat sheet for the current mode. */
export const hints = (mode: keyof typeof MODE_HINTS) => `${MODE_HINTS[mode]}\n2×tap Exit`;

/** Text for the TV-name pill and the status line. */

export function render(s: ScreenState): { header: string; status: string } {
  return {
    header: `${s.tvName ?? "No TV"}  ${s.error || s.disconnected ? "○" : "●"}`,
    status:
      s.error ??
      (s.disconnected ? "Disconnected" : null) ??
      (s.last ? `${LABELS[s.last.key] ?? s.last.key}  ${s.last.ok ? "✓" : "✗"}` : "Ready"),
  };
}
