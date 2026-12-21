import { describe, expect, it } from "vitest";
import { GRID, type Device } from "./devices";
import { phoneHtml } from "./phone";

const all: Device[] = [
  { id: "a", label: "Lamp", room: "Office", on: true, online: true },
  { id: "b", label: "Fan", room: "Den", on: false, online: false },
  { id: "c", label: "<b>Hack</b>", room: "Den & Co", on: null, online: true },
];

describe("phoneHtml", () => {
  it("lists every device grouped by room, with a star each", () => {
    const html = phoneHtml(all, [], "Live", GRID);
    expect(html.indexOf("Den &amp; Co")).toBeLessThan(html.indexOf("Office"));
    expect(html).toContain('data-star="a"');
    expect(html).toContain('data-star="b"');
    expect(html).toContain("Pick up to 20");
  });
  it("shows picked devices in order with move and remove buttons", () => {
    const html = phoneHtml(all, ["b", "a"], "Live", GRID);
    const picked = html.slice(
      html.indexOf('class="card picked"'),
      html.indexOf("</ol>"),
    );
    expect(picked.indexOf("Fan")).toBeLessThan(picked.indexOf("Lamp"));
    expect(picked).toContain('data-up="a"');
    expect(picked).toContain('data-down="b"');
    expect(picked).toContain('data-star="a"');
    expect(html).toContain('aria-pressed="true"');
  });
  it("escapes names", () => {
    const html = phoneHtml(all, ["c"], "Live", GRID);
    expect(html).not.toContain("<b>Hack</b>");
    expect(html).toContain("&lt;b&gt;Hack&lt;/b&gt;");
  });
  it("shows the status line", () => {
    expect(
      phoneHtml([], [], "Sign in to SmartThings in AIO Bridge", GRID),
    ).toContain('<p class="status">Sign in to SmartThings in AIO Bridge</p>');
  });
  it("uses Material Symbols SVGs, not text glyphs, for icons", () => {
    const html = phoneHtml(all, ["a", "b"], "Live", GRID);
    expect(html).not.toMatch(/[★☆↑↓●○]/);
    expect(html).toContain('viewBox="0 -960 960 960"');
  });
  it("disables moving the first up and the last down", () => {
    const html = phoneHtml(all, ["a", "b"], "Live", GRID);
    expect(html).toMatch(/data-up="a"[^>]* disabled/);
    expect(html).toMatch(/data-down="b"[^>]* disabled/);
    expect(html).not.toMatch(/data-down="a"[^>]* disabled/);
  });
  it("offers the 4 layouts with the current one pressed", () => {
    const html = phoneHtml(all, [], "Live", { cols: 2, rows: 1 });
    expect(html.match(/data-layout=/g)).toHaveLength(4);
    expect(html).toContain('data-layout="2x1" aria-pressed="true"');
    expect(html).toContain('data-layout="3x2" aria-pressed="false"');
  });
  it("labels offline in words, not only red", () => {
    expect(phoneHtml(all, [], "Live", GRID)).toContain(
      '<span class="sub off">Offline</span>',
    );
  });
});
