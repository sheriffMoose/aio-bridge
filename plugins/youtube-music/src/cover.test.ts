import { afterEach, describe, expect, it, vi } from "vitest";
import { coverOrBlack, coverPng } from "./cover";

afterEach(() => vi.unstubAllGlobals());

describe("coverPng", () => {
  it("is a 100 x 100 PNG", async () => {
    // Node has no canvas or image decoder: stand in for both.
    const data = new Uint8ClampedArray(100 * 100 * 4).fill(200);
    const g = { drawImage: vi.fn(), getImageData: () => ({ data }) };
    vi.stubGlobal("createImageBitmap", async () => ({ close() {} }));
    vi.stubGlobal("document", {
      createElement: () => ({ getContext: () => g }),
    });
    const png = await coverPng(new Uint8Array([1, 2, 3]));
    expect(png.slice(0, 4)).toEqual([137, 80, 78, 71]);
    const v = new DataView(new Uint8Array(png).buffer);
    expect([v.getUint32(16), v.getUint32(20)]).toEqual([100, 100]);
    expect(g.drawImage).toHaveBeenCalled();
  });
});

describe("coverOrBlack", () => {
  const black = async () => [0];
  it("artFailureSendsBlack", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    const fail = async () => {
      throw new Error("timeout");
    };
    expect(await coverOrBlack(fail, black)).toEqual([0]);
  });
  it("passes the cover, and stale (null), through", async () => {
    expect(await coverOrBlack(async () => [1], black)).toEqual([1]);
    expect(await coverOrBlack(async () => null, black)).toBeNull();
  });
});
