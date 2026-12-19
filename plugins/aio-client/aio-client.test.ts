import { describe, expect, it, vi } from "vitest";
import { AioClient, AioRpcError, BRIDGE_DOWN } from "./aio-client";

const ok = (result: unknown, id = 1) =>
  Promise.resolve(
    new Response(JSON.stringify({ jsonrpc: "2.0", id, result }), {
      status: 200,
    }),
  );
const err = (code: number, message = "x") =>
  Promise.resolve(
    new Response(
      JSON.stringify({ jsonrpc: "2.0", id: 1, error: { code, message } }),
      { status: 200 },
    ),
  );

function memoryStore(init: Record<string, string> = {}) {
  const m = { ...init };
  return {
    m,
    get: async (k: string) => m[k] ?? null,
    set: async (k: string, v: string) => void (m[k] = v),
  };
}

const client = (
  fetchFn: typeof fetch,
  store = memoryStore({ "aio.token": "T" }),
) =>
  new AioClient({ name: "TV Remote", modules: ["tv"], store, fetch: fetchFn });

describe("AioClient", () => {
  it("callSendsEnvelopeAndBearer", async () => {
    const f = vi.fn((_u: string, _i?: RequestInit) => ok({ paired: true }));
    expect(
      await client(f as unknown as typeof fetch).call("tv.status"),
    ).toEqual({ paired: true });
    const [url, init] = f.mock.calls[0];
    expect(url).toBe("http://127.0.0.1:8770/rpc");
    expect(init?.method).toBe("POST");
    expect((init?.headers as Record<string, string>).Authorization).toBe(
      "Bearer T",
    );
    const body = JSON.parse(init?.body as string);
    expect(body).toMatchObject({
      jsonrpc: "2.0",
      method: "tv.status",
      params: {},
    });
    expect(typeof body.id).toBe("number");
  });

  it("rpcErrorThrown", async () => {
    const e = await client((() =>
      err(2, "not_paired")) as unknown as typeof fetch)
      .call("tv.key", { key: "ok" })
      .catch((x) => x);
    expect(e).toBeInstanceOf(AioRpcError);
    expect(e.code).toBe(2);
    expect(e.message).toBe("not_paired");
  });

  it("networkFailureIsBridgeDown", async () => {
    const e = await client((() =>
      Promise.reject(new TypeError("refused"))) as unknown as typeof fetch)
      .call("tv.status")
      .catch((x) => x);
    expect(e.code).toBe(BRIDGE_DOWN);
  });

  it("authErrorClearsToken", async () => {
    const store = memoryStore({ "aio.token": "T" });
    await client((() => err(-32003)) as unknown as typeof fetch, store)
      .call("tv.status")
      .catch(() => {});
    expect(store.m["aio.token"]).toBe("");
  });

  it("pairStoresToken", async () => {
    const store = memoryStore();
    const f = vi.fn((_u: string, _i?: RequestInit) => ok({ token: "NEW" }));
    const waiting = vi.fn();
    await client(f as unknown as typeof fetch, store).pair(waiting);
    expect(waiting).toHaveBeenCalledOnce();
    expect(store.m["aio.token"]).toBe("NEW");
    const body = JSON.parse(f.mock.calls[0][1]?.body as string);
    expect(body).toMatchObject({
      method: "hub.pair",
      params: { name: "TV Remote", modules: ["tv"] },
    });
  });

  it("eventsLoopPassesCursor", async () => {
    const abort = new AbortController();
    const afters: number[] = [];
    const seen: string[] = [];
    const replies = [
      {
        cursor: 4,
        events: [{ method: "tv.state", params: { connected: true } }],
      },
      {
        cursor: 7,
        events: [{ method: "tv.state", params: { connected: false } }],
      },
    ];
    const f = (_u: string, i?: RequestInit) => {
      afters.push(JSON.parse(i?.body as string).params.after);
      const r = replies.shift();
      if (!r) abort.abort();
      return r
        ? ok(r)
        : Promise.reject(new DOMException("aborted", "AbortError"));
    };
    await client(f as unknown as typeof fetch).events(
      ["tv.state"],
      (m, p) => seen.push(`${m}:${p.connected}`),
      abort.signal,
    );
    expect(afters).toEqual([0, 4, 7]);
    expect(seen).toEqual(["tv.state:true", "tv.state:false"]);
  });

  it("eventsStopOnAuthError", async () => {
    const e = await client((() => err(-32003)) as unknown as typeof fetch)
      .events(["tv.state"], () => {}, new AbortController().signal)
      .catch((x) => x);
    expect(e.code).toBe(-32003);
  });
  it("cursorResetAfterHubRestart", async () => {
    const abort = new AbortController();
    const afters: number[] = [];
    const replies = [
      { cursor: 50, events: [] },
      { cursor: 2, events: [] },
      { cursor: 2, events: [] },
    ];
    const f = (_u: string, i?: RequestInit) => {
      afters.push(JSON.parse(i?.body as string).params.after);
      const r = replies.shift();
      if (!r) abort.abort();
      return r
        ? ok(r)
        : Promise.reject(new DOMException("aborted", "AbortError"));
    };
    await client(f as unknown as typeof fetch).events(
      ["tv.state"],
      () => {},
      abort.signal,
    );
    expect(afters).toEqual([0, 50, 0, 2]); // the restarted hub counts from 1 again: start over
  });

  it("eventsReportDownAndUp", async () => {
    vi.useFakeTimers();
    const abort = new AbortController();
    const ups: boolean[] = [];
    let n = 0;
    const f = () => {
      n++;
      if (n <= 2) return Promise.reject(new TypeError("refused"));
      if (n === 3) return ok({ cursor: 1, events: [] });
      abort.abort();
      return Promise.reject(new DOMException("aborted", "AbortError"));
    };
    const p = client(f as unknown as typeof fetch).events(
      ["tv.state"],
      () => {},
      abort.signal,
      (up) => ups.push(up),
    );
    await vi.advanceTimersByTimeAsync(3000);
    await p;
    vi.useRealTimers();
    expect(ups).toEqual([false, true]); // once per change, not per retry
  });
});
