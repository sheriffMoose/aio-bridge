// Relay for Even Hub dashboard widgets: Even Hub only takes a trusted HTTPS widget URL, which AIO Bridge on
// 127.0.0.1 can't have. AIO Bridge PUTs the widget JSON under sha256(token); the widget GETs it with its token.
import { DurableObject } from "cloudflare:workers";

const HEX64 = /^[0-9a-f]{64}$/;
const MAX = 200_000;

export class Widget extends DurableObject {
  async read() {
    return (await this.ctx.storage.get("w")) ?? null;
  }
  async write(body) {
    await this.ctx.storage.put("w", body);
  }
}

async function sha256(s) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(d)]
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

const json = (status, body) =>
  new Response(typeof body === "string" ? body : JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json",
      "cache-control": "no-store",
    },
  });

export default {
  async fetch(req, env) {
    const url = new URL(req.url);
    const m = url.pathname.match(
      /^\/w\/(battery|pcstats)(?:\/([0-9a-f]{64}))?$/,
    );
    if (!m) return json(404, { error: "not found" });
    // Battery keeps the bare hash (its stored copies predate PC Stats); a token granted both can't clash.
    const store = (hash) =>
      env.WIDGET.get(
        env.WIDGET.idFromName(m[1] === "battery" ? hash : `${m[1]}:${hash}`),
      );

    // shortcut: anyone who knows a hash may overwrite it (only the phone and this relay know it); add a write secret if abused.
    if (req.method === "PUT" && m[2]) {
      const body = await req.text();
      if (body.length > MAX) return json(413, { error: "too big" });
      try {
        JSON.parse(body);
      } catch {
        return json(400, { error: "not JSON" });
      }
      await store(m[2]).write(body);
      return new Response(null, { status: 204 });
    }
    if (req.method === "GET" && !m[2]) {
      const token = url.searchParams.get("token") ?? "";
      if (!HEX64.test(token))
        return json(401, { error: "open the app on the glasses first" });
      const body = await store(await sha256(token)).read();
      return body
        ? json(200, body)
        : json(404, { error: "open AIO Bridge on your phone" });
    }
    return json(405, { error: "method not allowed" });
  },
};
