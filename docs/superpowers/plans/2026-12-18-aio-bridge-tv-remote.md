# AIO Bridge + TV Remote Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An Android app (AIO Bridge) that pairs with a Chromecast with Google TV and exposes its remote keys on
`http://127.0.0.1:8770`, plus an Even Hub plugin (TV Remote) that turns G2 gestures into those key presses.

**Architecture:** AIO Bridge is a Kotlin app: a foreground service hosts a NanoHTTPD server whose router dispatches to
modules by path prefix; the TV module speaks Google's Android TV Remote protocol v2 (TLS + protobuf, ported from
tronikos/androidtvremote2). The plugin is a Vite + TypeScript web app using the Even Hub SDK, calling the bridge with
`fetch`.

**Tech Stack:** Kotlin, Gradle (wrapper), Jetpack Compose (one screen), NanoHTTPD 2.3.1, protobuf-javalite +
protobuf Gradle plugin, BouncyCastle `bcpkix-jdk18on` (self-signed cert), JUnit 4; TypeScript, Vite, Vitest,
`@evenrealities/even_hub_sdk`, `@evenrealities/evenhub-cli`, `@evenrealities/evenhub-simulator`.

**Spec:** `docs/superpowers/specs/2026-12-18-aio-bridge-tv-remote-design.md`

## Global Constraints

- Server binds `127.0.0.1:8770` only, never `0.0.0.0` (unless Task 3's gate triggers the token fallback).
- Every bridge response: `Access-Control-Allow-Origin: *`, `Cache-Control: no-store`, JSON body when it has one.
- Key names, exactly: `up, down, left, right, ok, back, home, playpause, volup, voldown` → keycodes
  `19, 20, 21, 22, 23, 4, 3, 85, 24, 25`, direction `SHORT = 3`.
- Error bodies, exactly: `{"error":"unknown_key"}` (404), `{"error":"not_paired"}` / `{"error":"tv_unreachable"}` (503).
- TV ports: pairing 6467, remote 6466. mDNS type `_androidtvremote2._tcp`.
- Ported protocol files keep the Apache-2.0 license and a `NOTICE`, and carry a "Ported from tronikos/androidtvremote2" header.
- TV module asks for no notification access and no microphone permission.
- Android package `com.mosherif.aiobridge`; plugin `package_id` `com.mosherif.tvremote`, name `TV Remote`.
- Windows study PC: run Gradle as `.\gradlew.bat`; run installs in his PowerShell, not the device shell. Don't create
  tool folders under `%LOCALAPPDATA%`/`%APPDATA%` (app-private there); use `C:\tools\`.
- Format: Kotlin with ktlint defaults (Android Studio style), TS with Prettier.
- Commit messages end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.

## Review Focus

1. **TV off or asleep, then back on**: `/tv/key/*` returns 503 `tv_unreachable` while down and works again within
   ~30 s of the TV returning, without touching the phone. Test: Task 6 `BackoffTest` + Task 7 manual step.
2. **TV forgot the pairing (factory reset / cleared on TV)**: TLS failure → `/tv/status` `paired:false`, plugin shows
   "Pair your TV in AIO Bridge", no reconnect storm. Test: Task 6 `RemoteSessionTest.tlsFailureMarksUnpaired`.
3. **Rapid gestures**: five swipes in a second arrive at the TV in order, none duplicated. Test: Task 8
   `client.test.ts` "sends keys sequentially".
4. **Mistyped pairing code**: wrong 6-hex code is rejected locally (digest check) with "Code doesn't match, try again",
   and the user can retype without restarting pairing. Test: Task 4 `PairingSecretTest.wrongCodeRejected`.
5. **Samsung kills the bridge**: plugin shows "Bridge not running – open AIO Bridge" instead of hanging (fetch timeout
   2 s). Test: Task 8 `client.test.ts` "health timeout".

---

### Task 0: Toolchain on the study PC

**Files:** none in repo.

- [ ] **Step 1: Install JDK 17** — in his PowerShell: `winget install --id Microsoft.OpenJDK.17 -e`.
  Verify: new terminal, `java -version` → `17.x`.
- [ ] **Step 2: Android command-line tools** — download "Command line tools only (Windows)" from
  https://developer.android.com/studio#command-line-tools-only, unzip so the path is
  `C:\tools\android-sdk\cmdline-tools\latest\bin\sdkmanager.bat`. Then
  `setx ANDROID_HOME C:\tools\android-sdk`.
- [ ] **Step 3: SDK packages** — `& "C:\tools\android-sdk\cmdline-tools\latest\bin\sdkmanager.bat" "platform-tools" "platforms;android-36" "build-tools;36.0.0"`
  and accept licenses (`--licenses`). Verify: `C:\tools\android-sdk\platforms\android-36` exists.
- [ ] **Step 4: Gradle for the one-time wrapper** — unzip the latest Gradle binary zip from https://gradle.org/releases/
  to `C:\tools\gradle`. Used only in Task 1 Step 1.
- [ ] **Step 5: Plugin tools** — `npm i -g @evenrealities/evenhub-cli @evenrealities/evenhub-simulator`.
  Verify: `evenhub --help`, `evenhub-simulator --help`.

### Task 1: AIO Bridge skeleton — router, server, service, `/health`

**Files:**
- Create: `aio-bridge/` Gradle project (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`,
  `gradle/wrapper/*`, `gradlew.bat`, `.gitignore`), minSdk 26, targetSdk 36.
- Create: `app/src/main/java/com/mosherif/aiobridge/core/Router.kt`, `core/BridgeServer.kt`,
  `core/BridgeService.kt`, `core/BootReceiver.kt`, `MainActivity.kt`, `AndroidManifest.xml`
- Test: `app/src/test/java/com/mosherif/aiobridge/core/RouterTest.kt`

**Interfaces:**
- Produces:
  - `data class BridgeResponse(val status: Int, val json: String? = null)`
  - `interface BridgeModule { val name: String; fun handle(method: String, path: String): BridgeResponse? }` —
    `path` is relative to `/<name>` (e.g. `/key/ok`); `null` means "not mine" → 404.
  - `class Router(modules: List<BridgeModule>, version: String) { fun route(method: String, path: String): BridgeResponse }`
  - `BridgeServer(router: Router, host: String = "127.0.0.1", port: Int = 8770)` extends `NanoHTTPD`, adds the two
    global headers, answers `OPTIONS` with 204 + `Access-Control-Allow-Methods: GET, POST, OPTIONS` and
    `Access-Control-Allow-Headers: Authorization`.
  - `BridgeService` (foreground service, notification "AIO Bridge running") owns the server and the module list
    (`Modules.all(context)` — a single `listOf(...)`, empty in this task).

- [ ] **Step 1: Scaffold** — write the Gradle files by hand (latest stable AGP and Kotlin), then run
  `C:\tools\gradle\bin\gradle.bat wrapper` once in `aio-bridge/`. `.\gradlew.bat assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 2: Write failing `RouterTest`**

```kotlin
@Test fun health() {
    val r = Router(emptyList(), "0.1.0").route("GET", "/health")
    assertEquals(200, r.status)
    assertEquals("""{"ok":true,"version":"0.1.0","modules":[]}""", r.json)
}
@Test fun dispatchesByPrefix() {
    val m = object : BridgeModule { override val name = "tv"
        override fun handle(method: String, path: String) = if (path == "/status") BridgeResponse(200, "{}") else null }
    assertEquals(200, Router(listOf(m), "x").route("GET", "/tv/status").status)
    assertEquals(404, Router(listOf(m), "x").route("GET", "/tv/nope").status)
    assertEquals(404, Router(listOf(m), "x").route("GET", "/media/x").status)
}
```

- [ ] **Step 3: Run** `.\gradlew.bat testDebugUnitTest` → FAIL (unresolved `Router`).
- [ ] **Step 4: Implement** `Router`, `BridgeServer`, `BridgeService`, `BootReceiver`, `MainActivity` (one Compose
  screen: "AIO Bridge running on 127.0.0.1:8770", Start button; Android 13+ asks `POST_NOTIFICATIONS`). Pick the
  foreground service type that Android 15 still allows from `BOOT_COMPLETED` (check
  https://developer.android.com/about/versions/15/behavior-changes-15#fgs-boot-completed; `specialUse` with a
  `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` is the expected choice). JSON via `org.json`.
- [ ] **Step 5: Run** tests → PASS. `.\gradlew.bat assembleDebug` → APK in `app/build/outputs/apk/debug/`.
- [ ] **Step 6: Manual** — `adb install -r app\build\outputs\apk\debug\app-debug.apk`, open, Start; then
  `adb shell curl -s http://127.0.0.1:8770/health` → `{"ok":true,...}`.
- [ ] **Step 7: Commit** `aio-bridge: router, localhost server, foreground service`.

### Task 2: TV Remote plugin skeleton — health check + gesture log

**Files:**
- Create: `plugins/tv-remote/` (`package.json`, `vite.config.ts`, `tsconfig.json`, `index.html`, `app.json`,
  `src/main.ts`, `src/bridge.ts`), `.prettierrc`
- Test: `plugins/tv-remote/src/bridge.test.ts`

**Interfaces:**
- Produces: `const BRIDGE = "http://127.0.0.1:8770"`;
  `async function health(fetchFn = fetch, timeoutMs = 2000): Promise<{ ok: boolean; modules: string[] } | null>`
  (null on error or timeout, via `AbortController`).
- `app.json`: `package_id` `com.mosherif.tvremote`, `name` `TV Remote`, `permissions: [{ name: "network", desc:
  "Talks to AIO Bridge on this phone", whitelist: ["http://127.0.0.1:8770"] }]`, `min_sdk_version` = installed SDK.

- [ ] **Step 1: Scaffold** with Vite vanilla-ts; add SDK, Vitest, Prettier. Read the SDK's `.d.ts` for the exact
  bridge bootstrap, `createStartUpPageContainer`, `textContainerUpgrade`, `onEvenHubEvent`, `OsEventTypeList`,
  `eventSource` names; use those everywhere below.
- [ ] **Step 2: Failing test** — `health` returns `{ok:true,modules:["tv"]}` for a stub fetch that resolves that
  JSON; returns `null` when the stub rejects; returns `null` when the stub never resolves (fake timers, 2000 ms).
- [ ] **Step 3: Run** `npx vitest run` → FAIL. **Step 4: Implement** `health`. **Step 5: Run** → PASS.
- [ ] **Step 6: `main.ts`** — one capture text container showing `Bridge: OK (tv)` or `Bridge: not reachable`, plus
  the last 3 raw events as `<type> src=<eventSource>` (spike instrumentation, removed in Task 8).
- [ ] **Step 7: Manual in simulator** — `npm run dev`, `evenhub-simulator http://localhost:5173` → text renders.
- [ ] **Step 8: Commit** `tv-remote: plugin skeleton with bridge health check`.

### Task 3: GATE — spike on the real phone and glasses

No code. Record results in `docs/spike-results.md` and commit. **Stop and report to Mostafa before Task 4.**

- [ ] **Step 1: Localhost reachable** — bridge running (Task 1), plugin loaded on glasses via
  `evenhub qr --url http://<pc-lan-ip>:5173`. Expected: `Bridge: OK`. If `not reachable`: try with the whitelist entry
  also as `http://localhost:8770`; if still blocked → **fallback branch**: add a task before Task 4 implementing the
  spec's Wi-Fi + token mode (bind Wi-Fi IP, `Authorization: Bearer <token>` checked in `Router`, token shown in
  `MainActivity`, entered once in plugin and stored in plugin storage) and get Mostafa's OK on it.
- [ ] **Step 2: Gestures** — tap, double tap, swipe up, swipe down, long press on each temple and the R1 ring (if he
  has one). Record which arrive, their `eventSource`, and which swipe direction maps to SCROLL_TOP. If long press or
  double tap doesn't arrive, report; the gesture table must change.
- [ ] **Step 3: Phone facts** — Samsung model and Android version (Settings → About phone); set Battery →
  Unrestricted for AIO Bridge; reboot, confirm `adb shell curl` `/health` works without opening the app.
- [ ] **Step 4: Private beta install** — `npm run build`; `evenhub pack app.json dist -o tv-remote.ehpk`;
  `evenhub create` / `upload` / `promote --to beta`; `evenhub testers add` his account (he signs in himself). Expected:
  installs from Even Hub with the PC's dev server stopped. If impossible: note it; Task 9 uses the spec fallback
  (bridge serves `/plugin/`).
- [ ] **Step 5: Commit** `docs: spike results`.

### Task 4: Pairing crypto — client cert + secret

**Files:**
- Create: `app/src/main/java/com/mosherif/aiobridge/tv/CertStore.kt`, `tv/PairingSecret.kt`, `NOTICE`, `LICENSE-APACHE`
- Test: `app/src/test/java/com/mosherif/aiobridge/tv/PairingSecretTest.kt`, `tv/CertStoreTest.kt`,
  `app/src/test/resources/pairing-vector.json`

**Interfaces:**
- Produces:
  - `class CertStore(dir: File) { fun loadOrCreate(): KeyStore /* "client" alias, password "" */; fun clear() }` —
    RSA 2048, e=65537, CN/SAN = `"AIO Bridge"`, CA true pathLen 0, serial 1000, 10 years, SHA256withRSA, via
    BouncyCastle; persisted as PKCS12 in `dir/client.p12`.
  - `object PairingSecret { fun compute(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray }` —
    throws `InvalidCodeException` if code isn't 6 hex chars or `digest[0] != code[0..2].toInt(16)`.
  - `fun minimalBytes(x: BigInteger): ByteArray` — unsigned big-endian, no leading `0x00`.

- [ ] **Step 1: Test vector** — generate `pairing-vector.json` with a throwaway Python script (outside the repo) using
  two fixed RSA keys and `hashlib.sha256(B(cm)+B(ce)+B(sm)+B(se)+bytes.fromhex(code[2:]))`, `B` as in
  androidtvremote2 `_int_to_bytes`; pick the code so `code[0:2]` equals the digest's first byte. Store moduli,
  exponents, code, and expected digest hex.
- [ ] **Step 2: Failing tests**
  - `vectorMatches`: `compute(...)` hex == vector digest.
  - `wrongCodeRejected`: same keys, code with a different first byte → `InvalidCodeException`.
  - `badFormatRejected`: `"12345"`, `"GGGGGG"` → `InvalidCodeException`.
  - `minimalBytesStripsSign`: `minimalBytes(BigInteger("80", 16))` → `[0x80]`; `minimalBytes(65537)` → `[1,0,1]`.
  - `CertStoreTest.persists`: `loadOrCreate()` twice in a temp dir → same certificate; `clear()` then load → different.
- [ ] **Step 3: Run** → FAIL. **Step 4: Implement.** **Step 5: Run** → PASS.
- [ ] **Step 6: Commit** `tv: pairing secret and client certificate`.

### Task 5: Protocol messages and framing

**Files:**
- Create: `app/src/main/proto/polo.proto`, `app/src/main/proto/remotemessage.proto` (copied from
  androidtvremote2, `option java_package = "com.mosherif.aiobridge.tv.proto"`), `tv/Framing.kt`, `tv/Messages.kt`
- Test: `app/src/test/java/com/mosherif/aiobridge/tv/FramingTest.kt`, `tv/MessagesTest.kt`

**Interfaces:**
- Produces:
  - `object Framing { fun write(out: OutputStream, msg: MessageLite); fun <T> read(input: InputStream, parser: Parser<T>): T }`
    (varint length prefix = `writeDelimitedTo` / `parseDelimitedFrom`; `read` throws `EOFException` on close).
  - `object Messages`:
    - `pairingRequest(clientName: String): OuterMessage` (service `"atvremote"`), `options()`, `configuration()`,
      `secret(bytes: ByteArray)` — all `protocol_version=2`, `status=STATUS_OK`, role INPUT, encoding HEXADECIMAL len 6.
    - `const val ACTIVE = 1 or 2 or 32 or 64 or 512` (PING, KEY, POWER, VOLUME, APP_LINK)
    - `reply(msg: RemoteMessage): RemoteMessage?` — `remote_configure` → configure with `code1 = ACTIVE and msg.code1`,
      device_info `{unknown1=1, unknown2="1", package_name="atvremote", app_version="1.0.0"}`; `remote_set_active` →
      set_active `{active = ACTIVE}`; `remote_ping_request` → ping_response `{val1 = req.val1}`; else `null`.
    - `key(code: Int): RemoteMessage` — `remote_key_inject{key_code, direction=SHORT}`.

- [ ] **Step 1: Failing tests** — `FramingTest.roundTrip` (write 3 messages to a `ByteArrayOutputStream`, read all 3
  back equal; a 300-byte message uses a 2-byte prefix); `MessagesTest.pingEchoesVal1` (val1=42 → response val1=42);
  `configureMasksFeatures` (TV code1 = `2 or 1` → reply code1 = 3); `keyIsShort` (`key(23)` → direction 3);
  `unknownMessageNoReply`.
- [ ] **Step 2: Run** → FAIL. **Step 3:** add protobuf Gradle plugin (javalite), copy protos, implement.
  **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `tv: protobuf messages and framing`.

### Task 6: TV connections — pairing client, remote session, reconnect

**Files:**
- Create: `tv/Tls.kt`, `tv/PairingClient.kt`, `tv/RemoteSession.kt`, `tv/Backoff.kt`
- Test: `tv/BackoffTest.kt`, `tv/RemoteSessionTest.kt`

**Interfaces:**
- Consumes: `CertStore`, `PairingSecret`, `Framing`, `Messages`.
- Produces:
  - `object Tls { fun socket(host: String, port: Int, keys: KeyStore, timeoutMs: Int = 5000): SSLSocket }` — trust-all
    TrustManager (server cert not validated, per protocol), client KeyManager from `keys`.
  - `class PairingClient(keys: KeyStore) { fun start(host: String) /* TV shows code */; fun finish(code: String) /* throws InvalidCodeException, PairingFailed */; fun cancel() }`
    — 10 s timeout per step; server public key from `session.peerCertificates[0]`.
  - `enum class TvState { NOT_PAIRED, CONNECTING, CONNECTED, UNREACHABLE }`
  - `class RemoteSession(host: String, keys: KeyStore, connect: (String, Int, KeyStore) -> Socket = Tls::socket) {
     val state: StateFlow<TvState>; fun start(); fun stop(); fun send(keyCode: Int): Boolean /* false if not CONNECTED */ }`
    — reader thread answers via `Messages.reply`; ready on `remote_start`; one writer lock so sends stay ordered;
    `SSLException` on connect/handshake → `NOT_PAIRED` and stop retrying; other I/O errors → `UNREACHABLE` and retry
    with `Backoff`.
  - `class Backoff { fun next(): Long; fun reset() }` — 100 ms doubling, cap 30 000 ms.

- [ ] **Step 1: Failing tests** — `BackoffTest`: sequence 100, 200, 400 … capped at 30000; `reset()` → 100.
  `RemoteSessionTest` with a fake `connect` returning a piped socket pair driven by the test:
  `handshakeThenConnected` (test sends configure, set_active, remote_start → state CONNECTED, replies received);
  `answersPing`; `sendWritesKeyInject` (`send(23)` → test reads key_inject 23 SHORT);
  `sendFalseWhenNotConnected`; `tlsFailureMarksUnpaired` (fake connect throws `SSLHandshakeException` → NOT_PAIRED,
  connect not called again within 1 s); `ioFailureRetries` (throws `ConnectException` twice then succeeds → CONNECTED).
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS.
- [ ] **Step 5: Manual on the TV** — temporary debug button in `MainActivity` with a hardcoded TV IP: pair (code shown
  on TV, typed in), then send DPAD_DOWN → TV focus moves. (Spike check 3.) Remove the debug button after.
- [ ] **Step 6: Commit** `tv: pairing client and remote session`.

### Task 7: TV module — routes, discovery, pairing screen

**Files:**
- Create: `tv/TvModule.kt`, `tv/TvKeys.kt`, `tv/TvDiscovery.kt`, `tv/TvPrefs.kt`, `ui/TvScreen.kt`
- Modify: `core/BridgeService.kt` (`Modules.all` → `listOf(TvModule(...))`), `MainActivity.kt` (show `TvScreen`)
- Test: `tv/TvModuleTest.kt`

**Interfaces:**
- Consumes: `BridgeModule`, `BridgeResponse`, `RemoteSession`, `TvState`, `PairingClient`, `CertStore`.
- Produces:
  - `object TvKeys { val codes: Map<String, Int> }` — the Global Constraints map.
  - `class TvModule(val session: () -> RemoteSession?, val tvName: () -> String?) : BridgeModule` with `name = "tv"`:
    `GET /status` → `{"paired":…,"connected":…,"name":…}`; `POST /key/{key}` → 204 / 404 `unknown_key` /
    503 `not_paired` (no session or NOT_PAIRED) / 503 `tv_unreachable` (CONNECTING, UNREACHABLE, or `send` false).
  - `TvPrefs` (SharedPreferences): paired host + name; `TvDiscovery`: `NsdManager` browse `_androidtvremote2._tcp`,
    emits `(name, host)` list.
  - `TvScreen`: list discovered TVs + "Enter IP" field fallback; tap → `PairingClient.start` → code field →
    `finish`; on `InvalidCodeException` show "Code doesn't match, try again" and keep the field; shows paired name,
    state, "Forget TV" (`CertStore.clear()` + prefs clear + session stop).

- [ ] **Step 1: Failing tests** (`TvModuleTest`, fake session):
  `statusUnpaired` → `{"paired":false,"connected":false,"name":null}`; `keyOk` (CONNECTED) → 204 and fake got 23;
  `unknownKey` → 404 `{"error":"unknown_key"}`; `notPaired` → 503 `not_paired`; `unreachable` (UNREACHABLE) → 503
  `tv_unreachable`; `getOnKeyIs404` (only POST sends); every key name maps to its constraint keycode.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS.
- [ ] **Step 5: Manual** — fresh install: discover TV, pair, `adb shell curl -s -X POST http://127.0.0.1:8770/tv/key/down`
  → TV moves. Turn TV off at the wall → status `connected:false`, key → 503 `tv_unreachable`; power on → works again
  within ~30 s (Review Focus 1). Forget TV → `paired:false`.
- [ ] **Step 6: Commit** `tv: module routes, discovery and pairing screen`.

### Task 8: Plugin — remote screen, gestures, menu, errors

**Files:**
- Create: `plugins/tv-remote/src/keymap.ts`, `src/client.ts`, `src/screen.ts`
- Modify: `src/main.ts` (replace spike instrumentation), `src/bridge.ts`
- Test: `src/keymap.test.ts`, `src/client.test.ts`

**Interfaces:**
- Consumes: `health`, `BRIDGE`; SDK names recorded in Task 2/3.
- Produces:
  - `type Gesture = "tap" | "double" | "up" | "down" | "long"`; `type Mode = "vertical" | "horizontal"`;
    `type Source = "temple" | "ring"`.
  - `function keyFor(g: Gesture, mode: Mode, src: Source): string | "menu" | null` —
    temple: up/down → `up`/`down` (vertical) or `left`/`right` (horizontal; which of SCROLL_TOP/BOTTOM is left comes
    from Task 3's calibration); ring: up/down → always `left`/`right`; tap → `ok`; double → `back`; long → `"menu"`.
  - `const MENU = ["Switch ↕/↔", "Home", "Play/Pause", "Vol +", "Vol −", "Exit"] as const`
  - `class KeyClient(fetchFn = fetch) { send(key: string): Promise<"ok" | "unknown_key" | "not_paired" | "tv_unreachable" | "bridge_down"> }`
    — sends `POST ${BRIDGE}/tv/key/${key}` one at a time through an internal promise queue; 2 s timeout → `bridge_down`.
  - `function render(s: { tvName: string | null; mode: Mode; last: string; error: string | null }): string` — the
    spec's screen text; errors: `Bridge not running – open AIO Bridge`, `Pair your TV in AIO Bridge`, `TV offline`.

- [ ] **Step 1: Failing tests**
  - `keymap.test.ts`: full table for both modes × both sources; `long` → `"menu"`.
  - `client.test.ts`: "sends keys sequentially" (stub fetch resolves out of order with delays; recorded call starts
    are in send order and each starts after the previous resolves, 5 sends → 5 calls); maps 204/404/503 bodies to the
    result strings; "health timeout" (never-resolving fetch → `bridge_down` after 2000 ms, fake timers).
  - `render` snapshot for connected, each error, horizontal mode.
- [ ] **Step 2: Run** `npx vitest run` → FAIL. **Step 3: Implement**, then wire `main.ts`: remote screen (text
  container, capture on) ↔ menu (list container from `MENU`, rebuilt to open/close; tap runs item and returns;
  double tap closes); poll `/tv/status` every 3 s only while an error shows. **Step 4: Run** → PASS.
- [ ] **Step 5: Manual on glasses** — every row of the spec's gesture table moves the TV as stated; menu items work;
  stop AIO Bridge (`adb shell am force-stop com.mosherif.aiobridge`) → "Bridge not running" within 2 s (Review Focus 5).
- [ ] **Step 6: Commit** `tv-remote: gestures, menu and error states`.

### Task 9: Release for everyday use + README

**Files:**
- Create: `README.md` (repo root: what each part is, build/install commands, Samsung Battery → Unrestricted step,
  pairing steps, port/API table)
- Modify: `plugins/tv-remote/app.json` (version `1.0.0`), `aio-bridge/app/build.gradle.kts` (versionName `1.0.0`)

- [ ] **Step 1:** `.\gradlew.bat testDebugUnitTest assembleDebug` → all PASS; `adb install -r` the APK.
- [ ] **Step 2:** `npx vitest run` → PASS; `npm run build`; `evenhub pack app.json dist -o tv-remote.ehpk`;
  upload + promote to beta (or the `/plugin/` fallback from Task 3 Step 4).
- [ ] **Step 3: End-to-end** — reboot phone, don't open AIO Bridge, open TV Remote on the glasses, navigate to and
  play a YouTube video using only gestures.
- [ ] **Step 4: Commit** `release 1.0.0 + README`.
