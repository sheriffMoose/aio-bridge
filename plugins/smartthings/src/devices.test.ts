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
  it("shows the name and the state", () => {
    expect(tileText(d("a", { label: "MO Outlet", on: true }))).toBe(
      "MO Outlet\n\n● On",
    );
    expect(tileText(d("a", { label: "MO Outlet", on: false }))).toBe(
      "MO Outlet\n\n○ Off",
    );
    expect(tileText(d("a", { on: null }))).toBe("A\n\n?");
  });
  it("shows offline, busy and failed", () => {
    expect(tileText(d("a", { online: false }))).toBe("A\n\noffline");
    expect(tileText(d("a"), "busy")).toBe("A\n\n…");
    expect(tileText(d("a"), "failed")).toBe("A\n\nfailed");
  });
  it("cuts long names", () => {
    expect(tileText(d("a", { label: "x".repeat(60) })).split("\n")[0]).toBe(
      "x".repeat(39) + "…",
    );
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
  const l42 = GRID;
  it("lays out tiles on the 576x288 screen", () => {
    expect(perPage(l42)).toBe(8);
    expect(tileRect(0, l42)).toEqual({ x: 2, y: 2, w: 140, h: 140 });
    expect(tileRect(3, l42)).toEqual({ x: 434, y: 2, w: 140, h: 140 });
    expect(tileRect(4, l42)).toEqual({ x: 2, y: 146, w: 140, h: 140 });
    expect(tileRect(15, l42)).toEqual(tileRect(7, l42)); // the next page reuses the same spots
    expect(tileRect(1, { cols: 2, rows: 3 })).toEqual({
      x: 290,
      y: 2,
      w: 284,
      h: 92,
    });
    expect(tileRect(0, { cols: 1, rows: 1 })).toEqual({
      x: 2,
      y: 2,
      w: 572,
      h: 284,
    });
  });
  it("pages by the tiles per page", () => {
    expect(pageOf(7, l42)).toBe(0);
    expect(pageOf(8, l42)).toBe(1);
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
