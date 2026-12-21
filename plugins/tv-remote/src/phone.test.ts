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

describe("pairing on the phone page", () => {
  const unpaired = { tvName: null, last: null, error: ERRORS.not_paired };
  const view = {
    supported: true,
    tvs: [{ name: "Bedroom TV", host: "192.168.1.20" }],
    pending: null,
    busy: null,
    error: null,
  };

  it("lists the TVs found to pick from", () => {
    const h = phoneHtml(unpaired, view);
    expect(h).toContain("Pair your TV");
    expect(h).toContain('data-act="pick"');
    expect(h).toContain("Bedroom TV");
    expect(h).toContain('id="ip"');
  });

  it("asks for the code once the TV shows it", () => {
    const h = phoneHtml(unpaired, { ...view, pending: { host: "192.168.1.20", name: "Bedroom TV" } });
    expect(h).toContain('id="code"');
    expect(h).toContain("Bedroom TV");
    expect(h).not.toContain('data-act="pick"');
  });

  it("says it is searching, or that nothing was found", () => {
    expect(phoneHtml(unpaired, { ...view, tvs: null })).toContain("Looking for TVs");
    expect(phoneHtml(unpaired, { ...view, tvs: [] })).toContain("No TVs found");
  });

  it("shows errors in place", () => {
    expect(phoneHtml(unpaired, { ...view, error: "Wrong code. Type it again." })).toContain(
      "Wrong code. Type it again.",
    );
  });

  it("keeps the AIO Bridge instructions on an older AIO Bridge", () => {
    const h = phoneHtml(unpaired, { ...view, supported: false });
    expect(h).not.toContain('class="pair"');
    expect(h).toContain("type the code your TV shows");
  });

  it("offers to forget a paired TV", () => {
    expect(phoneHtml(ok, view)).toContain('data-act="forget"');
    expect(phoneHtml(ok, { ...view, supported: false })).not.toContain('data-act="forget"');
  });
});

describe("switching TVs (AIO Bridge 1.0.4+)", () => {
  const paired = [
    { name: "Living room", host: "192.168.1.40", active: true },
    { name: "Bedroom", host: "192.168.1.52", active: false },
  ];
  const view = {
    supported: true,
    tvs: [
      { name: "Bedroom", host: "192.168.1.52" },
      { name: "Office TV", host: "192.168.1.61" },
    ],
    pending: null,
    busy: null,
    error: null,
    paired,
  };
  const on = { tvName: "Living room", last: null, error: null };

  it("lists paired TVs with Connect and found TVs with Pair, while connected", () => {
    const h = phoneHtml(on, view);
    expect(h).toContain("Connected");
    expect(h).not.toContain("Connected to"); // the list already says which TV is connected
    expect(h).toContain('data-act="use" data-host="192.168.1.52"');
    expect(h).toContain('data-act="pick" data-host="192.168.1.61"');
    expect(h).not.toContain('data-act="pick" data-host="192.168.1.52"'); // already paired: Connect, not Pair
    expect(h.match(/data-act="forget"/g)).toHaveLength(2);
    expect(h).toContain('id="ip"');
  });

  it("asks for the code in place of the list while pairing", () => {
    const h = phoneHtml(on, { ...view, pending: { host: "192.168.1.61", name: "Office TV" } });
    expect(h).toContain('id="code"');
    expect(h).not.toContain('data-act="use"');
  });

  it("offers the other paired TVs once the active one is forgotten", () => {
    const h = phoneHtml(
      { tvName: null, last: null, error: ERRORS.not_paired },
      { ...view, paired: [{ ...paired[1] }] },
    );
    expect(h).toContain("Connect one of your TVs below");
    expect(h.match(/<h2>TVs<\/h2>/g)).toHaveLength(1);
  });
});
