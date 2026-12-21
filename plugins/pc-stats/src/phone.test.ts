// @vitest-environment jsdom
import { describe, expect, it } from "vitest";
import { DEFAULT_LAYOUT } from "./layout";
import { phoneHtml, readEditor } from "./phone";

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
