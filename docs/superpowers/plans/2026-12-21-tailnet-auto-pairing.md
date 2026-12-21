# Tailnet Auto-Pairing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** aio-server and even-agent hand their address and token to AIO Bridge over Tailscale by themselves, and refuse
callers that aren't his devices, when `AIO_TAILNET=1` is set.

**Architecture:** One dependency-free `tailnet.js` (copied into aio-server and even-agent) reads
`tailscale status --json`, keeps the allowed-IP list and POSTs offers to the phone. AIO Bridge gets a third listener on
port 8772, bound to the phone's Tailscale (VPN) address, that validates offers with a pure `Offers` checker and saves
them into the existing PC Stats / Agent notifications settings.

**Tech Stack:** Node 24 CommonJS + `node:test` (aio-server, even-agent); Kotlin + NanoHTTPD + JUnit (AIO Bridge).

**Spec:** `docs/superpowers/specs/2026-12-21-tailnet-auto-pairing-design.md`

## Global Constraints

- Opt-in: without `AIO_TAILNET=1` both PC apps behave exactly as today (no offers, no device check).
- Offer: `POST http://<phone Tailscale IP>:8772/v1/offer`, body
  `{ "app": "pc"|"agent", "url": "http://<ip>:<port>", "token": "...", "host": "<PC host name>" }`; replies 200
  `{"ok":true}`, 400 bad body, 403 refused.
- Phone accepts only: source IP in 100.64.0.0/10, `url` host == source IP, `app` in {pc, agent}, `url` is
  `http://<ipv4>:<port>`, token 16–256 printable ASCII characters.
- Allowed devices: same `UserID` as Self in `tailscale status --json`. aio-server: those with `OS == "android"`.
  even-agent: all of them. 127.0.0.1 always allowed. IPv4-mapped `::ffff:` stripped.
- Refused caller: `403 {"error":"not your device"}`, logged once per IP per hour. Device check runs before the token.
- Device list refreshed every 60 s; a request never spawns a process. Offers every 60 s to online Android devices that
  haven't acknowledged `(device ip, token, url)`; 3 s timeout; acks kept in memory.
- `tailscale` from PATH, else `C:\Program Files\Tailscale\tailscale.exe`.
- Tailscale unavailable → token-only (today's behaviour) and no offers; startup log says which:
  `tailnet: on, <n> devices` / `tailnet: unavailable, token only`.
- AIO Bridge 8772 listener: always on, bound only to the address of the VPN network (never 0.0.0.0: carriers use
  100.64.0.0/10 too), rebinds when it changes, only `POST /v1/offer`, everything else 404. 8770/8771 stay localhost.
- Accepted offer: saves with the panel's existing `save(c, url, token)`, switches the panel on, panel shows
  `Paired with <host>`. Manual entry stays; a later offer overwrites it. No phone prompt.
- aio-server stays dependency-free. Format: JS with Prettier (repo style), Kotlin as the surrounding code.
- Commits: work on branch `tailnet-pairing` in both `even-labs` and `even-agent`; message ends with
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Never push or merge (his call).

## Review Focus

1. Tailscale off on the phone or PC mid-run: phone listener unbinds and rebinds when it's back; PC apps keep serving
   (token-only while the list is unavailable) and resume offers. Test: Task 2
   `refresh failure keeps the last good list for one cycle then falls back`.
2. A peer of another tailnet user (shared node) calling either app with the right token → 403. Test: Task 2
   `allowed refuses a foreign-user peer`, Task 3/4 handler tests.
3. WebSocket upgrades on even-agent (`/v1/coach`, `/v1/chat`, `/v1/audio`) must pass the device check too, not only
   HTTP. Test: Task 4 `authOk refuses a non-allowed IP`.
4. An offer whose `url` points at a different IP than the sender (redirect attempt) → 403 and nothing saved. Test: Task
   5 `url host must equal the source`.
5. Phone with a mobile-data CGNAT 100.x address and Tailscale off: no listener on that address. Test: Task 6
   `tailnetAddress ignores non-VPN networks`.

---

### Task 1: Spike (no product code)

Answers the spec's two open risks before anything is built. Record results in the spec's "Open risks" section.

- [ ] **Step 0: Branches.** The keyboard fix in `MainActivity.kt` must already be committed on master (Mostafa's call,
      before this plan starts). Then `git switch -c tailnet-pairing` in `even-labs` and in `C:\develop\repo\even-agent`.

- [ ] **Step 1: tailscale from the pm2 service account.** Write `C:\Users\moshe\AppData\Local\Temp\tsspike.js` (runs
      `tailscale status --json` with the PATH/full-path rule, prints `Self.HostName` and peer count or the error). Run
      `pm2 start C:\Users\moshe\AppData\Local\Temp\tsspike.js --name tsspike --no-autorestart`, then
      `pm2 logs tsspike --lines 20 --nostream`, then `pm2 delete tsspike`. Expected: `DESKTOP-ORION` and 3 peers. If
      refused: stop and bring it to Mostafa (options: Tailscale unattended mode, run the apps as his user).
- [ ] **Step 2: inbound to the phone over Tailscale.** `adb shell "toybox nc -s 100.118.44.69 -l -p 8772"` in one
      terminal; from the PC `curl -m 5 http://100.118.44.69:8772/` . Expected: the request line appears in the nc
      terminal. If nothing arrives: stop and bring it to Mostafa.
- [ ] **Step 3: record** both outcomes in the spec, commit the spec by path:
      `git commit -m "Tailnet pairing spec + spike results" -- docs/superpowers/specs/2026-12-21-tailnet-auto-pairing-design.md`.

### Task 2: `tailnet.js` (aio-server)

**Files:**

- Create: `aio-server/lib/tailnet.js`
- Create: `aio-server/test/tailnet.test.js`
- Create: `aio-server/test/fixtures/tailscale-status.json` (recorded from DESKTOP-ORION; keep HostName, OS,
  TailscaleIPs, Online, UserID; strip keys and everything else; add one peer with a different UserID, OS android, IP
  100.99.0.9)

**Interfaces:**

- Produces:
  - `parseStatus(json: object) -> { self: { name, ip }, devices: Array<{ name, os, ip, online }> }`: devices = Self and
    peers with Self's `UserID`; `ip` = first IPv4 in `TailscaleIPs`.
  - `runStatus() -> Promise<object>`: `execFile` tailscale `status --json`, 5 s timeout, PATH then full path.
  - `createTailnet({ status = runStatus, post, filter, log = console.log, now = Date.now }) -> Tailnet` where
    `post(url, body) -> Promise<number>` (HTTP status; default uses `fetch` with a 3 s `AbortSignal.timeout`) and
    `filter(device) -> boolean` picks allowed callers.
  - `Tailnet.refresh() -> Promise<boolean>` (true when the list is current), `Tailnet.available() -> boolean`,
    `Tailnet.allowed(ip: string) -> boolean`, `Tailnet.offer({ app, port, token }) -> Promise<void>`,
    `Tailnet.start({ app, port, token }, everyMs = 60000) -> () => void` (refresh + offer now and every `everyMs`;
    returns stop).

- [ ] **Step 1: Write failing tests** in `test/tailnet.test.js` using the fixture and fakes:
  - `parseStatus keeps self and same-user peers` → 4 devices (self + 3), not 100.99.0.9; phone
    `{ name: "Mostafa's Z Fold7", os: 'android', ip: '100.118.44.69', online: true }`.
  - `allowed with android filter`: true for `100.118.44.69`, `::ffff:100.118.44.69`, `127.0.0.1`; false for
    `100.76.204.58` (macOS), `100.99.0.9` (foreign user), `192.168.1.5`.
  - `allowed refuses a foreign-user peer` with filter `() => true`: `100.99.0.9` false, `100.76.204.58` true.
  - `refused IP logged once per hour`: two calls for `192.168.1.5` → one log line; `now` +3600001 ms → second line.
  - `unavailable means token-only`: status rejects → `refresh()` false, `available()` false, `allowed('1.2.3.4')` true.
  - `refresh failure keeps the last good list for one cycle then falls back`: good, fail → still allowed only phone;
    fail again → `available()` false.
  - `offer posts to online android devices until acked`: fake post returns 200 → body deep-equals
    `{ app: 'pc', url: 'http://100.84.78.41:18795', token: 't'.repeat(64), host: 'DESKTOP-ORION' }`, URL
    `http://100.118.44.69:8772/v1/offer`; second `offer()` posts nothing; token change → posts again; post throwing or
    returning 500 → retried next call.
- [ ] **Step 2: Run** `node --test test/tailnet.test.js` from `aio-server`. Expected: FAIL (module missing).
- [ ] **Step 3: Implement** `lib/tailnet.js` to the interface above. On refresh failure keep the previous list once (a
      single missed poll is not an outage), then mark unavailable.
- [ ] **Step 4: Run** `node --test`. Expected: all pass (existing tests too).
- [ ] **Step 5: Commit** `git add -- aio-server/lib/tailnet.js aio-server/test` and commit
      `aio-server: tailnet device list and offers`.

### Task 3: aio-server opt-in wiring

**Files:**

- Modify: `aio-server/server.js` (`createHandler`, `main`)
- Modify: `aio-server/test/server.test.js`

**Interfaces:**

- Consumes: `createTailnet`, `Tailnet.allowed`, `Tailnet.start`, `Tailnet.refresh`, `Tailnet.available` (Task 2).
- Produces: `createHandler({ token, metrics, allowed = () => true })`.

- [ ] **Step 1: Failing tests** in `server.test.js`:
  - `refuses a non-allowed caller before the token`: `allowed: () => false`, right token → 403 body
    `{"error":"not your device"}`.
  - `allowed caller keeps today's auth`: `allowed: () => true`, wrong token → 401; right token → 200.
  - `allowed gets the caller's address`: a spy receives `req.socket.remoteAddress` unchanged (`127.0.0.1` or
    `::ffff:127.0.0.1`; stripping is `tailnet.allowed`'s job).
- [ ] **Step 2: Run** `node --test test/server.test.js`. Expected: FAIL.
- [ ] **Step 3: Implement.** Handler:
      `if (!allowed(req.socket.remoteAddress)) return send(res, 403, { error: 'not     your device' })` before the token
      check. `main`: when `process.env.AIO_TAILNET === '1'`, create a tailnet with `filter: (d) => d.os === 'android'`,
      `await refresh()`, log `tailnet: on, <n> devices` or `tailnet: unavailable, token only`,
      `start({ app: 'pc', port, token })`, pass `allowed` to the handler; otherwise unchanged. `process.on('exit')`
      calls the stop function.
- [ ] **Step 4: Run** `node --test`. Expected: all pass.
- [ ] **Step 5: Commit** `aio-server: opt-in tailnet pairing (AIO_TAILNET=1)`.

### Task 4: even-agent wiring

Repo: `C:\develop\repo\even-agent`, branch `tailnet-pairing`.

**Files:**

- Create: `lib/tailnet.js` (copy of `even-labs/aio-server/lib/tailnet.js`, header comment naming the source)
- Create: `test/tailnet.test.js`, `test/fixtures/tailscale-status.json` (copies)
- Modify: `server.js` (`createHandler` deps + `authOk`, `main`)
- Modify: `test/server.test.js`
- Modify: `ecosystem.config.js`

**Interfaces:**

- Consumes: Task 2's `tailnet.js` API.
- Produces: `createHandler` dep `allowed(ip) -> boolean` (default `() => true`); `handler.authOk(req)` now also requires
  `deps.allowed(req.socket.remoteAddress)`.

- [ ] **Step 1: Failing tests** in `test/server.test.js`:
  - `HTTP refuses a non-allowed IP with 403` (right token, `allowed: () => false`) → 403 `not your device`.
  - `authOk refuses a non-allowed IP` (fake req with right `?token=` and `socket.remoteAddress: '100.99.0.9'`,
    `allowed: (ip) => ip !== '100.99.0.9'`) → false; same with `100.118.44.69` → true.
  - Existing auth tests still pass with the default `allowed`.
- [ ] **Step 2: Run** `node --test test/server.test.js test/tailnet.test.js`. Expected: server tests FAIL, tailnet tests
      pass.
- [ ] **Step 3: Implement.** 403 for non-allowed before the 401 path; `authOk` checks `allowed` first (covers
      `attachVoice` upgrades). `main`: with `AIO_TAILNET === '1'`, filter `() => true`, same startup log,
      `start({     app: 'agent', port: PORT, token })` where the offer url uses `HOST`'s Tailscale IP (Self ip). Self.ip
      should equal `HOST`; if not, log a warning and offer Self.ip.
- [ ] **Step 4: ecosystem.config.js:** add `AIO_TAILNET: '1'` to `even-agent`'s `env`; add an `aio-server` app entry
      (`script: 'C:/develop/repo/mosherif-labs/even-labs/aio-server/server.js'`, cwd its folder,
      `env: { AIO_TAILNET: '1' }`, `restart_delay: 5000`, `max_restarts: 1000`). His personal config only; the even-labs
      repo ships no opt-in.
- [ ] **Step 5: Run** `npm test`. Expected: all pass (149+ tests).
- [ ] **Step 6: Commit** in even-agent: `Tailnet pairing: device check and offers to AIO Bridge (AIO_TAILNET=1)`.

### Task 5: AIO Bridge offer rules

**Files:**

- Create: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/pair/Offers.kt`
- Create: `aio-bridge/app/src/test/java/com/mosherif/aiobridge/pair/OffersTest.kt`

**Interfaces:**

- Produces:
  - `data class Offer(val app: String, val url: String, val token: String, val host: String)`
  - `sealed interface Check { data class Ok(val offer: Offer) : Check; data class No(val status: Int, val error: String) : Check }`
  - `object Offers { fun check(sourceIp: String, body: String): Check; fun inTailnet(ip: String): Boolean }`
    (`inTailnet`: IPv4, first octet 100, second 64..127).

- [ ] **Step 1: Failing tests** (`OffersTest`):
  - `accepts a good offer` from `100.84.78.41` with url `http://100.84.78.41:18795`, 64-char token, app `pc` → Ok with
    those fields; `host` missing → `""`.
  - `url host must equal the source` (url `http://100.84.78.42:18795`) → No(403).
  - `source outside the tailnet` (`192.168.1.5`, `100.128.0.1`, `100.63.255.255`) → No(403).
  - `bad body` → No(400) for: not JSON; app `tv`; url `https://…`, `http://host:1`, no port, port 0/70000; token 15
    chars, 257 chars, contains a newline.
- [ ] **Step 2: Run** `.\gradlew.bat testDebugUnitTest --tests "*OffersTest"` (JAVA_HOME `C:\develop\tools\jdk17`,
      ANDROID_HOME `C:\develop\tools\android-sdk`). Expected: FAIL.
- [ ] **Step 3: Implement** `Offers.check` with `org.json.JSONObject` (as elsewhere in the app); 403 checks run before
      400 checks only for the source; body validation next; host-equals-source last.
- [ ] **Step 4: Run** the same command. Expected: PASS.
- [ ] **Step 5: Commit** `AIO Bridge: offer rules for tailnet pairing`.

### Task 6: AIO Bridge listener, apply, panel line

**Files:**

- Create: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/pair/OfferServer.kt`
- Modify: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/core/BridgeService.kt` (start/stop it)
- Modify: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/pc/PcModule.kt`, `.../agent/AgentListener.kt` (store/read
  `paired_host`)
- Modify: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/MainActivity.kt` (panel line)
- Create: `aio-bridge/app/src/test/java/com/mosherif/aiobridge/pair/OfferServerTest.kt`

**Interfaces:**

- Consumes: `Offers.check`, `Offers.inTailnet` (Task 5); `PcModule.save(c, url, token)`,
  `ModuleRegistry.setBuiltinOn("pc", true)`, `AgentListener.save(c, url, token)`, `AgentListener.setOn(c, true)`.
- Produces:
  - `fun tailnetAddress(links: List<Pair<Boolean, List<java.net.InetAddress>>>): java.net.Inet4Address?`: first
    in-tailnet IPv4 of a network whose Boolean (is VPN) is true; pure, unit-tested.
  - `class OfferServer(context: Context, apply: (Offer) -> Unit)` with `fun start()` / `fun stop()`: registers a
    `ConnectivityManager` callback for `TRANSPORT_VPN` networks; on link-properties change binds a NanoHTTPD on
    `<address>:8772` (stopping the old one), on loss stops it. `serve`: only `POST /v1/offer`, else 404;
    `session.remoteIpAddress` + body → `Offers.check` → `apply(offer)` and 200 `{"ok":true}`, or the `No` status with
    `{"error":"<error>"}`. Body capped at 4 KB (413).
  - `PcModule.pairedHost(c): String?`, `AgentListener.pairedHost(c): String?` (prefs key `paired_host`, set by the apply
    step; cleared when the user saves by hand).

- [ ] **Step 1: Failing tests** (`OfferServerTest`):
  - `tailnetAddress ignores non-VPN networks`: `[(false, [100.70.1.2]), (true, [fd7a::1, 100.118.44.69])]` →
    `100.118.44.69`; `[(false, [100.70.1.2])]` → null; `[(true, [10.0.0.2])]` → null.
- [ ] **Step 2: Run** `.\gradlew.bat testDebugUnitTest --tests "*OfferServerTest"`. Expected: FAIL.
- [ ] **Step 3: Implement** `tailnetAddress` and `OfferServer`. Apply (in `BridgeService`): `pc` → `PcModule.save` +
      `Bridge.registry(this).setBuiltinOn("pc", true)` + `paired_host`; `agent` → `AgentListener.save` + `setOn(true)` +
      `paired_host`. Start the server in `onStartCommand` (once), stop in `onDestroy`.
- [ ] **Step 4: Panel line:** in `agentPanel()` and the PC Stats panel, show `Paired with <host>` under the title when
      `pairedHost` is set (status text otherwise unchanged).
- [ ] **Step 5: Run** `.\gradlew.bat testDebugUnitTest assembleDebug`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 6: Commit** `AIO Bridge: tailnet offer listener on 8772`.

### Task 7: End-to-end on device + docs

**Files:**

- Modify: `README.md` (root: PC Stats and Agent notifications setup get an "Automatic over Tailscale" line)
- Modify: `plugins/pc-stats/README.md` (Set up: step 4 says AIO Bridge fills itself in when the PC runs with
  `AIO_TAILNET=1`; typing stays the default)

- [ ] **Step 1: Install** `adb install -r aio-bridge\app\build\outputs\apk\debug\app-debug.apk`.
- [ ] **Step 2: Clear** both panels' saved url/token in AIO Bridge (type empty values or `adb shell pm clear` is NOT
      allowed: it drops TV pairing; clear just the two prefs files with
      `adb shell run-as com.mosherif.aiobridge rm shared_prefs/pc.xml shared_prefs/agent.xml` after force-stop).
- [ ] **Step 3: PC (admin PowerShell, Mostafa runs it):** `pm2 delete aio-server`, then
      `pm2 start C:\develop\repo\even-agent\ecosystem.config.js --only "even-agent,aio-server"`, `pm2 save`. Expected in
      `pm2 logs`: `tailnet: on, 4 devices` for both.
- [ ] **Step 4: Check:** open AIO Bridge; within 60 s both panels show `Paired with DESKTOP-ORION` and Connected; PC
      Stats on the glasses shows numbers.
- [ ] **Step 5: Refusal check:** from the PC,
      `curl -s -H "Authorization: Bearer <token>"     http://100.84.78.41:18795/v1/metrics` → 403 `not your device` (the
      PC's own Tailscale IP isn't Android). Expected also: the Even app's Custom Agent still answers (phone is allowed
      on even-agent).
- [ ] **Step 6: Docs + commit** the two README edits: `Docs: automatic pairing over Tailscale`.
