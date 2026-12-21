# aio-client

<p align="center"><img src="../../docs/assets/architecture-protocol.svg" alt="aio-client is the plugin side of aio/1" width="70%"></p>

One TypeScript file for Even Hub plugins that use phone features through **AIO Bridge** (protocol `aio/1`: JSON-RPC 2.0
on `http://127.0.0.1:8770/rpc`). No dependencies: copy `aio-client.ts` into your plugin.

```ts
import { AioClient, AioRpcError, NOT_AUTHORISED } from "./aio-client";

const aio = new AioClient({
  name: "My Plugin", // the phone shows "Allow My Plugin?"
  modules: ["battery"],
  store: {
    get: async (k) => (await bridge.getLocalStorage(k)) || null, // Even SDK storage keeps the token
    set: async (k, v) => void (await bridge.setLocalStorage(k, v)),
  },
});

if (!(await aio.paired())) await aio.pair(() => show("Tap Allow on your phone"));
const { percent } = await aio.call<{ percent: number }>("battery.level");
void aio.events(["battery.changed"], (_, p) => show(`${p.percent}%`), new AbortController().signal);
```

- `call(method, params?, timeoutMs = 2000)` throws `AioRpcError` with `code`: `BRIDGE_DOWN` (0) when AIO Bridge isn't
  running, `NOT_AUTHORISED` (-32003) when the token was revoked (the client forgets it: call `pair` again), the JSON-RPC
  codes, or the module's own codes (1–9999, listed in its manifest).
- `events(topics, onEvent, signal, onLink?)` long-polls and keeps going through bridge restarts; `onLink(false/true)`
  says when the bridge went away and came back.
- What each module offers: call `rpc.discover`, or read [the protocol](../../protocol/README.md)
  ([spec](../../protocol/aio-1.md)).

Tests: from `plugins/tv-remote`, `npx vitest run --root ../aio-client`.

---

<sub>Part of <a href="../../README.md">even-labs</a> · <a href="../../LICENSE">Apache-2.0</a> · <a href="../../CONTRIBUTING.md">Contributing</a></sub>
