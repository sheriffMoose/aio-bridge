// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { DEFAULT_LAYOUT } from "./layout";
import {
  cleanHost,
  phoneHtml,
  readEditor,
  readPing,
  readRefresh,
  REFRESHES,
  seconds,
} from "./phone";

const editor = (html: string) => {
  const root = document.createElement("main");
  root.innerHTML = html;
  return root;
};
const pick = (root: HTMLElement, sel: string, value: string) => {
  root.querySelector<HTMLSelectElement>(sel)!.value = value;
};

describe("phoneHtml", () => {
  it("has a select per cell of the default 3x4 grid", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, "Live on your glasses"));
    expect(root.querySelectorAll("select.cell")).toHaveLength(12);
    expect(root.textContent).toContain("Live on your glasses");
  });

  it("disables a metric already picked in another cell", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, ""));
    const second = root.querySelectorAll("select.cell")[1];
    const cpu = second.querySelector<HTMLOptionElement>(
      'option[value="cpu_pct"]',
    )!;
    const own = second.querySelector<HTMLOptionElement>(
      'option[value="cpu_temp"]',
    )!;
    expect(cpu.disabled).toBe(true);
    expect(own.disabled).toBe(false);
    expect(own.selected).toBe(true);
  });

  it("escapes the status line", () => {
    expect(phoneHtml(DEFAULT_LAYOUT, "<b>")).toContain("&#60;b&#62;");
  });
});

describe("readEditor", () => {
  it("reads cols 2 x rows 1, keeping the first cells in reading order", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, ""));
    pick(root, "#cols", "2");
    pick(root, "#rows", "1");
    expect(readEditor(root)).toEqual({
      cols: 2,
      rows: 1,
      cells: ["cpu_pct", "cpu_temp"],
    });
  });

  it("reads empty cells as null and grows with empty cells", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, ""));
    pick(root, "select.cell", "");
    pick(root, "#cols", "4");
    const l = readEditor(root);
    expect(l.cells).toHaveLength(16);
    expect(l.cells[0]).toBeNull();
    expect(l.cells.slice(12)).toEqual([null, null, null, null]);
  });
});

describe("cleanHost", () => {
  it("keeps a host or IPv4, lowercased and trimmed", () => {
    expect(cleanHost("  WWW.Google.com ")).toBe("www.google.com");
    expect(cleanHost("1.1.1.1")).toBe("1.1.1.1");
  });
  it("reduces a URL or host:port to the host", () => {
    expect(cleanHost("https://Example.com:8443/path?q=1")).toBe("example.com");
    expect(cleanHost("example.com/path")).toBe("example.com");
    expect(cleanHost("example.com:80")).toBe("example.com");
  });
  it("rejects junk and empty", () => {
    expect(cleanHost("")).toBeNull();
    expect(cleanHost("a b")).toBeNull();
    expect(cleanHost("x;calc")).toBeNull();
    expect(cleanHost("-t")).toBeNull();
    expect(cleanHost("http://")).toBeNull();
    expect(cleanHost("a".repeat(254))).toBeNull();
  });
});

describe("ping server", () => {
  it("defaults to Google with no custom input", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, ""));
    expect(root.querySelector<HTMLSelectElement>("#ping")!.value).toBe(
      "www.google.com",
    );
    expect(root.querySelector("#ping-custom")).toBeNull();
    expect(readPing(root)).toEqual({
      custom: false,
      host: "www.google.com",
      error: false,
      typed: "",
    });
  });

  it("shows a saved custom host in the custom input", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, "", "example.com"));
    expect(root.querySelector<HTMLSelectElement>("#ping")!.value).toBe(
      "custom",
    );
    expect(root.querySelector<HTMLInputElement>("#ping-custom")!.value).toBe(
      "example.com",
    );
  });

  it("reads a typed URL as its host, keeps the old one on junk", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, "", "www.google.com", true));
    const input = root.querySelector<HTMLInputElement>("#ping-custom")!;
    expect(readPing(root)).toEqual({
      custom: true,
      host: null,
      error: false,
      typed: "",
    });
    input.value = "https://status.example.com/x";
    expect(readPing(root).host).toBe("status.example.com");
    input.value = "not a host";
    expect(readPing(root)).toEqual({
      custom: true,
      host: null,
      error: true,
      typed: "not a host",
    });
  });

  it("keeps invalid typed text in the input", () => {
    const html = phoneHtml(
      DEFAULT_LAYOUT,
      "",
      "1.1.1.1",
      true,
      true,
      "bad host",
    );
    const root = editor(html);
    expect(root.querySelector<HTMLInputElement>("#ping-custom")!.value).toBe(
      "bad host",
    );
    expect(root.querySelector(".error")).not.toBeNull();
  });

  it("a typed preset host picks the preset", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, "", "example.com"));
    root.querySelector<HTMLInputElement>("#ping-custom")!.value = "1.1.1.1";
    const r = readPing(root);
    expect(r).toEqual({
      custom: false,
      host: "1.1.1.1",
      error: false,
      typed: "",
    });
    const again = editor(phoneHtml(DEFAULT_LAYOUT, "", r.host!, r.custom));
    expect(again.querySelector<HTMLSelectElement>("#ping")!.value).toBe(
      "1.1.1.1",
    );
    expect(again.querySelector("#ping-custom")).toBeNull();
  });

  it("shows the error line", () => {
    const html = phoneHtml(DEFAULT_LAYOUT, "", "www.google.com", true, true);
    expect(editor(html).querySelector(".error")).not.toBeNull();
  });
});

describe("refresh rates", () => {
  const value = (root: HTMLElement, id: string) =>
    root.querySelector<HTMLSelectElement>(`#${id}`)!.value;

  it("defaults to 1 s on the glasses and 1 min for the widget", () => {
    const root = editor(phoneHtml(DEFAULT_LAYOUT, ""));
    expect(value(root, "refresh")).toBe("1");
    expect(value(root, "widget-refresh")).toBe("60");
    expect(readRefresh(root)).toEqual({ refresh: 1, widgetRefresh: 60 });
    expect(root.textContent).toContain("about once a minute");
  });

  it("shows and reads the chosen rates", () => {
    const html = phoneHtml(DEFAULT_LAYOUT, "", undefined, false, false, "", 5);
    const root = editor(html);
    expect(value(root, "refresh")).toBe("5");
    pick(root, "#widget-refresh", "300");
    expect(readRefresh(root)).toEqual({ refresh: 5, widgetRefresh: 300 });
  });

  it("falls back on a stored value that isn't offered", () => {
    expect(seconds("2", REFRESHES, 1)).toBe(2);
    expect(seconds("3", REFRESHES, 1)).toBe(1);
    expect(seconds(null, REFRESHES, 1)).toBe(1);
    expect(seconds("", REFRESHES, 1)).toBe(1);
  });
});
