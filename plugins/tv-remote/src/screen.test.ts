import { describe, expect, it } from "vitest";
import { render } from "./screen";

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

  it.each(["Bridge not running – open AIO Bridge", "Pair your TV in AIO Bridge", "TV offline"])(
    "error %s replaces the status and empties the dot",
    (error) => {
      const r = render({ tvName: null, last: { key: "ok", ok: true }, error });
      expect(r.header).toBe("No TV  ○");
      expect(r.status).toBe(error);
    },
  );
});
