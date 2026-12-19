/**
 * Sends a picture to a container only when it differs from what the glasses show. A failed or thrown send is not
 * recorded, so the next redraw tries again.
 */
export function imageCache(send: (name: string, data: number[]) => Promise<boolean>) {
  const shown: Record<string, string> = {};
  return async (name: string, id: string, data: () => Promise<number[]>): Promise<boolean> => {
    if (shown[name] === id) return true;
    const ok = await data()
      .then((d) => send(name, d))
      .catch(() => false);
    if (ok) shown[name] = id;
    else delete shown[name]; // a half-sent picture may be on screen: whatever comes next must be sent
    return ok;
  };
}
