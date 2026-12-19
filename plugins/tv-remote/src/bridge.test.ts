import { afterEach, describe, expect, it, vi } from "vitest";
import { BRIDGE, health, tvAction } from "./bridge";

const json = (body: unknown) => Promise.resolve(new Response(JSON.stringify(body), { status: 200 }));

describe("health", () => {
  afterEach(() => vi.useRealTimers());

  it("returns ok and modules from the bridge", async () => {
    const fetchFn = vi.fn(() => json({ ok: true, version: "0.1.0", modules: ["tv"] }));
    expect(await health(fetchFn)).toEqual({ ok: true, modules: ["tv"] });
    expect(fetchFn).toHaveBeenCalledWith(`${BRIDGE}/health`, expect.anything());
  });

  it("returns null when the request fails", async () => {
    expect(await health(() => Promise.reject(new TypeError("refused")))).toBeNull();
  });

  it("returns null after 2000 ms when the bridge never answers", async () => {
    vi.useFakeTimers();
    const never = (_: string, init?: RequestInit) =>
      new Promise<Response>((_, reject) =>
        init?.signal?.addEventListener("abort", () => reject(new Error("aborted"))),
      );
    const p = health(never);
    await vi.advanceTimersByTimeAsync(2000);
    expect(await p).toBeNull();
  });
});

describe("tvAction", () => {
  it.each(["connect", "disconnect"] as const)("POSTs /tv/%s and reports 204 as success", async (action) => {
    const fetchFn = vi.fn(() => Promise.resolve(new Response(null, { status: 204 })));
    expect(await tvAction(action, fetchFn)).toBe(true);
    expect(fetchFn).toHaveBeenCalledWith(
      `${BRIDGE}/tv/${action}`,
      expect.objectContaining({ method: "POST" }),
    );
  });

  it("is false when the bridge is down", async () => {
    expect(await tvAction("connect", () => Promise.reject(new TypeError("refused")))).toBe(false);
  });
});
