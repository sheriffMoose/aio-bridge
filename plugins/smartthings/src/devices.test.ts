import { imageOf, imageRects } from "./draw";
import { getTextWidth } from "@evenrealities/pretext";
import { describe, expect, it } from "vitest";
import {
  GRID,
  MAX_FAVORITES,
  favorites,
  move,
  pageOf,
  parseFavorites,
  perPage,
  step,
  tileRect,
  tileText,
  centre,
  iconCentre,
  iconOf,
  INSET,
  LAYOUTS,
  iconSize,
  linesOf,
  parseLayout,
  AREA_H,
  toggleFavorite,
  type Device,
} from "./devices";

const d = (id: string, over: Partial<Device> = {}): Device => ({
  id,
  label: id.toUpperCase(),
  room: "Office",
  on: false,
  online: true,
  ...over,
});

describe("parseFavorites", () => {
  it("reads a JSON array of ids", () => {
    expect(parseFavorites('["a","b"]')).toEqual(["a", "b"]);
  });
  it("treats junk as no favorites", () => {
    expect(parseFavorites(null)).toEqual([]);
    expect(parseFavorites("{")).toEqual([]);
    expect(parseFavorites('{"a":1}')).toEqual([]);
    expect(parseFavorites("[1,null]")).toEqual([]);
  });
  it("keeps at most 20, without duplicates", () => {
    const ids = Array.from({ length: 25 }, (_, i) => `d${i}`);
    expect(parseFavorites(JSON.stringify(ids))).toHaveLength(MAX_FAVORITES);
    expect(parseFavorites('["a","a","b"]')).toEqual(["a", "b"]);
  });
});

describe("favorites", () => {
  it("keeps the picked order", () => {
    expect(
      favorites([d("a"), d("b"), d("c")], ["c", "a"]).map((x) => x.id),
    ).toEqual(["c", "a"]);
  });
  it("drops unknown ids", () => {
    expect(favorites([d("a")], ["gone", "a"]).map((x) => x.id)).toEqual(["a"]);
  });
});

describe("tileText", () => {
  it("puts the status on the last line of a taller tile", () => {
    const t = lines(tileText(d("a"), "failed", W, false, 8));
    expect(t).toHaveLength(8);
    expect(t[7]).toBe("failed");
  });
  const W = 178; // a 3 x 2 tile's inner width
  const lines = (s: string) => s.split("\n").map((l) => l.trim());
  it("shows the name, room for the icon, and no word when all is well", () => {
    expect(
      lines(tileText(d("a", { label: "MO Outlet", on: true }), undefined, W)),
    ).toEqual(["MO Outlet", "", "", ""]);
    expect(lines(tileText(d("a", { on: false }), undefined, W))[3]).toBe("");
  });
  it("underlines the selected tile when it has no status word", () => {
    expect(lines(tileText(d("a", { on: true }), undefined, W, true))[3]).toBe(
      "━━━━━",
    );
    expect(lines(tileText(d("a"), "busy", W, true))[3]).toBe("…");
  });
  it("puts the selected tile's name in brackets", () => {
    expect(
      lines(tileText(d("a", { label: "MO Outlet" }), undefined, W, true))[0],
    ).toBe("【 MO Outlet 】");
  });
  it("shows unknown, offline, busy and failed as words", () => {
    expect(lines(tileText(d("a", { on: null }), undefined, W))[3]).toBe("?");
    expect(lines(tileText(d("a", { online: false }), undefined, W))[3]).toBe(
      "offline",
    );
    expect(lines(tileText(d("a"), "busy", W))[3]).toBe("…");
    expect(lines(tileText(d("a"), "failed", W))[3]).toBe("failed");
  });
  it("centres each line with leading spaces", () => {
    const [name] = tileText(d("a", { label: "MO Outlet" }), undefined, W).split(
      "\n",
    );
    expect(name.length - name.trimStart().length).toBe(
      Math.round((W - getTextWidth("MO Outlet")) / 2 / getTextWidth(" ")),
    );
    expect(centre("x".repeat(80), W)).toBe("x".repeat(80)); // too wide: no spaces
  });
  it("cuts long names to one line, brackets included", () => {
    const name = lines(
      tileText(d("a", { label: "x".repeat(60) }), undefined, W, true),
    )[0];
    expect(name.endsWith("... 】")).toBe(true);
    expect(getTextWidth(name)).toBeLessThanOrEqual(W);
  });
  it("picks the icon from the state", () => {
    expect(iconOf(d("a", { on: true }))).toBe("on");
    expect(iconOf(d("a", { on: false }))).toBe("off");
    expect(iconOf(d("a", { on: null }))).toBe("off");
    expect(iconOf(d("a", { on: true, online: false }))).toBe("offline");
  });
});
describe("toggleFavorite / move", () => {
  it("adds at the end and removes", () => {
    expect(toggleFavorite(["a"], "b")).toEqual(["a", "b"]);
    expect(toggleFavorite(["a", "b"], "a")).toEqual(["b"]);
  });
  it("won't add past 20", () => {
    const ids = Array.from({ length: MAX_FAVORITES }, (_, i) => `d${i}`);
    expect(toggleFavorite(ids, "new")).toEqual(ids);
  });
  it("moves up and down, staying in bounds", () => {
    expect(move(["a", "b", "c"], "b", -1)).toEqual(["b", "a", "c"]);
    expect(move(["a", "b", "c"], "b", 1)).toEqual(["a", "c", "b"]);
    expect(move(["a", "b"], "a", -1)).toEqual(["a", "b"]);
    expect(move(["a", "b"], "b", 1)).toEqual(["a", "b"]);
  });
});

describe("grid", () => {
  const g = GRID;
  it("lays out 4-line tiles above the error bar, with the icon over the middle lines", () => {
    expect(perPage(g)).toBe(6);
    const h = 4 * 27 + 2 * INSET;
    expect(linesOf(g)).toBe(4);
    expect(tileRect(0, g)).toEqual({ x: 2, y: 1, w: 188, h });
    expect(tileRect(2, g)).toEqual({ x: 386, y: 1, w: 188, h });
    expect(tileRect(3, g)).toEqual({ x: 2, y: 123, w: 188, h });
    expect(iconCentre(0, g)).toEqual({ x: 96, y: 1 + INSET + 54 });
    expect(tileRect(5, g).y + h).toBeLessThanOrEqual(AREA_H); // the bar (y 245) never covers a tile
    expect(tileRect(11, g)).toEqual(tileRect(5, g)); // the next page reuses the same spots
  });
  it.each(LAYOUTS)(
    "keeps $cols x $rows tiles on screen, above the bar",
    (l) => {
      expect(perPage(l)).toBeLessThanOrEqual(6); // 8 text boxes: tiles + gesture box + bar
      for (let k = 0; k < perPage(l); k++) {
        const r = tileRect(k, l);
        expect(r.x).toBeGreaterThanOrEqual(0);
        expect(r.x + r.w).toBeLessThanOrEqual(576);
        expect(r.y).toBeGreaterThanOrEqual(0);
        expect(r.y + r.h).toBeLessThanOrEqual(AREA_H);
        expect(r.h).toBe(linesOf(l) * 27 + 2 * INSET); // text fills the tile: no scrollbar
      }
    },
  );
  it("reads a saved layout, falling back to 3 x 2", () => {
    expect(parseLayout("2x1")).toEqual({ cols: 2, rows: 1 });
    expect(parseLayout("9x9")).toBe(g);
    expect(parseLayout(null)).toBe(g);
  });
  it("pages by the tiles per page", () => {
    expect(pageOf(5, g)).toBe(0);
    expect(pageOf(6, g)).toBe(1);
    expect(pageOf(3, { cols: 1, rows: 3 })).toBe(1);
  });
  it("steps and wraps around", () => {
    expect(step(0, 3, 1)).toBe(1);
    expect(step(2, 3, 1)).toBe(0);
    expect(step(0, 3, -1)).toBe(2);
    expect(step(5, 3, 1)).toBe(0); // the list shrank under the cursor
    expect(step(0, 0, 1)).toBe(0);
  });
});

describe("imageRects", () => {
  it.each(LAYOUTS)(
    "$cols x $rows: every icon wholly inside one image, within the 20–288 x 20–144 limits",
    (l) => {
      const rects = imageRects(l);
      const ICON = iconSize(l);
      expect(rects.length).toBeLessThanOrEqual(4);
      for (const r of rects) {
        expect(r.w).toBeGreaterThanOrEqual(20);
        expect(r.w).toBeLessThanOrEqual(288);
        expect(r.h).toBeGreaterThanOrEqual(20);
        expect(r.h).toBeLessThanOrEqual(144);
      }
      for (let k = 0; k < perPage(l); k++) {
        const c = iconCentre(k, l);
        const r = tileRect(k, l);
        expect(c.y - ICON / 2).toBeGreaterThanOrEqual(r.y + INSET + 27); // under the name line
        expect(c.y + ICON / 2).toBeLessThanOrEqual(r.y + r.h - INSET - 27); // over the status line
        const inside = rects.filter(
          (r) =>
            c.x - ICON / 2 >= r.x &&
            c.x + ICON / 2 <= r.x + r.w &&
            c.y - ICON / 2 >= r.y &&
            c.y + ICON / 2 <= r.y + r.h,
        );
        expect(inside).toEqual([rects[imageOf(k, l)]]); // exactly one, the one imageOf names
      }
    },
  );
});
