# AIO Bridge Module Hub Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans
> to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn AIO Bridge into an open module hub. Any installed Android app can be a module, and every Even Hub plugin
talks to every module through one JSON-RPC 2.0 endpoint.

**Architecture:**

- AIO Bridge (`:app`) serves `POST /rpc` on 127.0.0.1:8770.
- An `RpcHandler` checks the plugin token, validates params against the module's OpenRPC schema, and dispatches to a
  `Module`. Modules are either:
  - built in: TV;
  - another app reached over Binder: a `BinderModule`.
- Events go through an in-memory `EventHub` that plugins long-poll with `hub.events`.
- A shared Android library (`:sdk`) holds the AIDL contract and `AioModuleService`, so third-party modules and the hub
  use one copy.
- The TV Remote plugin moves to a small TypeScript client (`plugins/aio-client`).

**Tech Stack:** Kotlin (Android, minSdk 26, targetSdk 36), NanoHTTPD, org.json, AIDL, JUnit 4; TypeScript, Vite,
vitest, Even Hub SDK 0.0.16.

**Spec:** `docs/superpowers/specs/2026-12-19-aio-bridge-module-hub-design.md`

## Global Constraints

- The protocol id is `aio/1`. Endpoint `POST http://127.0.0.1:8770/rpc`. JSON-RPC 2.0 only, single requests, by-name
  params.
- Reserved method prefixes: `rpc.`, `hub.`. Module ids match `^[a-z][a-z0-9_]*$`.
- Error codes:
  - -32700 parse, -32600 invalid request, -32601 not found, -32602 invalid params, -32603 internal;
  - -32001 module unavailable, -32002 timeout, -32003 not authorised;
  - modules use 1–9999. The hub rewrites any other module code to -32603.
- Default call timeout 5000 ms. Binder messages ≤ 512 KB. Idle unbind after 60 s.
- `hub.events` waits at most 25 s. The buffer keeps 100 events per topic, each for 60 s.
- Tokens are 256-bit random hex. Only SHA-256 hashes are stored. Each is bound to the `Origin` it paired from (or
  `null`) and limited to its granted module ids.
- Host header must be `127.0.0.1:8770` or `localhost:8770`.
- Binder intent action `com.mosherif.aiobridge.MODULE`. Permission `com.mosherif.aiobridge.permission.BIND_MODULE`
  (signature). Meta-data `com.mosherif.aiobridge.module` → raw OpenRPC JSON.
- TV error codes: 1 `tv_unreachable`, 2 `not_paired`, 3 `unknown_key`.
- All files LF. Kotlin formatted like the surrounding code. TS formatted with Prettier.

## Review Focus

1. **Token from another origin:** a token used with a different `Origin` → -32003. Test: Task 4
   `TokenStoreTest.rejectsOtherOrigin`.
2. **Slow or dead module:** a module that hangs → -32002 after its timeout, and other modules still answer. Test: Task 2
   `RpcHandlerTest.slowModuleTimesOutAlone`.
3. **Event gap on reconnect:** a plugin that polls again with its cursor gets every event since that cursor, up to the
   buffer limit. Test: Task 3 `EventHubTest.resumesFromCursor`.
4. **Bad params never reach a module:** a schema violation → -32602, and the module is not called. Test: Task 2
   `RpcHandlerTest.invalidParamsNotForwarded`.
5. **DNS rebinding:** a request with Host `evil.com` → 403. Test: Task 5 `HttpFrontTest.rejectsForeignHost`.

---

### Task 1: `:sdk` library (contract, envelope, module service)

**Files:**

- Create:
  - `aio-bridge/sdk/build.gradle.kts` (android library, namespace `com.mosherif.aiobridge.sdk`, aidl on)
  - `sdk/src/main/aidl/com/mosherif/aiobridge/sdk/IAioModule.aidl`
  - `IAioEventSink.aidl`
  - `sdk/src/main/java/com/mosherif/aiobridge/sdk/{Rpc.kt, AioError.kt, Dispatcher.kt, AioModuleService.kt}`
  - `sdk/src/main/AndroidManifest.xml` (declares the `BIND_MODULE` permission is used)
- Modify: `settings.gradle.kts` (`include(":sdk")`), `app/build.gradle.kts` (`implementation(project(":sdk"))`)
- Test: `sdk/src/test/java/com/mosherif/aiobridge/sdk/DispatcherTest.kt`

**Interfaces (Produces):**

- `object Rpc`:
  - `PROTOCOL = "aio/1"` and the error-code constants;
  - `fun result(id: Any?, result: Any?): String`;
  - `fun error(id: Any?, code: Int, message: String, data: Any? = null): String`.
- `class AioError(val code: Int, message: String, val data: Any? = null) : Exception(message)`
- `class Dispatcher(private val handle: (method: String, params: JSONObject) -> Any?)` with
  `fun dispatch(requestJson: String): String`.
  - It never throws.
  - It maps thrown `AioError` to its code. Any other throwable maps to -32603.
  - A request over 512 KB maps to -32600, and so does a result over 512 KB.
- AIDL:
  - `interface IAioModule { String call(String requestJson); void subscribe(IAioEventSink sink); }`
  - `oneway interface IAioEventSink { void emit(String notificationJson); }`
- `abstract class AioModuleService : Service`:
  - `abstract fun handle(method: String, params: JSONObject): Any?`;
  - `protected fun emit(event: String, params: JSONObject)`;
  - `open fun onSubscribed()` / `open fun onUnsubscribed()`;
  - `companion var allowDebugHub = false`.
  - `onBind` returns the stub. `call` rejects any caller (`Binder.getCallingUid`) whose package isn't signed by a pinned
    hub cert: -32003 "not the AIO Bridge hub".

- [ ] **Step 1: Write `DispatcherTest`**
  - `resultWrapped`: the handler returns `mapOf("a" to 1)` → `{"jsonrpc":"2.0","id":3,"result":{"a":1}}`.
  - `aioErrorKeepsCode`: the handler throws `AioError(7,"x")` → `error.code == 7`.
  - `crashIsInternal`: the handler throws `IllegalStateException` → -32603.
  - `oversizedRequestRejected`: a 600 KB string param → -32600.
  - `notJsonIsParseError` → -32700.
- [ ] **Step 2:** run `./gradlew :sdk:testDebugUnitTest`. Expected: compile FAIL (no Dispatcher).
- [ ] **Step 3:** implement the files above. `Rpc.result` turns a `Map`/`List`/`JSONObject`/primitive/`null` into JSON.
- [ ] **Step 4:** run again. Expected: 5 pass. `./gradlew assembleDebug` OK.
- [ ] **Step 5:** commit `aio-bridge: sdk module with the aio/1 contract`.

### Task 2: Hub RPC core (`Module`, schema check, `RpcHandler`)

**Files:**

- Create `app/src/main/java/com/mosherif/aiobridge/hub/`:
  - `Module.kt`
  - `Schema.kt`
  - `RpcHandler.kt`
- Test:
  - `app/src/test/.../hub/SchemaTest.kt`
  - `RpcHandlerTest.kt`
  - `FakeModule.kt` (test helper)

**Interfaces:**

- Consumes: `Rpc`, `AioError` (Task 1).
- Produces:
  - `interface Module`, with:
    - `val id: String`;
    - `val manifest: JSONObject` (an OpenRPC doc with `methods[] {name, params[{name, schema, required}], result, x-aio-timeout-ms?}` and `x-aio-events {name: schema}`);
    - `val available: Boolean get() = true`;
    - `fun call(method: String, params: JSONObject): Any?` (the short method name, throws `AioError`);
    - `fun setEventSink(sink: ((event: String, params: JSONObject) -> Unit)?)`.
  - `object Schema { fun check(schema: JSONObject, value: Any?, path: String = "params"): String? }`
    - Returns null when the value is OK, otherwise a message.
    - Supports `type` (object/string/integer/number/boolean/array/null, or a list), `properties`, `required`,
      `additionalProperties:false`, `enum`, `minimum`, `maximum`, `minLength`, `maxLength`, and `items`.
  - `class RpcHandler`:
    - Constructor: `modules: () -> List<Module>`, `builtins: Map<String, (params: JSONObject, caller: Caller) -> Any?>`,
      `executor: ExecutorService`.
    - `fun handle(body: String, caller: Caller): String?` (null = notification).
    - `data class Caller(val grant: Set<String>?)`, where null means unauthenticated.
    - Builtins named in `PUBLIC` (`hub.health`, `hub.pair`) run without a grant. Every other method needs
      `grant != null` and the module id in the grant, else -32003.
    - OpenRPC params are a by-name list: the hub builds an object schema from `params[]` (`required` flags) and checks it.

- [ ] **Step 1: Write `SchemaTest`**
  - `typeMismatch` (string vs integer → message mentions `params.key`).
  - `missingRequired`.
  - `enumRejects`.
  - `nestedOk`.
- [ ] **Step 2: Write `RpcHandlerTest`**
  - `callsModule`: `tv.key {key:"ok"}` → result `null` and the fake recorded the call.
  - `unknownMethod` → -32601.
  - `invalidParamsNotForwarded` → -32602 and no call recorded.
  - `notGranted` → -32003.
  - `publicBuiltinWithoutToken`: `hub.health` OK.
  - `notificationReturnsNull`.
  - `slowModuleTimesOutAlone`: a fake that sleeps 10 s with `x-aio-timeout-ms` 200 → -32002 within 1 s, while another
    module answers.
  - `foreignErrorCodeRewritten`: the module throws `AioError(-5,…)` → -32603.
  - `unavailableModule` → -32001.
- [ ] **Step 3:** run `./gradlew :app:testDebugUnitTest --tests '*hub*'`. Expected: FAIL to compile.
- [ ] **Step 4:** implement.
- [ ] **Step 5:** tests pass. Commit `aio-bridge: JSON-RPC handler with schema checks`.

### Task 3: `EventHub` and `hub.events`

**Files:**

- Create `hub/EventHub.kt`.
- Test `hub/EventHubTest.kt`.

**Interfaces:**

- `class EventHub(clock: () -> Long = System::currentTimeMillis)`, with:
  - `fun publish(topic: String, params: JSONObject)`;
  - `fun poll(topics: Set<String>, after: Long, waitMs: Long): Pair<Long, List<JSONObject>>`. Each item is
    `{method, params}`, the cursor is a global sequence number, and the call blocks on a monitor until a matching event
    or the timeout.
- Builtin `hub.events {topics: [string], after?: integer}` → `{cursor, events}`.
  - It filters topics to those whose module id is in `caller.grant`.
  - `waitMs` = 25000 (tests pass a smaller one).
- `RpcHandler` wires each module's `setEventSink` to `eventHub.publish("$id.$event", params)`.

- [ ] **Step 1: Write the tests**
  - `returnsBuffered`.
  - `blocksUntilPublish` (publish from another thread after 100 ms → returns within 500 ms).
  - `timeoutReturnsEmpty`.
  - `resumesFromCursor`.
  - `dropsOlderThan60s` (fake clock).
  - `keeps100PerTopic`.
  - `filtersUngrantedTopics` (through `RpcHandler`).
- [ ] **Step 2:** red. **Step 3:** implement. **Step 4:** green. **Step 5:** commit `aio-bridge: event long-poll`.

### Task 4: Tokens and plugin pairing

**Files:**

- Create:
  - `hub/TokenStore.kt`
  - `hub/Pairing.kt`
- Test:
  - `TokenStoreTest.kt`
  - `PairingTest.kt`

**Interfaces:**

- `interface KeyValue { fun get(k: String): String?; fun put(k: String, v: String?) ; fun keys(): Set<String> }`, plus
  `MemoryKeyValue` (test) and `PrefsKeyValue(SharedPreferences)`.
- `data class Grant(val id: String, val name: String, val origin: String?, val modules: Set<String>, val created: Long)`
- `class TokenStore(kv: KeyValue)`, with:
  - `fun issue(name, origin, modules): String` (returns the raw token);
  - `fun check(token: String?, origin: String?): Grant?`;
  - `fun list(): List<Grant>`;
  - `fun revoke(id: String)`.
- `class Pairing(tokens: TokenStore, prompt: (Request) -> Unit)`, with:
  - `fun request(name, origin, modules, waitMs = 60000): String?` (blocks until approved/denied/timeout);
  - `fun approve(reqId)`, `fun deny(reqId)`, `fun pending(): List<Request>`.
  - `data class Request(val id: String, val name: String, val origin: String?, val modules: Set<String>)`
- Builtin `hub.pair {name: string (1..40), modules: [string]}` → `{token}`, or error -32003 "denied" / "timed out".

- [ ] **Step 1: Write the tests**
  - `issueThenCheck`.
  - `rejectsOtherOrigin`.
  - `revokedFails`.
  - `storesOnlyHash` (no raw token in kv values).
  - `approveReturnsToken` (approve from another thread).
  - `denyReturnsNull`.
  - `timeoutReturnsNull`.
- [ ] **Steps 2–5:** red → implement → green → commit `aio-bridge: plugin tokens and pairing`.

### Task 5: HTTP front door

**Files:**

- Modify `core/BridgeServer.kt`, renamed in place to serve only `/rpc`.
- Create `hub/HttpFront.kt` (pure logic: `fun respond(method, host, origin, auth, body): Resp`).
- Delete `core/Router.kt` and `RouterTest.kt`.
- Test `hub/HttpFrontTest.kt`.

**Interfaces:**

- `data class Resp(val status: Int, val json: String?)`
- `HttpFront(rpc: RpcHandler, tokens: TokenStore)`:
  - `OPTIONS` → 204.
  - Host not allowed → 403.
  - `POST /rpc` → 200 with JSON, or 204 for a notification.
  - Anything else → 404 `{"error":"use POST /rpc"}`.
- Server headers:
  - `Access-Control-Allow-Origin: *`
  - `Access-Control-Allow-Headers: Authorization, Content-Type`
  - `Access-Control-Allow-Methods: POST, OPTIONS`
  - `Cache-Control: no-store`
- NanoHTTPD: read the body with `parseBody` into a map (`postData`). Each long-poll holds a thread, so use a cached
  thread pool runner (`setAsyncRunner` with a bounded pool of 32).

- [ ] **Step 1: Write the tests**
  - `rejectsForeignHost`.
  - `rpcRoundTrip`.
  - `bearerParsed` (an `Authorization: Bearer abc` header reaches the TokenStore check).
  - `getIs404`.
- [ ] **Steps 2–5:** red → implement → green → commit `aio-bridge: /rpc front door, host check`.

### Task 6: TV as an aio/1 module

**Files:**

- Create `tv/TvRpcModule.kt`.
- Replace `TvModule.kt`. Keep `TvLink`, `TvInfo` and `TvKeys`; remove the REST handler.
- Modify `TvController.kt` to notify on state change.
- Test `tv/TvRpcModuleTest.kt`, replacing `TvModuleTest.kt` and porting its cases.

**Interfaces:**

- `class TvRpcModule(link: () -> TvLink?, tvName: () -> String?, disconnect: () -> Unit, connect: () -> Unit) : Module`,
  with id `tv`.
- Methods:
  - `key {key: enum TvKeys}` → `null`. It reconnects, waits for CONNECTING up to 1500 ms, then sends. Errors:
    AioError 2 `not_paired`, AioError 1 `tv_unreachable`.
  - `status` → `{paired, connected, name}`.
  - `connect` → `null`.
  - `disconnect` → `null`.
- Event `state {paired, connected, name}`: emitted whenever the status changes. `TvController` invokes a
  `statusChanged` callback from the session state setter and from connect/disconnect/forget.

- [ ] **Step 1:** port every `TvModuleTest` case to RPC form (`key` maps to its code; `status` includes paired/connected;
      `onlyKeysReconnect`; `keyGivesUpBeforeThePluginDoes`; `disconnectedTvStaysPaired`). Add `manifestListsMethods` and
      `stateEventOnChange`.
- [ ] **Steps 2–5:** red → implement → green (the whole app suite) → commit `aio-bridge: TV speaks aio/1`.

### Task 7: External modules over Binder

**Files:**

- Create:
  - `hub/ModuleRegistry.kt`
  - `hub/BinderModule.kt`
  - `hub/Approvals.kt`
- Modify:
  - `AndroidManifest.xml`: the `<permission>` with signature protection, `<queries>` with the action, a
    `PACKAGE_*` receiver (registered at runtime in the service).
- Test `hub/ApprovalsTest.kt`.

**Interfaces:**

- `class Approvals(kv: KeyValue)`:
  - `fun state(pkg: String, certSha: String): State` (PENDING/ENABLED/DISABLED);
  - `fun set(pkg, certSha, enabled: Boolean)`.
  - Keyed by `"$pkg|$certSha"`, so a different cert means PENDING.
- `class ModuleRegistry(context, approvals, builtins: List<Module>)`, with:
  - `fun modules(): List<Module>` (built-ins plus enabled external modules);
  - `fun discovered(): List<Found>` (for the UI: id, package, label, state, conflict);
  - `fun rescan()`.
- `class BinderModule(context, component, manifest, onDied)`. It implements `Module`:
  - binds lazily;
  - `call` builds a JSON-RPC request and sends it through `IAioModule.call` on the executor;
  - it unbinds after 60 s with no calls while no long-poll is waiting on its topics, using a `wanted()` callback from
    `EventHub`;
  - on binder death, `available = false` until the next bind.
- The manifest id must match `^[a-z][a-z0-9_]*$`, must not be `rpc`, `hub` or `tv`, and must be unique. Otherwise the
  entry is listed as a conflict.

- [ ] **Step 1: `ApprovalsTest`**
  - `newIsPending`.
  - `enabledSticks`.
  - `newCertIsPendingAgain`.
- [ ] **Steps 2–4:** red → implement (Binder parts are verified on the phone in Task 11) → green.
- [ ] **Step 5:** commit `aio-bridge: external modules over Binder`.

### Task 8: AIO Bridge screens

**Files:**

- Modify:
  - `MainActivity.kt`
  - `core/BridgeService.kt` (owns registry, tokens, pairing, event hub, server; posts pairing notifications with
    Allow/Deny actions)
- Create:
  - `hub/PairingReceiver.kt` (non-exported, notification actions)
  - `src/debug/.../DebugApproveReceiver.kt` (exported, `android:permission="android.permission.DUMP"`, so only adb can
    send it: approves a pending pairing or enables a module by id, for unattended tests)

**Behaviour:**

- The main screen shows three sections:
  - **TV**: the existing pairing UI.
  - **Modules**: each module with its status and an Enable/Disable switch.
  - **Glasses apps**: each paired plugin with its name, origin and modules, plus Revoke.
- Pairing requests also show an in-app dialog when the app is open.
- No new dependencies. Use plain Android views like the current screen.

- [ ] **Step 1:** implement. **Step 2:** `./gradlew assembleDebug` OK. **Step 3:** commit
      `aio-bridge: module and plugin management screens`.

### Task 9: Sample battery module

**Files:**

- Create `aio-bridge/samples/battery/` (an application module `:samples:battery`, applicationId
  `com.mosherif.aiobridge.samples.battery`):
  - `BatteryModule.kt` (extends `AioModuleService`)
  - `res/raw/aio_module.json`
  - `AndroidManifest.xml`
- Test `BatteryManifestTest.kt`: the manifest parses, id `battery`, has method `level` and event `changed`.

**Behaviour:**

- `level` → `{percent: integer 0..100, charging: boolean}`.
- `changed` is emitted from an `ACTION_BATTERY_CHANGED` receiver registered in `onSubscribed`, only when the percent or
  charging state changes.

- [ ] **Steps:** test red → implement → green → `assembleDebug` → commit `aio-bridge: sample battery module`.

### Task 10: `aio-client` and the TV Remote plugin migration

**Files:**

- Create:
  - `plugins/aio-client/aio-client.ts`
  - `plugins/aio-client/aio-client.test.ts`
  - `plugins/aio-client/README.md`
- Modify:
  - `plugins/tv-remote/src/bridge.ts`, `bridge.test.ts`, `client.ts`, `main.ts`, `screen.ts` (+ test)
  - `plugins/tv-remote/vite.config.ts`, adding `server.fs.allow: [".."]` if the import needs it

**Interfaces:**

- `class AioClient(opts: {name: string; modules: string[]; store: {get(k): Promise<string|null>; set(k, v): Promise<void>}; url?: string; fetch?: typeof fetch})`, with:
  - `call<T>(method, params?, timeoutMs = 2000): Promise<T>`. It throws `AioRpcError {code, message, data}`. On -32003
    it clears the token.
  - `pair(onWaiting: () => void): Promise<void>`.
  - `events(topics, onEvent, signal)`, a long-poll loop that retries with a 1 s backoff on network errors.
- `bridge.ts`:
  - `tvStatus()` → `call("tv.status")`;
  - `disconnect()` / `connect()` → `call`;
  - `KeyClient` sends `call("tv.key", {key})`.
- Errors: the network failing → `bridge_down`; -32003 → re-pair; TV code 2 → `not_paired`; TV code 1 →
  `tv_unreachable`.
- `main.ts`:
  - replaces the 2 s poll with `events(["tv.state"])`;
  - shows "Tap Allow on your phone" while pairing;
  - stores the token through the Even SDK's local storage (`bridge.setLocalStorage` / `getLocalStorage`; check the SDK
    `.d.ts`).

- [ ] **Step 1: Client tests** with a fake fetch:
  - `callSendsEnvelopeAndBearer`.
  - `rpcErrorThrown`.
  - `authErrorClearsToken`.
  - `pairStoresToken`.
  - `eventsLoopPassesCursor`.
- [ ] **Step 2:** update the plugin tests for the new error mapping.
- [ ] **Steps 3–5:** red → implement → green (`npx vitest run` in both folders, `tsc`, `npm run build`) → commit
      `tv-remote: talk aio/1 through aio-client`.

### Task 11: Protocol docs and on-phone verification

**Files:**

- Create:
  - `protocol/aio-1.md`
  - `protocol/schemas/module-manifest.schema.json`
  - `protocol/schemas/rpc.schema.json`
  - `protocol/examples/*.json`
- Modify: `README.md` (root).

- [ ] **Step 1:** write the spec from the design doc's sections 1–3 as normative text (MUST/SHOULD), with the error
      table, manifest rules, pairing flow and examples.
- [ ] **Step 2:** on the phone (adb `192.168.4.59:38539`, forward tcp:8770):
  - install the hub and the battery sample;
  - enable the module with the debug receiver;
  - pair a curl "plugin" with the debug receiver approving;
  - call `rpc.discover`, `hub.health`, `battery.level`, `tv.status`, and `tv.key` (only `volup` then `voldown`, so the
    TV state is unchanged);
  - long-poll `hub.events` for `battery.changed`.
  - Expected: every call returns `result`. Wrong host → 403. Wrong token → -32003.
- [ ] **Step 3:** simulator check of the plugin: it pairs (auto-approved via adb) and shows the TV name.
- [ ] **Step 4:** commit `docs: aio/1 protocol spec`.
