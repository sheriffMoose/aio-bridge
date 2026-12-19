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
