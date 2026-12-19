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
  app?: string | null; // package of the app on screen, as the TV reports it
  volume?: number | null;
  muted?: boolean;
};

const APPS: Record<string, string> = {
  "com.google.android.youtube.tv": "YouTube",
  "com.netflix.ninja": "Netflix",
  "com.amazon.amazonvideo.livingroom": "Prime Video",
  "com.disney.disneyplus": "Disney+",
  "com.spotify.tv.android": "Spotify",
  "com.google.android.apps.tv.launcherx": "Home",
};

/** A short name for an app package: known apps by name, others by the last part of the package. */
export function appLabel(pkg: string): string {
  const last = pkg.split(".").pop() ?? pkg;
  return APPS[pkg] ?? last.charAt(0).toUpperCase() + last.slice(1);
}

const MODE_HINTS = {
  horizontal: "↔ Navigate · hold ↕",
  vertical: "↕ Navigate · hold Vol",
  volume: "Volume · hold Buttons",
  buttons: "Buttons · hold ↔",
} as const;

/** The gesture cheat sheet for the current mode. */
export const hints = (mode: keyof typeof MODE_HINTS) => `${MODE_HINTS[mode]}\n2×tap Back · ⋯ in Buttons`;

/** Text for the TV-name pill and the status line. */
/** The info card: the app on screen and the volume. Never blank: the glasses drop an empty text box. */
function info(s: ScreenState) {
  const parts = [s.app && appLabel(s.app), s.muted ? "Muted" : s.volume != null && `Vol ${s.volume}`].filter(
    Boolean,
  );
  return parts.join("  ·  ") || "No app info"; // plain text: the glasses font may lack some symbols
}

export function render(s: ScreenState): { header: string; status: string; info: string } {
  return {
    header: `${s.tvName ?? "No TV"}  ${s.error ? "○" : "●"}`,
    status: s.error ?? (s.last ? `${LABELS[s.last.key] ?? s.last.key}  ${s.last.ok ? "✓" : "✗"}` : "Ready"),
    info: info(s),
  };
}
