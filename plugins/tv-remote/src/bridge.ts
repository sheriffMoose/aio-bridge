import { AioRpcError, BRIDGE_DOWN, NOT_AUTHORISED } from "../../aio-client/aio-client";

/** `AioClient.call`, narrowed to what the plugin uses (a fake in tests). */
export type Call = (method: string, params?: object) => Promise<unknown>;

export type TvStatus = { paired: boolean; connected: boolean; name: string | null };

export type Problem = "bridge_down" | "unauthorised" | "not_paired" | "tv_unreachable" | "unknown_key";

/** What went wrong, from an error thrown by a call to AIO Bridge. */
export function problem(e: unknown): Problem {
  if (!(e instanceof AioRpcError) || e.code === BRIDGE_DOWN) return "bridge_down";
  if (e.code === NOT_AUTHORISED) return "unauthorised";
  if (e.code === -32602) return "unknown_key";
  if (e.code === 2) return "not_paired"; // the tv module's own codes (protocol/aio-1.md)
  return "tv_unreachable"; // 1, timeouts, module unavailable
}

/** Drops or re-opens the TV link. */
export async function tvAction(call: Call, action: "connect" | "disconnect"): Promise<"ok" | Problem> {
  try {
    await call(`tv.${action}`);
    return "ok";
  } catch (e) {
    return problem(e);
  }
}
