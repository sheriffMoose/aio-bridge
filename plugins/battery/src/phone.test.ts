import { describe, expect, it } from "vitest";
import { phoneHtml } from "./phone";

const IDLE = "Double tap to exit";
const state = {
  phone: { percent: 80, charging: true },
  glasses: { percent: 12, charging: false },
  devices: [
    { name: "Even R1", kind: "ring", percent: 95 },
    { name: "Mostafa's Buds3", kind: "audio", percent: 60 },
    { name: "Galaxy Watch7", kind: "watch", percent: 40 },
  ],
};

describe("phoneHtml", () => {
  it("shows every device, not just the glasses' four", () => {
    const h = phoneHtml(state, IDLE, IDLE);
    for (const n of ["Phone", "Glasses", "Even R1", "Buds3", "Galaxy Watch7"])
      expect(h).toContain(n);
  });

  it("says it's live when nothing needs doing", () => {
    const h = phoneHtml(state, IDLE, IDLE);
    expect(h).toContain("Live on your glasses");
    expect(h).not.toContain('class="todo"');
  });

  it("leads with what to do when something is missing", () => {
    const h = phoneHtml({ devices: [] }, "Open AIO Bridge on your phone", IDLE);
    expect(h).toContain('class="todo"');
    expect(h).toContain("Open AIO Bridge on your phone");
    expect(h).not.toContain("Live on your glasses");
  });

  it("marks charging and low levels, and an unknown level has no arc", () => {
    const h = phoneHtml(state, IDLE, IDLE);
    expect(h).toContain("Charging");
    expect(h).toContain('class="low"'); // glasses at 12%
    const unknown = phoneHtml({ devices: [] }, IDLE, IDLE);
    expect(unknown).toContain("–");
    expect(unknown).not.toContain('class="level"');
  });

  it("escapes Bluetooth names", () => {
    const h = phoneHtml(
      { devices: [{ name: "<img src=x>", kind: "audio", percent: 5 }] },
      IDLE,
      IDLE,
    );
    expect(h).not.toContain("<img");
  });
});
