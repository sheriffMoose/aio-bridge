import { BRIDGE } from "./bridge";

export type SendResult = "ok" | "unknown_key" | "not_paired" | "tv_unreachable" | "bridge_down";
type FetchFn = (url: string, init?: RequestInit) => Promise<Response>;

/** Posts keys to the bridge one at a time, so rapid gestures reach the TV in order. */
export class KeyClient {
  private queue: Promise<unknown> = Promise.resolve();

  constructor(
    private fetchFn: FetchFn = (u, i) => fetch(u, i),
    private timeoutMs = 2000,
  ) {}

  send(key: string): Promise<SendResult> {
    const next = this.queue.then(() => this.post(key));
    this.queue = next;
    return next;
  }

  private async post(key: string): Promise<SendResult> {
    const abort = new AbortController();
    const timer = setTimeout(() => abort.abort(), this.timeoutMs);
    try {
      const res = await this.fetchFn(`${BRIDGE}/tv/key/${key}`, { method: "POST", signal: abort.signal });
      if (res.status === 204) return "ok";
      const { error } = await res.json();
      return error === "unknown_key" || error === "not_paired" ? error : "tv_unreachable";
    } catch {
      return "bridge_down";
    } finally {
      clearTimeout(timer);
    }
  }
}
