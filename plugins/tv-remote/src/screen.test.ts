import { describe, expect, it } from "vitest";
import { ERRORS, hints, render } from "./screen";

describe("render", () => {
  it("connected with a last key", () => {
    expect(render({ tvName: "Bedroom TV 2", last: { key: "right", ok: true }, error: null })).toEqual({
      header: "Bedroom TV 2  ●",
      status: "Right  ✓",
    });
  });

  it("before any key", () => {
    expect(render({ tvName: "TV", last: null, error: null }).status).toBe("Ready");
  });

  it("failed key", () => {
    expect(render({ tvName: "TV", last: { key: "ok", ok: false }, error: null }).status).toBe("OK  ✗");
  });

  it("disconnected on purpose: says so and empties the dot", () => {
    expect(render({ tvName: "TV", last: { key: "ok", ok: true }, error: null, disconnected: true })).toEqual({
      header: "TV  ○",
      status: "Disconnected",
    });
  });

  it.each(["Open AIO Bridge", "Pair TV in AIO Bridge", "TV offline"])(
    "error %s replaces the status and empties the dot",
    (error) => {
      const r = render({ tvName: null, last: { key: "ok", ok: true }, error });
      expect(r.header).toBe("No TV  ○");
      expect(r.status).toBe(error);
    },
  );

  it.each(Object.values(ERRORS))("%s fits one status line", (error) => {
    // the status card fits about 25 characters before it wraps
    expect(render({ tvName: "TV", last: null, error }).status.length).toBeLessThanOrEqual(25);
  });
});

describe("pairing messages", () => {
  it("tell the user what to do on the phone", () => {
    expect(ERRORS.allow).toBe("Tap Allow on your phone");
    expect(ERRORS.denied).toBe("Not allowed · tap to ask");
  });
});

describe("hints", () => {
  it("second line names only gestures that exist", () => {
    expect(hints("horizontal").split("\n")[1]).toBe("2×tap Exit");
    expect(hints("volume").split("\n")[0]).toContain("tap Mute");
  });
});
