import { describe, expect, it, vi } from "vitest";
import { AioRpcError } from "../../aio-client/aio-client";
import { deviceReport, problem, tvAction } from "./bridge";

describe("problem", () => {
  it("anything that is not an aio error counts as the bridge being down", () => {
    expect(problem(new TypeError("x"))).toBe("bridge_down");
  });

  it("a module error the plugin doesn't know is tv_unreachable", () => {
    expect(problem(new AioRpcError(77, "x"))).toBe("tv_unreachable");
  });
});

describe("tvAction", () => {
  it.each(["connect", "disconnect"] as const)("calls tv.%s", async (action) => {
    const call = vi.fn(async () => null);
    expect(await tvAction(call, action)).toBe("ok");
    expect(call).toHaveBeenCalledWith(`tv.${action}`);
  });

  it("reports the problem", async () => {
    expect(await tvAction(() => Promise.reject(new AioRpcError(0, "bridge_down")), "connect")).toBe(
      "bridge_down",
    );
  });
});

describe("deviceReport", () => {
  it("turns the SDK's glasses status into a hub.device report", () => {
    expect(deviceReport({ batteryLevel: 82, isCharging: true })).toEqual({
      model: "g2",
      battery: 82,
      charging: true,
    });
    expect(deviceReport({ batteryLevel: 5 })).toEqual({ model: "g2", battery: 5, charging: false });
  });
  it("sends nothing until the level is known", () => {
    expect(deviceReport({})).toBeNull();
    expect(deviceReport(undefined)).toBeNull();
    expect(deviceReport({ batteryLevel: -1 })).toBeNull();
  });
});
