# Pair Picker and QR Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** AIO Bridge's PC Stats and Agent notifications panels pair by tapping a found PC or scanning a QR from the PC's
`/pair` page, with no typing, and a paired PC's re-offers never change the panel's on/off switch.

**Architecture:** Offers from unpaired PCs are held in an in-memory found list (reply 202, so the PC keeps offering);
offers from the paired PC update url/token silently (200). Each PC app serves a local-only `/pair` page that draws a QR
(vendored qrcode-generator) with an `aiobridge:pair?...` payload; AIO Bridge scans it with Google's code scanner.

**Tech Stack:** Node 24 CommonJS + `node:test` (aio-server, even-agent); Kotlin + NanoHTTPD + JUnit + Play Services code
scanner (AIO Bridge).

**Spec:** `docs/superpowers/specs/2026-12-21-pair-picker-qr-design.md` (builds on
`docs/superpowers/specs/2026-12-21-tailnet-auto-pairing-design.md`)

## Global Constraints

- Work in worktree `C:\develop\repo\mosherif-labs\even-labs-tailnet` (branch `tailnet-pairing`) and
  `C:\develop\repo\even-agent` (branch `tailnet-pairing`). Never use `C:\develop\repo\mosherif-labs\even-labs` (another
  session). Never push or merge.
- Offer replies: 200 = paired PC (url/token saved if changed, on/off untouched); 202 = held in the found list.
  `tailnet.js` acks only 200; acks expire after **10 minutes** (`ACK_TTL_MS = 600000`).
- Found list: in memory, per panel (`pc`, `agent`), keyed by url, `{ host, url, token, seenAt }`; entries unseen for **3
  minutes** (`FOUND_TTL_MS = 180000`) drop off.
- Paired = url and token saved (any source). Same PC = offer url == saved url, or offer host == `paired_host` (typed
  setup without `paired_host`: url only).
- Only **Pair** and a QR scan switch a panel on. Forget clears url, token, `paired_host` (Agent: also off), with a
  confirm dialog like the TV's Forget.
- QR payload: `aiobridge:pair?app=<pc|agent>&url=<url-encoded http://ip:port>&token=<token>&host=<host>`.
- `/pair` and `/pair/qrcode.js`: answered only when the caller is the PC itself (loopback `127.0.0.1`/`::1` or any IPv4
  of the PC's own interfaces, `::ffff:` stripped); others 403 `not your device`; checked before the device check and the
  token check; no token needed.
- QR library: vendored **qrcode-generator** (Kazuhiko Arase, MIT) single file `qrcode.js`, license header kept, at
  `aio-server/lib/vendor/qrcode.js` (and copied to even-agent `lib/vendor/qrcode.js`). Downloaded once from the npm
  registry tarball `qrcode-generator@1.4.4` (Mostafa approves this download with the plan). aio-server stays without npm
  dependencies.
- aio-server `/pair` address picker: Tailscale (100.64.0.0/10 interface address) first, then non-internal LAN IPv4;
  default Tailscale, else first LAN. With `AIO_TAILNET=1` only the Tailscale address. even-agent: `HOST` only.
- Startup logs: aio-server `pair: open http://127.0.0.1:<port>/pair on this PC`; even-agent
  `pair: open http://<HOST>:<PORT>/pair on this PC`. tailnet mode changes logged (`tailnet: on, <n> devices` /
  `tailnet: unavailable, token only`), and the first non-200/202 offer reply per device
  (`tailnet: offer to <ip> got <code>`).
- Phone scanner: `com.google.android.gms:play-services-code-scanner`, QR format only; no Play Services → toast
  `Scanning needs Google Play services; use Enter manually`. Bad code → toast `That isn't an AIO Bridge pairing code`;
  other panel's code → `That code is for <Agent notifications|PC Stats>`.
- Panel copy: rows `<host> · <ip>` with **Pair**; empty list `Looking for your PC…` +
  `Start aio-server with AIO_TAILNET=1, or scan the QR from http://127.0.0.1:18795/pair on your PC.` (Agent:
  `Start even-agent with AIO_TAILNET=1, or scan the QR from http://<your PC's Tailscale IP>:18789/pair on your PC.`);
  paired `Paired with <paired_host or url host>` + **Forget**; **Scan QR code** button; **Enter manually** link (shows
  today's boxes + Save, which clears `paired_host`).
- Commits by path, message trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. JS: Prettier
  `--single-quote --print-width 120`. Kotlin like the surrounding code, LF for new files. Gradle: PowerShell with
  `$env:JAVA_HOME='C:\develop\tools\jdk17'; $env:ANDROID_HOME='C:\develop\tools\android-sdk'`, test filters need the
  `:app:` prefix.

## Review Focus

1. A paired PC re-offers while the panel is switched off → stays off. Test: Task 4 `paired PC update leaves on/off`.
2. Phone restart / Forget → the PC reappears in the list within 10 min without a PC restart. Test: Task 1
   `ack expires after 10 minutes`.
3. A QR for the other panel, or a QR from some other app (URL, Wi-Fi code) → clear toast, nothing saved. Test: Task 4
   `Qr.parse` cases.
4. `/pair` requested from another device on the LAN/tailnet → 403, token never served. Test: Task 2/3
   `pair refuses other callers`.
5. Two PCs offering at once → two rows; pairing one leaves the other listed. Test: Task 4 `found list keeps both`.

---

### Task 1: tailnet.js — ack expiry and transition logs (aio-server)

**Files:** Modify `aio-server/lib/tailnet.js`, `aio-server/test/tailnet.test.js`

**Interfaces:** Produces the same API as before (no signature change). `acked` becomes `Map<key, ackedAt>`.

- [ ] **Step 1: Failing tests:** `ack expires after 10 minutes` (200 → no post at +599999 ms, post again at +600001);
      `202 is not acked` (post returns 202 → next `offer()` posts again); `mode change is logged` (good → fail → fail
      logs `tailnet: unavailable, token only` once; → good logs `tailnet: on, 4 devices` once);
      `first bad reply per     device logged once` (two 500s → one `tailnet: offer to 100.118.44.69 got 500` line; a 202
      logs nothing).
- [ ] **Step 2: Run** `node --test test/tailnet.test.js` → FAIL.
- [ ] **Step 3: Implement** with the existing `now` and `log` seams.
- [ ] **Step 4: Run** `node --test` → all pass.
- [ ] **Step 5: Commit** `aio-server: tailnet acks expire, mode changes logged`.

### Task 2: aio-server `/pair` page

**Files:**

- Create: `aio-server/lib/pair.js`, `aio-server/lib/vendor/qrcode.js` (vendored, see Global Constraints),
  `aio-server/test/pair.test.js`
- Modify: `aio-server/server.js`, `aio-server/test/server.test.js`, `README.md` credits section (one line:
  qrcode-generator, MIT)

**Interfaces:**

- Produces (`lib/pair.js`, copied verbatim to even-agent in Task 3):
  - `isSelf(ip: string, interfaces = os.networkInterfaces()) -> boolean`
  - `pairAddresses({ port, tailnetOnly, interfaces = os.networkInterfaces() }) -> Array<{ label: 'Tailscale'|'Wi-Fi/LAN', url }>`
  - `pairPayload({ app, url, token, host }) -> string` (the Global Constraints payload, values `encodeURIComponent`)
  - `pairPage({ app, title, panel, host, token, addresses }) -> string` (HTML; embeds payloads per address, loads
    `/pair/qrcode.js`, a `<select>` when more than one address, dark page)
- `createHandler({ token, metrics, allowed, pair })` where `pair = { page: () => string, isSelf }` (optional; absent →
  `/pair` 404).

- [ ] **Step 1: Download** `qrcode-generator@1.4.4` from the npm registry tarball into a new empty scratch folder, take
      `qrcode.js`, read it (no code runs), copy to `aio-server/lib/vendor/qrcode.js` with its license header.
- [ ] **Step 2: Failing tests** (`pair.test.js`, fake interfaces object):
  - `isSelf`: true for `127.0.0.1`, `::1`, `::ffff:127.0.0.1`, an interface IPv4; false for `100.118.44.69`.
  - `pairAddresses`: Tailscale `100.84.78.41` first, LAN `192.168.1.20` second, internal skipped; `tailnetOnly` → only
    Tailscale; urls `http://<ip>:18795`.
  - `pairPayload` round-trip: `new URL(payload)` gives protocol `aiobridge:`, and `searchParams` app/url/token/host
    equal the inputs (url with `:` and `/` encoded).
  - `pairPage` contains each payload and `/pair/qrcode.js`.
  - server: `pair refuses other callers` (`pair.isSelf` → false → 403, body has no token); `/pair` from self → 200
    `text/html` without Authorization; `/pair/qrcode.js` → 200 `application/javascript`; `/v1/metrics` unchanged.
- [ ] **Step 3: Run** `node --test` → new tests FAIL.
- [ ] **Step 4: Implement** `lib/pair.js`, wire into `server.js` (`/pair` routes before `allowed` and the token check;
      `main` builds `pair.page` with `app: 'pc'`, `title: 'aio-server'`, `panel: 'PC Stats'`, host = `os.hostname()`,
      `tailnetOnly` = `AIO_TAILNET === '1'`; logs the pair line).
- [ ] **Step 5: Run** `node --test` → all pass. Smoke: `PORT=18796 node server.js`, curl `http://127.0.0.1:18796/pair` →
      200 HTML.
- [ ] **Step 6: Commit** `aio-server: /pair page with QR (local only)`.

### Task 3: even-agent `/pair`, tailnet copy, README

Repo `C:\develop\repo\even-agent`.

**Files:** Replace `lib/tailnet.js`, `test/tailnet.test.js` with Task 1's versions (header line kept); create
`lib/pair.js`, `lib/vendor/qrcode.js`, `test/pair.test.js` (copies of Task 2's); modify `server.js`,
`test/server.test.js`, `README.md`.

**Interfaces:** Consumes Task 2's `lib/pair.js` API. `createHandler` dep `pair = { page, isSelf }`.

- [ ] **Step 1: Failing tests** in `test/server.test.js`: `/pair` from self → 200 HTML without token; from
      `100.118.44.69` → 403; WebSocket and other routes unchanged.
- [ ] **Step 2: Run** `npm test` → new tests FAIL.
- [ ] **Step 3: Implement:** copies; `/pair` + `/pair/qrcode.js` before the device and token checks; page with
      `app: 'agent'`, `title: 'even-agent'`, `panel: 'Agent notifications'`, addresses =
      `[{ label: 'Tailscale', url:     http://<HOST>:<PORT> }]`; pair log line.
- [ ] **Step 4: README:** a short "AIO Bridge pairing" section: `AIO_TAILNET=1` in `ecosystem.config.js` `env` (or set
      it and `pm2 restart even-agent --update-env`), what it does, the `/pair` link.
- [ ] **Step 5: Run** `npm test` → all pass.
- [ ] **Step 6: Commit** `Pairing: /pair QR page, tailnet ack expiry, README`.

### Task 4: AIO Bridge pairing logic (pure, unit-tested)

**Files:** Create `aio-bridge/app/src/main/java/com/mosherif/aiobridge/pair/Pairing.kt`, `.../pair/Qr.kt`, tests
`.../test/.../pair/PairingTest.kt`, `QrTest.kt`.

**Interfaces:**

- Produces:
  - `data class Saved(val url: String, val pairedHost: String?)`
  - `object Pairing { fun samePc(saved: Saved?, offer: Offer): Boolean }` (null saved → false)
  - `class FoundList(private val now: () -> Long = System::currentTimeMillis) { fun put(offer: Offer); fun list(app: String): List<Offer>; fun remove(app: String, url: String); var onChange: (() -> Unit)? }`
    (TTL 180000 ms, applied on `list`; `put` of a known url refreshes it; `onChange` fires on add/remove/expiry seen by
    `list`)
  - `object Qr { fun parse(text: String, expectedApp: String): Check }` (uses `Offer`, `Check` from `Offers.kt`; `No`
    errors: `"not a pairing code"` (400) or `"code for <app>"` (409))

- [ ] **Step 1: Failing tests:**
  - `samePc`: same url → true; different url, offer host == pairedHost → true; typed (pairedHost null), different url,
    same host → false; null saved → false.
  - `paired PC update leaves on/off` is covered in Task 5's wiring; here: `found list keeps both` (two urls → two
    entries; remove one → one left), `entry expires after 3 minutes` (179999 ms present, 180001 gone, onChange fired),
    `put refreshes seenAt`.
  - `Qr.parse`: good pc code → Ok with fields; LAN url `http://192.168.1.20:18795` → Ok; agent code with expectedApp
    `pc` → No(409, "code for agent"); `https://example.com`, `WIFI:S:x;;`, bad url, 15-char token, token with trailing
    space → No(400); host cleaned and capped at 64 like `Offers`.
- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "*PairingTest" --tests "*QrTest"` → FAIL.
- [ ] **Step 3: Implement.** Reuse `Offers` helpers for token/host/url rules (make them `internal` if needed) rather
      than duplicating; QR url accepts any canonical IPv4.
- [ ] **Step 4: Run** the same → PASS; full `testDebugUnitTest` once.
- [ ] **Step 5: Commit** `AIO Bridge: pairing rules, found list, QR parser`.

### Task 5: AIO Bridge offer handling (200/202), Pair and Forget actions

**Files:** Modify `.../pair/OfferServer.kt` (apply returns the status), `.../core/BridgeService.kt` (replace
`applyOffer`), create `.../pair/PairStore.kt`, test `.../test/.../pair/PairStoreTest.kt`.

**Interfaces:**

- Consumes: Task 4's `Pairing`, `FoundList`, `Saved`.
- Produces:
  - `OfferServer(context, handle: (Offer) -> Int)`: replies `{"ok":true}` with the returned status (200 or 202).
  - `class PairStore(kv: (app: String) -> KeyValue, val found: FoundList, switch: (app: String, on: Boolean) -> Unit, changed: (app: String) -> Unit)`
    with `fun handle(offer: Offer): Int`, `fun pair(offer: Offer)`, `fun forget(app: String)`,
    `fun saved(app: String): Saved?` (null when url or token is blank). `KeyValue`, `PrefsKeyValue`, `MemoryKeyValue`
    are in `hub/KeyValue.kt`; keys per panel: `url`, `token`, `paired_host` (the keys `PcModule` / `AgentListener`
    read). `changed(app)` runs after url/token change so the panel's listener picks them up. `pair` sets `paired_host` =
    offer host, or `your PC` when blank.
  - `Bridge.pairing(context): PairStore` (singleton next to `Bridge.registry`): `kv` = `PrefsKeyValue` of prefs `pc` /
    `agent`; `switch` = pc → `registry.setBuiltinOn("pc", on)`, agent → `AgentListener.setOn(c, on)`; `changed` = agent
    → AgentListener's restart (make a public `reload(c)` if needed), pc → nothing (PcModule reads prefs per call).
  - `forget(app)`: clears the three keys; agent → `switch("agent", false)`; pc leaves the builtin switch as is.

- [ ] **Step 1: Failing tests** (`PairStoreTest`, in-memory KeyValue, fake switchOn recorder):
  - `paired PC update leaves on/off`: saved pc url A, offer url A new token → 200, token saved, switchOn not called.
  - `paired host moves url`: saved A + paired_host `DESKTOP-ORION`, offer url B host same → 200, url B saved.
  - `new PC is held`: nothing saved → 202, found list has it, nothing saved, switchOn not called.
  - `pair saves and switches on`: `pair(offer)` → url/token/paired_host saved, switchOn("pc") once, found row removed.
  - `forget clears`: after pair, `forget("pc")` → keys gone, `saved("pc") == null`.
- [ ] **Step 2: Run** `.\gradlew.bat :app:testDebugUnitTest --tests "*PairStoreTest"` → FAIL.
- [ ] **Step 3: Implement**; delete `applyOffer`; existing `OffersTest`/`OfferServerTest` still pass.
- [ ] **Step 4: Run** full `testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `AIO Bridge: hold new PCs, silent update for the paired one`.

### Task 6: AIO Bridge panels — found rows, Scan, Forget, Enter manually

**Files:** Modify `.../MainActivity.kt` (`agentPanel`, `pcPanel`), `aio-bridge/app/build.gradle.kts` (code scanner
dependency), maybe `gradle/libs.versions.toml` if the project uses it.

**Interfaces:** Consumes `Bridge.pairing(c)` (`saved`, `pair`, `forget`, `found.list`, `found.onChange`) and `Qr.parse`.

- [ ] **Step 1: Dependency:** add `play-services-code-scanner` (latest stable 16.x) to the `app` module.
- [ ] **Step 2: Panels** per the Global Constraints copy: found rows via `listRow(host, ip, button("Pair"))`, empty
      text, **Scan QR code** (`GmsBarcodeScanning.getClient(this, options QR only).startScan()`; success →
      `Qr.parse(raw, app)` → Ok → `pairing.pair(offer)`; No → toast per Global Constraints; failure/unavailable → Play
      Services toast), **Forget** with `AlertDialog` (title `Forget <host>?`, message
      `This phone stops using     it until you pair again.`), **Enter manually** toggle showing today's fields.
      `found.onChange` posts a re-render on the main thread (the TV discovery pattern, `shown = ""`). The found list
      hides the paired PC (`Pairing.samePc`). Paired line: `Paired with <paired_host>`, or `<url host>` for a typed
      setup.
- [ ] **Step 3: Build** `.\gradlew.bat testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL.
- [ ] **Step 4: Commit** `AIO Bridge: pick a found PC or scan its QR`.

### Task 7: Device test + docs

**Files:** Modify root `README.md` (PC Stats + Agent notifications setup: pick or scan; pm2 env for `AIO_TAILNET`),
`plugins/pc-stats/README.md` (Set up step 4: pick the PC or scan `http://127.0.0.1:18795/pair`). Keep the diff small (no
Prettier reflow of unchanged text).

- [ ] **Step 1 (controller):** install the debug APK; clear `shared_prefs/pc.xml` and `agent.xml` (force-stop first).
- [ ] **Step 2 (Mostafa, admin PowerShell):** `pm2 restart aio-server even-agent`.
- [ ] **Step 3: Check** within 60 s both panels list `DESKTOP-ORION · 100.84.78.41` with **Pair**; tap Pair on PC Stats
      → Connected, "Paired with DESKTOP-ORION"; Agent notifications row still listed.
- [ ] **Step 4: Check** switch Agent notifications off after pairing it, `pm2 restart even-agent`, wait 70 s → still
      off.
- [ ] **Step 5: Check** Forget PC Stats → row returns within 10 min; open `http://127.0.0.1:18795/pair` on the PC, Scan
      QR code → paired.
- [ ] **Step 6: Docs + commit** `Docs: pick or scan to pair`.
