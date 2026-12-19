# AIO Bridge Module Hub: Design

Status: draft for Mostafa's approval · 2026-12-19

## Intent

AIO Bridge is the phone-side helper for Even G2 plugins. Even Hub plugins are web apps running in the Even app's WebView.
They can't reach Android features such as notifications, media sessions or local-network TVs. Today AIO Bridge exposes one
feature, the TV remote, through hand-written REST routes compiled into the app.

The goal is an **open, local module hub**:

- **Anyone can add a module.** A module is an ordinary Android app that a developer publishes on their own, for example
  on Play or GitHub.
- **Any Even Hub plugin can use any installed module**, through **one unified JSON protocol** on `127.0.0.1:8770`.
- The protocol is a written, versioned standard that plugin and module authors can build against without reading our
  code.

**Why:** one bridge for every future G2 plugin, instead of one helper app per plugin. The TV remote becomes the first
module that follows the standard.

## Goals

1. A plugin calls any module method with one request shape and gets one response shape. Errors share one format too.
2. A plugin can discover which modules are installed, their versions, and the exact JSON Schema of every method and
   event.
3. A module can push events to plugins, for example "notification arrived" or "track changed".
4. A third-party developer can write a module from the published spec plus a small Kotlin SDK, without changing AIO
   Bridge.
5. The user stays in control. No module serves plugins until the user approves it in AIO Bridge, and no plugin reaches
   a module until the user approves the plugin.
6. The TV Remote plugin keeps working, moved over to the new protocol.

## Non-goals

- iOS.
- Access from other devices on the network: the hub stays localhost-only.
- A module store or catalogue inside AIO Bridge. Modules are found by installing their apps.
- Batch requests (JSON-RPC batch arrays) in v1.
- Sandboxing a module beyond Android's own app sandbox and permissions.

## Anti-goals: failures even if it "works"

- A web page or an unapproved app on the phone reads module data such as notifications, or sends TV keys.
- A malicious app poses as a module or as the hub.
- One crashing or slow module hangs the hub or other modules.
- The TV remote regresses: higher key latency, or lost reconnect behaviour.

## Approaches considered

| Approach                                                                           | Trade-off                                                                                                              | Chosen                     |
| ---------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------- | -------------------------- |
| **A. Module = Android app with a bound service; hub proxies JSON-RPC over Binder** | Full Android access for modules, one approval point, Android enforces who may bind. Authors need our small Kotlin SDK. | **Yes (Mostafa's choice)** |
| B. Module = app running its own local HTTP server, registered with the hub         | Easy to write, but every module has its own port, there's no single gate, and any app can impersonate a module.        | No                         |
| C. Module = script loaded into AIO Bridge                                          | Sandboxed and easy to share, but no Android APIs, which is the whole point of the bridge.                              | No                         |

Wire format: **JSON-RPC 2.0** (Mostafa's choice). Modules describe their methods with **OpenRPC 1.3**, the open
standard for documenting JSON-RPC APIs, whose parameter and result types are JSON Schema.

## Design

### 1. Plugin ↔ hub: the wire protocol ("aio/1")

**Calls:** `POST http://127.0.0.1:8770/rpc` with body `Content-Type: application/json`, carrying a single JSON-RPC 2.0
request:

```json
{ "jsonrpc": "2.0", "id": 7, "method": "tv.key", "params": { "key": "ok" } }
```

- Replies with HTTP 200 and `{"jsonrpc":"2.0","id":7,"result":…}` or `{"jsonrpc":"2.0","id":7,"error":{"code":…,"message":…,"data":…}}`.
- Method names are `<module>.<method>`. The module id is lowercase letters, digits and `_`. Ids starting with `rpc.` and
  `hub.` are reserved.
- Params are always a JSON object (by-name), never an array.
- A notification (a request with no `id`) gets HTTP 204 and no body.

**Built-in methods:**

| Method         | Result                                                                                                                                                                                    |
| -------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `rpc.discover` | An OpenRPC document merging every approved module: `info.version` = hub version, plus each method and event with its JSON Schema. Each method has `x-aio-module: {id, version, package}`. |
| `hub.health`   | `{ "protocol": "aio/1", "version": "<hub version>", "modules": [{ "id", "version", "state": "ready"/"unavailable" }] }`                                                                   |
| `hub.pair`     | Plugin pairing, see Security.                                                                                                                                                             |

**Events (push), by long-poll over the same `/rpc`:**

- `hub.events {topics: ["tv.state", "media.track"], after: <cursor>}` waits up to 25 s.
  - It returns `{cursor, events: [{method, params}, …]}` as soon as any event arrives, or an empty list at timeout.
  - The plugin then calls it again with the returned cursor.
- Why not SSE: browser `EventSource` can't send the `Authorization` header, and fetch streaming in the Even app's
  WebView is unverified. A long-poll works in any WebView, uses the same envelope and auth as every other call, and is
  fast enough for UI updates.
- Topics are `<module>.<event>`, as declared in the module's manifest.
- The hub keeps the last 100 events per topic for 60 s, so a plugin that reconnects with its cursor misses nothing.
- Unknown topics, and topics of modules outside the plugin's grant, are silently dropped. `hub.health` tells the plugin
  what exists.

**Errors:** standard JSON-RPC codes plus hub codes in the reserved range.

| Code   | Meaning               | When                                                                  |
| ------ | --------------------- | --------------------------------------------------------------------- |
| -32700 | Parse error           | Body isn't JSON                                                       |
| -32600 | Invalid request       | Not JSON-RPC 2.0, positional params, or a batch array                 |
| -32601 | Method not found      | No approved module or method by that name                             |
| -32602 | Invalid params        | Params fail the method's JSON Schema (hub validates)                  |
| -32603 | Internal error        | Hub bug                                                               |
| -32001 | Module unavailable    | App uninstalled, crashed, or bind failed                              |
| -32002 | Module timeout        | No reply within the method's timeout (default 5 s)                    |
| -32003 | Plugin not authorised | Missing or revoked token, or the module isn't in its grant            |
| 1–9999 | Module-defined        | Passed through as-is. E.g. TV: 1 = `tv_unreachable`, 2 = `not_paired` |

The `data` field is free-form JSON for details. Modules may not use codes outside 1–9999; the hub rewrites them to
-32603.

### 2. Hub ↔ module: the module contract

A module is an Android app that:

1. Declares a bound service:

   ```xml
   <service android:name=".MyModule" android:exported="true"
            android:permission="com.mosherif.aiobridge.permission.BIND_MODULE">
     <intent-filter><action android:name="com.mosherif.aiobridge.MODULE" /></intent-filter>
     <meta-data android:name="com.mosherif.aiobridge.module" android:resource="@raw/aio_module" />
   </service>
   ```

   AIO Bridge defines `BIND_MODULE` with `protectionLevel="signature"`, so only AIO Bridge can bind to a module. This is
   the same pattern Android uses for `BIND_NOTIFICATION_LISTENER_SERVICE`.

2. Ships `res/raw/aio_module.json`, an OpenRPC 1.3 document:
   - `info.title`
   - `info.version` (semver)
   - `x-aio-id`: the module id, which must be unique
   - `x-aio-protocol: "aio/1"`
   - `methods`: each with `params` and `result` JSON Schemas, plus an optional `x-aio-timeout-ms`
   - `x-aio-events`: name → params schema
3. Implements the Binder interface from the SDK. JSON travels as UTF-8 strings, capped at 512 KB per message, which is
   under Binder's 1 MB limit:

   ```kotlin
   // AIDL, published in the module SDK
   interface IAioModule {
       String call(String requestJson);              // a JSON-RPC request in, a JSON-RPC response out
       void subscribe(IAioEventSink sink);           // the hub registers once per bind
   }
   interface IAioEventSink { oneway void emit(String notificationJson); }
   ```

**Discovery and approval:**

- On start, and on `PACKAGE_ADDED`/`REPLACED`/`REMOVED`, the hub queries services with the action above. On Android 11+
  this needs a `<queries>` entry.
- The hub reads each module's manifest. A module whose id clashes with an approved one is rejected and shown as a
  conflict.
- New modules show as **pending** in AIO Bridge's screen, with their id, app name, package and method list. The user
  taps **Enable**.
- Approval is stored, keyed by **package name plus signing-certificate SHA-256**. An update signed by a different key
  goes back to pending.

**Runtime:**

- The hub binds on first use and unbinds after 60 s with no call and no pending `hub.events` for that module's topics.
  So a module only runs, and spends battery, while a plugin is using it.
- After binding, the hub calls `subscribe` once. A module emits events only while it is bound.
- Each call runs on a worker pool with the method's timeout, so one slow module never blocks another.
- If a module dies (binder death), in-flight calls get -32001 and the hub rebinds on the next call.

**Module SDK (Kotlin library `aio-module-sdk`, published free via JitPack):**

- `abstract class AioModuleService : Service`, with `abstract suspend fun handle(method: String, params: JSONObject): Any?`
  and `fun emit(event: String, params: JSONObject)`.
- It handles the JSON-RPC envelope, the 512 KB cap, and turning thrown `AioError(code, message, data)` into error
  responses.
- It refuses any caller whose signing certificate isn't AIO Bridge's published release certificate. The SHA-256 is
  pinned in the SDK. This guards against an app that grabbed the `BIND_MODULE` permission name before AIO Bridge was
  installed. A module built in debug mode also accepts a debug hub (`AioModuleService.allowDebugHub = true`).
- The AIDL lives in the SDK. The hub depends on the SDK, so there is one copy of the interface.
- It comes with a sample module app, `samples/battery-module`, whose `battery.level` method returns `{percent, charging}`
  and whose `battery.changed` event fires on change.

### 3. Security

- **Bind only to loopback.** The hub keeps listening on `127.0.0.1` only. It rejects any `Host` header other than
  `127.0.0.1:8770` or `localhost:8770`, which blocks DNS rebinding.
- **Plugin tokens.** Every `/rpc` and `/events` request needs `Authorization: Bearer <token>`. The only exceptions are
  `hub.health` and `hub.pair`.
- **Getting a token:**
  1. The plugin calls `hub.pair` with `{name, modules: ["tv", …]}`.
  2. AIO Bridge shows a notification: "Allow _TV Remote_ to use: TV?". The user taps **Allow**.
  3. `hub.pair` long-polls for up to 60 s, then returns `{token}`. The plugin stores it with the Even SDK's
     localStorage API.
  4. Tokens are random 256-bit values, stored hashed, revocable in AIO Bridge, and limited to the modules granted.
- **Plugin identity:** the name in `hub.pair` is self-declared, so the Allow prompt also shows the request's `Origin`
  header. The token is bound to that origin and rejected from any other. The first plan task checks on the glasses what
  `Origin` the Even WebView actually sends. If it sends none, the prompt says "unverified app" and the risk is accepted:
  the user still has to tap Allow on their own phone.
- **On the glasses while pairing:** the status card shows "Tap Allow on your phone". If the 60 s wait ends, the plugin
  retries automatically on the next gesture.
- **CORS:** `Access-Control-Allow-Origin: *` stays, because the token is what protects the API. The preflight allows the
  `Authorization` and `Content-Type` headers.
- **Module-to-hub direction:** handled by the signature permission above. A module can't call other modules in v1.

### 4. TV as the first module

- TV stays **built into** AIO Bridge, because pairing UI and certificates already live there. It implements the same
  in-process interface the Binder modules sit behind, and ships its own `aio_module.json`.
- Methods:
  - `tv.key {key}` (one of the existing key names)
  - `tv.status` → `{paired, connected, name}`
  - `tv.connect`
  - `tv.disconnect`
- Event: `tv.state {paired, connected, name}`, sent on every change. This replaces the plugin's 2 s status poll.
- Error codes: 1 = `tv_unreachable`, 2 = `not_paired`.
- The hub validates params only, never results. That keeps `tv.key` inside its latency budget. A module that breaks
  its own result schema is the module's bug.
- The old `/tv/*` REST routes and `/health` are removed in the same release that moves the TV Remote plugin to `/rpc`.
  The plugin isn't published yet, so no compatibility period is needed.

### 5. The written standard

The repo gets a `protocol/` folder, the spec third parties read:

- `protocol/aio-1.md`: the protocol in prose. It covers everything in sections 1–3, with examples and a versioning rule:
  additive changes stay `aio/1`, breaking changes become `aio/2`, and the hub serves both for one major version.
- `protocol/schemas/`: JSON Schemas for the module manifest (an OpenRPC subset plus the `x-aio-*` keys), the event
  envelope and the error codes.
- A TypeScript client, `aio-client`, in `plugins/` (small: `call`, `subscribe`, `pair`), for plugin authors.

## Constraints

- Android: `minSdk 26`, `targetSdk 36`, Kotlin, NanoHTTPD (already used). Prefer a small JSON Schema validator library,
  or a hand-rolled subset if every library is heavy; the builder decides.
- No paid services. Distribution is GitHub plus JitPack.
- TV key latency must not increase noticeably. The current path is about 50 ms warm; the budget is under 100 ms for
  `tv.key` end to end.

## Decided by Claude (Mostafa to check)

- **Push events are in v1, by long-poll (`hub.events`).** You weren't asked yet. Notifications and media modules need
  them, and the TV module can drop its poll. Long-poll rather than SSE, because SSE can't carry the auth header.
- The hub binds a module only while a plugin is using it, and filters events by each plugin's grant.
- The SDK pins AIO Bridge's release certificate, which protects against an app squatting the permission name.
- The hub validates params, not results.
- **Plugins get tokens approved on the phone.** This adds one Allow tap per plugin. It's needed once modules can expose
  private data such as notifications.
- TV stays built in rather than being split into its own module app.
- OpenRPC is the manifest format; it's JSON Schema based and an existing standard.
- The sample module is battery level, the smallest useful thing that also shows events.

## Open: Mostafa decides

- **Where the SDK is published.** JitPack builds from a **public GitHub repo**. Is `even-labs`, or a new `aio-bridge`
  repo, going public? If not, the SDK ships as an `.aar` on GitHub Releases, or we decide later. Until then, the SDK and
  the sample live as Gradle modules in the `aio-bridge` build.
- **The release signing key.** The SDK pins AIO Bridge's release certificate, so a release keystore must be created
  once, kept out of git, and backed up. Losing it means every module needs an SDK update.

## Left to the builder

The JSON Schema validator choice, the internal class layout, the AIO Bridge screen layout for module and plugin
approval, the SSE implementation inside NanoHTTPD, and the test strategy for Binder (an instrumented test, or a fake
binder in unit tests).
