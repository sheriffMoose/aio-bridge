# aio/1: the AIO Bridge protocol

Status: version 1, implemented by AIO Bridge 1.0.0. The key words MUST, MUST NOT, SHOULD and MAY are used as in
RFC 2119.

AIO Bridge is a hub on an Android phone. **Plugins** (Even Hub web apps running in the Even app) call **modules**
(Android apps, or parts of AIO Bridge itself) through it. Every message, plugin side and module side, is
[JSON-RPC 2.0](https://www.jsonrpc.org/specification); every module describes itself with an
[OpenRPC 1.3](https://spec.open-rpc.org/) document.

```
glasses plugin ──HTTP POST /rpc──▶ AIO Bridge (127.0.0.1:8770) ──Binder──▶ module app
                ◀── hub.events ───                              ◀─ emit ──
```

## 1. Plugins: calling the hub

### 1.1 Transport

- A plugin MUST send each request as `POST http://127.0.0.1:8770/rpc`, `Content-Type: application/json`, body one
  JSON-RPC 2.0 request object. Batches (arrays) MUST NOT be sent.
- `params` MUST be an object (by name) or absent. Positional params are rejected with -32600.
- Method names are `<module>.<method>`. The prefixes `rpc.` and `hub.` belong to the hub.
- The hub answers HTTP 200 with a JSON-RPC response, or HTTP 204 with no body for a notification (no `id`).
- The hub MUST reject a `Host` header other than `127.0.0.1:8770` or `localhost:8770` with HTTP 403 (DNS rebinding),
  and any path or verb other than `POST /rpc` (and CORS `OPTIONS`) with 404. Bodies over 512 KB get HTTP 413.

### 1.2 Authorisation

- Every call except `hub.health` and `hub.pair` MUST carry `Authorization: Bearer <token>`.
- A token is bound to the `Origin` header of the `hub.pair` request that created it; the hub MUST refuse it from any
  other origin. It grants only the modules the user allowed.
- A refused token, or a module outside the grant, gets error -32003. The plugin SHOULD forget the token and pair again.

### 1.3 Built-in methods

| Method         | Params                                                | Result                                                                                                |
| -------------- | ----------------------------------------------------- | ----------------------------------------------------------------------------------------------------- |
| `hub.health`   | none (no token needed)                                | `{protocol: "aio/1", version, modules: [{id, version, state: "ready" \| "unavailable"}]}`             |
| `hub.pair`     | `{name: 1–40 chars, modules: [id]}` (no token needed) | `{token}` once the user taps **Allow** on the phone; -32003 on Deny or after 60 s                     |
| `hub.events`   | `{topics: ["<module>.<event>"], after?: cursor}`      | `{cursor, events: [{method, params}]}`; waits up to 25 s for one                                      |
| `rpc.discover` | none                                                  | One OpenRPC document of every enabled module; names prefixed `<module>.`, events under `x-aio-events` |

### 1.4 Events

- Events are pushed by long-poll: call `hub.events` with the topics wanted and the last `cursor` (0 at first). It
  answers as soon as an event on those topics exists after the cursor, or with an empty list after 25 s. Call it again
  with the returned cursor.
- The hub keeps the last 100 events per topic for 60 s, so a plugin that comes back with its cursor misses nothing in
  between.
- A returned `cursor` smaller than the one sent means the hub restarted: the plugin MUST poll again with `after: 0`.
- Topics of modules outside the token's grant, and unknown topics, are dropped without an error.
- Waiting on a module's topics keeps that module bound (running).

### 1.5 Errors

| Code   | Meaning            | When                                                            |
| ------ | ------------------ | --------------------------------------------------------------- |
| -32700 | Parse error        | The body isn't JSON                                             |
| -32600 | Invalid request    | Not JSON-RPC 2.0, positional params, or a batch                 |
| -32601 | Method not found   | No enabled module or method by that name                        |
| -32602 | Invalid params     | Params fail the method's schema; `message` names the field      |
| -32603 | Internal error     | A hub bug, or a module used a code outside 1–9999               |
| -32001 | Module unavailable | The module app is gone, crashed, or would not start             |
| -32002 | Module timeout     | No answer within the method's `x-aio-timeout-ms` (default 5000) |
| -32003 | Not authorised     | Missing, revoked or foreign-origin token; module not granted    |
| 1–9999 | Module-defined     | Passed through unchanged; listed in the module's manifest       |

## 2. Modules: serving the hub

### 2.1 The Android contract

A module is an app with a bound service that:

1. MUST be protected by `com.mosherif.aiobridge.permission.BIND_MODULE` (signature-level, defined by AIO Bridge, so
   only the hub can bind it);
2. MUST declare the intent action `com.mosherif.aiobridge.MODULE`;
3. MUST point the meta-data `com.mosherif.aiobridge.module` at its manifest, `res/raw/aio_module.json`;
4. MUST implement the Binder interface `IAioModule` from the SDK (`aio-bridge/sdk`):

```aidl
interface IAioModule {
    String call(String requestJson);        // one JSON-RPC request in, one response out
    void subscribe(IAioEventSink sink);     // the hub registers once per bind
}
oneway interface IAioEventSink { void emit(String notificationJson); }  // a JSON-RPC notification: {method: "<event>", params}
```

Messages MUST stay under 512 KB. With the SDK a module extends `AioModuleService`, implements
`handle(method, params)`, throws `AioError(code, message, data)` for its errors and calls `emit(event, params)`; the
SDK handles the envelope and refuses callers that aren't AIO Bridge (signing-certificate pin).

```xml
<service android:name=".BatteryModule" android:exported="true"
    android:permission="com.mosherif.aiobridge.permission.BIND_MODULE">
    <intent-filter><action android:name="com.mosherif.aiobridge.MODULE" /></intent-filter>
    <meta-data android:name="com.mosherif.aiobridge.module" android:resource="@raw/aio_module" />
</service>
```

### 2.2 The manifest

An OpenRPC 1.3 document, valid against [`schemas/module-manifest.schema.json`](schemas/module-manifest.schema.json):

- `x-aio-id`: the module id, `^[a-z][a-z0-9_]*$`, not `rpc`, `hub` or `tv`, unique on the phone.
- `x-aio-protocol`: `"aio/1"`.
- `info.title` and `info.version` (semver).
- `methods[]`: short names (`level`, not `battery.level`), each with `params[]` (`name`, `required`, `schema`), a
  `result`, and optionally `x-aio-timeout-ms` and `errors[]` (codes 1–9999).
- `x-aio-events`: event name → params schema.

The hub validates params against the declared schemas (subset: `type`, `properties`, `required`, `enum`, `minimum`,
`maximum`, `minLength`, `maxLength`, `items`; unknown params are rejected) before the module sees them. It does not
validate results. Example: [`examples/module-manifest.battery.json`](examples/module-manifest.battery.json).

### 2.3 Lifecycle

- The hub finds modules when it starts and when apps are installed, updated or removed. A new module is **pending**
  until the user enables it in AIO Bridge. The choice is kept per package **and** signing certificate: an update signed
  by another key is pending again.
- The hub binds a module on first use and unbinds it after 60 s with no call and no plugin waiting for its events. A
  module SHOULD watch its event sources only between `onSubscribed` and `onUnsubscribed`.
- If the module process dies, calls get -32001 until it is bound again.

## 3. Versioning

Additive changes (new built-ins, new optional fields, new modules) stay `aio/1`. A breaking change becomes `aio/2`;
the hub then serves both for one major version. `hub.health` reports the protocol a hub speaks.

## 4. Examples

[`examples/`](examples/) holds a full exchange: pairing, a call, an error and an event poll, as sent and received by
AIO Bridge 1.0.0 on a phone.
