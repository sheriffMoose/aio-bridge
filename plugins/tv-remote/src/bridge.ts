export const BRIDGE = "http://127.0.0.1:8770";

type FetchFn = (url: string, init?: RequestInit) => Promise<Response>;

export async function health(
  fetchFn: FetchFn = fetch,
  timeoutMs = 2000,
): Promise<{ ok: boolean; modules: string[] } | null> {
  const abort = new AbortController();
  const timer = setTimeout(() => abort.abort(), timeoutMs);
  try {
    const res = await fetchFn(`${BRIDGE}/health`, { signal: abort.signal });
    const body = await res.json();
    return { ok: body.ok === true, modules: body.modules ?? [] };
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

export async function tvStatus(
  fetchFn: FetchFn = fetch,
  timeoutMs = 2000,
): Promise<{
  paired: boolean;
  connected: boolean;
  name: string | null;
  volume?: number | null;
  muted?: boolean;
  app?: string | null;
} | null> {
  const abort = new AbortController();
  const timer = setTimeout(() => abort.abort(), timeoutMs);
  try {
    return await (await fetchFn(`${BRIDGE}/tv/status`, { signal: abort.signal })).json();
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

/** Drops the TV link; the bridge reconnects on the next key. False if the bridge didn't answer. */
export async function disconnect(fetchFn: FetchFn = fetch, timeoutMs = 2000): Promise<boolean> {
  const abort = new AbortController();
  const timer = setTimeout(() => abort.abort(), timeoutMs);
  try {
    return (
      (await fetchFn(`${BRIDGE}/tv/disconnect`, { method: "POST", signal: abort.signal })).status === 204
    );
  } catch {
    return false;
  } finally {
    clearTimeout(timer);
  }
}
