import { describe, expect, it } from "vitest";
import { phoneHtml } from "./phone";
import { ERRORS } from "./screen";

const ok = { tvName: "Bedroom TV 2", last: { key: "volup", ok: true }, error: null };

describe("phoneHtml", () => {
  it("shows the connected TV and the last key", () => {
    const h = phoneHtml(ok);
    expect(h).toContain("Connected to Bedroom TV 2");
    expect(h).toContain("Vol +");
    expect(h).not.toContain('class="todo"');
  });

  it("turns each glasses error into a full instruction", () => {
    expect(phoneHtml({ ...ok, error: ERRORS.not_paired })).toContain("type the code your TV shows");
    expect(phoneHtml({ ...ok, error: ERRORS.bridge_down })).toContain("Open AIO Bridge on your phone");
    expect(phoneHtml({ ...ok, error: ERRORS.tv_unreachable })).toContain("same Wi-Fi");
    expect(phoneHtml({ ...ok, error: ERRORS.not_paired })).toContain('class="todo"');
  });

  it("doesn't claim a connection before the first status", () => {
    const h = phoneHtml({ tvName: null, last: null, error: null });
    expect(h).toContain("Looking for your TV");
    expect(h).not.toContain("Connected");
  });

  it("says when the user disconnected", () => {
    expect(phoneHtml({ ...ok, disconnected: true })).toContain("Disconnected");
  });

  it("lists the gestures for all four modes", () => {
    const h = phoneHtml(ok);
    for (const m of ["Left / right", "Up / down", "Volume", "Buttons"]) expect(h).toContain(m);
  });

  it("escapes the TV name", () => {
    expect(phoneHtml({ ...ok, tvName: "<b>x</b>" })).not.toContain("<b>x");
  });
});
