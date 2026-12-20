import { describe, expect, it } from "vitest";
import { fitName, gauges, shortName } from "./gauges";

describe("gauges", () => {
  it("puts phone, glasses and ring first, then Bluetooth devices, at most four", () => {
    const g = gauges({
      phone: { percent: 80, charging: true },
      glasses: { percent: 50, charging: false },
      ring: { percent: 30, charging: false },
      devices: [
        { name: "Mostafa's Buds3", kind: "audio", percent: 60 },
        { name: "Galaxy Watch7", kind: "watch", percent: 40 },
      ],
    });
    expect(g.map((x) => [x.name, x.kind, x.percent])).toEqual([
      ["Phone", "phone", 80],
      ["Glasses", "glasses", 50],
      ["Ring", "ring", 30],
      ["Buds3", "audio", 60],
    ]);
    expect(g[0].charging).toBe(true);
  });

  it("keeps phone and glasses slots while their level is unknown, drops an unknown ring", () => {
    const g = gauges({ devices: [] });
    expect(g.map((x) => [x.name, x.percent])).toEqual([
      ["Phone", null],
      ["Glasses", null],
    ]);
  });
});

describe("shortName", () => {
  it("drops the owner's name and keeps it short", () => {
    expect(shortName("Mostafa's Buds3")).toBe("Buds3");
    expect(shortName("Mostafa’s Galaxy Watch7 (4AB2)")).toBe(
      "Galaxy Watch7 (4AB2)",
    ); // draw.ts fits it by width
    expect(shortName("Pixel Buds")).toBe("Pixel Buds");
  });
  it("uses the phone's and glasses' own names when known", () => {
    const g = gauges({
      phoneName: "Mostafa's Z Fold7",
      glassesName: "Even G2",
      devices: [],
    });
    expect(g.map((x) => x.name)).toEqual(["Z Fold7", "Even G2"]);
  });
});

describe("fitName", () => {
  const measure = (t: string, px: number) => t.length * px * 0.5; // a monospace stand-in for measureText

  it("keeps the font when the name fits", () => {
    expect(fitName("Even R1", 100, 20, measure)).toEqual({
      text: "Even R1",
      px: 20,
    });
  });

  it("shrinks the font before cutting", () => {
    expect(fitName("Galaxy Z Fold7", 120, 20, measure)).toEqual({
      text: "Galaxy Z Fold7",
      px: 17,
    });
  });

  it("cuts with an ellipsis only at the smallest font", () => {
    const r = fitName("Galaxy Watch7 (4AB2)", 80, 20, measure);
    expect(r.px).toBe(12);
    expect(r.text.endsWith("…")).toBe(true);
    expect(measure(r.text, r.px)).toBeLessThanOrEqual(80);
  });
});
