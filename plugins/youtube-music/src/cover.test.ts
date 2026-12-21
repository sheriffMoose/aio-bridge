import { afterEach, describe, expect, it, vi } from "vitest";
import { coverPng } from "./cover";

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
