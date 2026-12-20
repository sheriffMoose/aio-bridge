/** What a gauge draws: a ring with the device's picture inside and the percentage under it. */
export type Kind = "phone" | "glasses" | "ring" | "audio" | "watch" | "other";
export type Gauge = {
  name: string;
  kind: Kind;
  percent: number | null;
  charging: boolean;
};
export type Level = { percent: number; charging: boolean };
export type Gadget = { name: string; kind: string; percent: number };

/** The glasses fit four gauges across. */
export const MAX = 4;

/**
 * Phone and glasses always have a slot (a dash while unknown); the ring only once it has reported; then Bluetooth
 * devices (earbuds first, as the module sorts them) fill what is left.
 */
export function gauges(
  s: {
    phoneName?: string;
    glassesName?: string;
    phone?: Level;
    glasses?: Level;
    ring?: Level;
    devices: Gadget[];
  },
  max = MAX,
  short = shortName, // the phone page has room for full names
): Gauge[] {
  const fixed = (name: string, kind: Kind, l?: Level): Gauge => ({
    name,
    kind,
    percent: l?.percent ?? null,
    charging: l?.charging ?? false,
  });
  const out = [
    fixed(short(s.phoneName ?? "Phone"), "phone", s.phone),
    fixed(short(s.glassesName ?? "Glasses"), "glasses", s.glasses),
  ];
  if (s.ring) out.push(fixed("Ring", "ring", s.ring));
  for (const d of s.devices) {
    const kind = (
      ["ring", "audio", "watch", "phone"].includes(d.kind) ? d.kind : "other"
    ) as Kind;
    out.push({
      name: short(d.name),
      kind,
      percent: d.percent,
      charging: false,
    });
  }
  return out.slice(0, max);
}

/** "Mostafa's Buds3" → "Buds3". The width is fitted when drawn ([fitName]). */
export function shortName(name: string): string {
  return name.replace(/^.*?['’]s\s+/, "").trim();
}

/** A name under a gauge: a smaller font first (down to 12 px), then cut with "…" until it fits [maxW]. */
export function fitName(
  name: string,
  maxW: number,
  px: number,
  measure: (text: string, px: number) => number,
): { text: string; px: number } {
  while (px > 12 && measure(name, px) > maxW) px--;
  let text = name;
  while (text.length > 1 && measure(text, px) > maxW)
    text = text.replace(/…$/, "").slice(0, -1).trimEnd() + "…";
  return { text, px };
}
