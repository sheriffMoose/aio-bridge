import { afterEach, describe, expect, it, vi } from "vitest";
import { KeyClient } from "./client";
import { BRIDGE } from "./bridge";

const reply = (status: number, body?: object) => new Response(body ? JSON.stringify(body) : null, { status });

describe("KeyClient", () => {
  afterEach(() => vi.useRealTimers());

  it("sends keys sequentially", async () => {
    const log: string[] = [];
    let inFlight = 0;
    const delays = [50, 10, 30, 0, 20];
    let n = 0;
    const fetchFn = vi.fn(async (url: string, _init?: RequestInit) => {
      inFlight++;
      expect(inFlight).toBe(1);
      log.push(url.split("/").pop()!);
      await new Promise((r) => setTimeout(r, delays[n++]));
      inFlight--;
      return reply(204);
    });
    const c = new KeyClient(fetchFn);
    const keys = ["up", "down", "left", "right", "ok"];
    const results = await Promise.all(keys.map((k) => c.send(k)));
    expect(results).toEqual(Array(5).fill("ok"));
    expect(log).toEqual(keys);
    expect(fetchFn).toHaveBeenCalledTimes(5);
    expect(fetchFn.mock.calls[0][0]).toBe(`${BRIDGE}/tv/key/up`);
    expect(fetchFn.mock.calls[0][1]?.method).toBe("POST");
  });

  it.each([
    [reply(404, { error: "unknown_key" }), "unknown_key"],
    [reply(503, { error: "not_paired" }), "not_paired"],
    [reply(503, { error: "tv_unreachable" }), "tv_unreachable"],
  ])("maps error bodies", async (res, expected) => {
    expect(await new KeyClient(async () => res).send("ok")).toBe(expected);
  });

  it("a rejected fetch is bridge_down", async () => {
    expect(await new KeyClient(() => Promise.reject(new TypeError("refused"))).send("ok")).toBe(
      "bridge_down",
    );
  });

  it("health timeout: a fetch that never answers is bridge_down after 2000 ms", async () => {
    vi.useFakeTimers();
    const fetchFn = (_: string, init?: RequestInit) =>
      new Promise<Response>((_, reject) =>
        init?.signal?.addEventListener("abort", () => reject(new Error("aborted"))),
      );
    const c = new KeyClient(fetchFn);
    let result: string | undefined;
    c.send("ok").then((r) => (result = r));
    await vi.advanceTimersByTimeAsync(1999);
    expect(result).toBeUndefined();
    await vi.advanceTimersByTimeAsync(1);
    expect(result).toBe("bridge_down");
  });

  it("keeps going after a failure", async () => {
    let first = true;
    const c = new KeyClient(async () => {
      if (first) {
        first = false;
        throw new Error("down");
      }
      return reply(204);
    });
    expect(await c.send("up")).toBe("bridge_down");
    expect(await c.send("up")).toBe("ok");
  });
});
