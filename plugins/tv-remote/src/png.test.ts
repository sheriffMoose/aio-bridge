import { crc32, inflateSync } from "node:zlib";
import { describe, expect, it } from "vitest";
import { greyPng } from "./png";

describe("greyPng", () => {
  it("is a valid 8-bit greyscale PNG holding the pixels", async () => {
    const px = new Uint8Array([0, 17, 255, 34, 51, 68]);
    const png = await greyPng(px, 3, 2);
    expect([...png.subarray(0, 8)]).toEqual([137, 80, 78, 71, 13, 10, 26, 10]);
    const v = new DataView(png.buffer);
    expect([v.getUint32(16), v.getUint32(20), png[24], png[25]]).toEqual([3, 2, 8, 0]);
    // chunk CRC covers type + data
    expect(v.getUint32(29)).toBe(crc32(png.subarray(12, 29)));
    const idatLen = v.getUint32(33);
    const raw = inflateSync(png.subarray(41, 41 + idatLen));
    expect([...raw]).toEqual([0, 0, 17, 255, 0, 34, 51, 68]);
  });
});
