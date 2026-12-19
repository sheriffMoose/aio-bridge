/**
 * aio-client: talk to AIO Bridge (aio/1, JSON-RPC 2.0 on http://127.0.0.1:8770/rpc) from an Even Hub plugin.
 * Copy this one file into your plugin; it has no dependencies. Protocol: even-labs/protocol/aio-1.md.
 */

/** Code of the error thrown when the bridge can't be reached (not a JSON-RPC code). */
export const BRIDGE_DOWN = 0;
/** The bridge refused the token (missing, revoked, or from another origin): pair again. */
export const NOT_AUTHORISED = -32003;

export class AioRpcError extends Error {
  constructor(
    readonly code: number,
    message: string,
    readonly data?: unknown,
  ) {
    super(message);
  }
}

/** Where the token lives, e.g. the Even SDK's `setLocalStorage` / `getLocalStorage`. */
export type TokenStore = {
  get(key: string): Promise<string | null>;
  set(key: string, value: string): Promise<void>;
};

export type AioOptions = {
  /** Shown to the user on the phone: "Allow <name>?" (1–40 characters). */
  name: string;
  /** Module ids the plugin asks for, e.g. ["tv"]. */
  modules: string[];
  store: TokenStore;
  url?: string;
  fetch?: typeof fetch;
};

const TOKEN = "aio.token";

export class AioClient {
  private readonly url: string;
  private readonly fetchFn: typeof fetch;
  private token: string | null | undefined; // undefined until read from the store
  private nextId = 1;

  constructor(private readonly opts: AioOptions) {
    this.url = opts.url ?? "http://127.0.0.1:8770/rpc";
    this.fetchFn = opts.fetch ?? ((u, i) => fetch(u, i));
  }

  /** Calls `<module>.<method>`; throws AioRpcError (code BRIDGE_DOWN when the bridge can't be reached). */
  async call<T = unknown>(
    method: string,
    params: object = {},
    timeoutMs = 2000,
    signal?: AbortSignal,
  ): Promise<T> {
    if (this.token === undefined)
      this.token = (await this.opts.store.get(TOKEN)) || null;
    const abort = new AbortController();
    const timer = setTimeout(() => abort.abort(), timeoutMs);
    const stop = () => abort.abort();
    signal?.addEventListener("abort", stop);
    let body: {
      result?: T;
      error?: { code: number; message: string; data?: unknown };
    };
    try {
      const headers: Record<string, string> = {
        "Content-Type": "application/json",
      };
      if (this.token) headers.Authorization = `Bearer ${this.token}`;
      const res = await this.fetchFn(this.url, {
        method: "POST",
        headers,
        body: JSON.stringify({
          jsonrpc: "2.0",
          id: this.nextId++,
          method,
          params,
        }),
        signal: abort.signal,
      });
      body = await res.json();
    } catch {
      throw new AioRpcError(BRIDGE_DOWN, "bridge_down");
    } finally {
      clearTimeout(timer);
      signal?.removeEventListener("abort", stop);
    }
    if (body.error) {
      if (body.error.code === NOT_AUTHORISED && method !== "hub.pair")
        await this.setToken("");
      throw new AioRpcError(
        body.error.code,
        body.error.message,
        body.error.data,
      );
    }
    return body.result as T;
  }

  /** True once a token is stored (it may still be revoked on the phone). */
  async paired(): Promise<boolean> {
    if (this.token === undefined)
      this.token = (await this.opts.store.get(TOKEN)) || null;
    return !!this.token;
  }

  /**
   * Asks the phone for access; [onWaiting] fires while the user is asked to tap Allow. Throws AioRpcError
   * NOT_AUTHORISED when they deny it or don't answer within a minute.
   */
  async pair(onWaiting?: () => void): Promise<void> {
    onWaiting?.();
    const r = await this.call<{ token: string }>(
      "hub.pair",
      { name: this.opts.name, modules: this.opts.modules },
      65_000,
    );
    await this.setToken(r.token);
  }

  /**
   * Long-polls events on [topics] until [signal] aborts, calling [onEvent] for each. Retries after 1 s when the
   * bridge is down, telling [onLink] when it goes down and comes back; throws AioRpcError NOT_AUTHORISED when the
   * token stops working.
   */
  async events(
    topics: string[],
    onEvent: (method: string, params: Record<string, unknown>) => void,
    signal: AbortSignal,
    onLink?: (up: boolean) => void,
  ): Promise<void> {
    let after = 0;
    let up = true;
    const link = (now: boolean) => {
      if (now !== up) onLink?.((up = now));
    };
    while (!signal.aborted) {
      try {
        const r = await this.call<{
          cursor: number;
          events: { method: string; params: Record<string, unknown> }[];
        }>(
          "hub.events",
          { topics, after },
          30_000, // the bridge answers within 25 s
          signal,
        );
        link(true);
        if (r.cursor < after) {
          after = 0; // the bridge restarted and counts from 1 again
          continue;
        }
        after = r.cursor;
        for (const e of r.events) onEvent(e.method, e.params);
      } catch (e) {
        if (signal.aborted) return;
        if (e instanceof AioRpcError && e.code === NOT_AUTHORISED) throw e;
        if (e instanceof AioRpcError && e.code === BRIDGE_DOWN) link(false);
        await new Promise((r) => setTimeout(r, 1000));
      }
    }
  }

  private async setToken(token: string) {
    this.token = token || null;
    await this.opts.store.set(TOKEN, token);
  }
}
