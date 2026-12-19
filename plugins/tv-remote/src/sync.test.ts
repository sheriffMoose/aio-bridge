import { describe, expect, it, vi } from "vitest";
import { imageCache } from "./sync";

const data = () => Promise.resolve([1, 2, 3]);

describe("imageCache", () => {
  it("skips a picture the glasses already show", async () => {
    const send = vi.fn().mockResolvedValue(true);
    const sendIfChanged = imageCache(send);
    expect(await sendIfChanged("pad", "a", data)).toBe(true);
    expect(await sendIfChanged("pad", "a", data)).toBe(true);
    expect(send).toHaveBeenCalledTimes(1);
  });

  it("retries a picture whose send failed", async () => {
    const send = vi.fn().mockResolvedValueOnce(false).mockResolvedValue(true);
    const sendIfChanged = imageCache(send);
    expect(await sendIfChanged("pad", "a", data)).toBe(false);
    expect(await sendIfChanged("pad", "a", data)).toBe(true);
    expect(send).toHaveBeenCalledTimes(2);
  });

  it("treats a thrown send as failed and forgets what was shown", async () => {
    const send = vi
      .fn()
      .mockResolvedValueOnce(true)
      .mockRejectedValueOnce(new Error("busy"))
      .mockResolvedValue(true);
    const sendIfChanged = imageCache(send);
    await sendIfChanged("pad", "a", data);
    expect(await sendIfChanged("pad", "b", data)).toBe(false);
    // the glasses may show a half-sent "b": going back to "a" must send again
    expect(await sendIfChanged("pad", "a", data)).toBe(true);
    expect(send).toHaveBeenCalledTimes(3);
  });
});
