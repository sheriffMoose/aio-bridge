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
export function gauges(s: {
  phoneName?: string;
  glassesName?: string;
  phone?: Level;
  glasses?: Level;
  ring?: Level;
  devices: Gadget[];
}): Gauge[] {
  const fixed = (name: string, kind: Kind, l?: Level): Gauge => ({
    name,
    kind,
    percent: l?.percent ?? null,
    charging: l?.charging ?? false,
  });
  const out = [
    fixed(shortName(s.phoneName ?? "Phone"), "phone", s.phone),
    fixed(shortName(s.glassesName ?? "Glasses"), "glasses", s.glasses),
  ];
  if (s.ring) out.push(fixed("Ring", "ring", s.ring));
  for (const d of s.devices) {
    const kind = (
      ["ring", "audio", "watch", "phone"].includes(d.kind) ? d.kind : "other"
    ) as Kind;
    out.push({
      name: shortName(d.name),
      kind,
      percent: d.percent,
      charging: false,
    });
  }
  return out.slice(0, MAX);
}

/** "Mostafa's Buds3" → "Buds3"; anything past 11 characters is cut, to fit under a gauge. */
export function shortName(name: string): string {
  const n = name.replace(/^.*?['’]s\s+/, "").trim();
  return n.length > 11 ? n.slice(0, 11) + "…" : n;
}
