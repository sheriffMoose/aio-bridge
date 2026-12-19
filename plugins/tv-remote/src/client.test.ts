import { describe, expect, it, vi } from "vitest";
import { AioRpcError, BRIDGE_DOWN } from "../../aio-client/aio-client";
import { KeyClient } from "./client";

const fail = (code: number) => Promise.reject(new AioRpcError(code, "x"));

describe("KeyClient", () => {
  it("sends keys sequentially as tv.key", async () => {
    const log: string[] = [];
    let inFlight = 0;
    const delays = [50, 10, 30, 0, 20];
    let n = 0;
    const call = vi.fn(async (method: string, params?: object) => {
      inFlight++;
      expect(inFlight).toBe(1);
      expect(method).toBe("tv.key");
      log.push((params as { key: string }).key);
      await new Promise((r) => setTimeout(r, delays[n++]));
      inFlight--;
      return null;
    });
    const c = new KeyClient(call);
    const keys = ["up", "down", "left", "right", "ok"];
    expect(await Promise.all(keys.map((k) => c.send(k)))).toEqual(Array(5).fill("ok"));
    expect(log).toEqual(keys);
  });

  it.each([
    [-32602, "unknown_key"],
    [2, "not_paired"],
    [1, "tv_unreachable"],
    [-32002, "tv_unreachable"],
    [BRIDGE_DOWN, "bridge_down"],
    [-32003, "unauthorised"],
  ])("maps error %i to %s", async (code, expected) => {
    expect(await new KeyClient(() => fail(code)).send("ok")).toBe(expected);
  });

  it("keeps going after a failure", async () => {
    let first = true;
    const c = new KeyClient(async () => {
      if (first) {
        first = false;
        return fail(BRIDGE_DOWN);
      }
      return null;
    });
    expect(await c.send("up")).toBe("bridge_down");
    expect(await c.send("up")).toBe("ok");
  });
});
