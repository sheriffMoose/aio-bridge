# AIO Bridge + TV Remote plugin: design

Date: 2026-12-18 · Status: draft for Mostafa's approval

## Intent

Drive a **Chromecast with Google TV** from the **Even G2** glasses: full TV navigation (D-pad, OK, Back, Home,
play/pause, volume) without taking the phone out.

Two deliverables:

1. **AIO Bridge**: an Android app on Mostafa's phone that does what an Even Hub plugin can't (raw sockets, LAN
   discovery, Android system APIs) and serves it to plugins over `http://127.0.0.1`. It is the **one bridge for every
   future G2 plugin**: TV is its first module; media control (see the earlier media-controller idea) is a likely next one.
2. **TV Remote plugin**: an Even Hub plugin (web app) that turns G2 gestures into TV key presses through AIO Bridge.

Personal use first: sideloaded, not published to Google Play or the Even Hub store.

## Goals

- Pair once with the TV, then every launch connects by itself.
- Every TV key the plugin needs: Up, Down, Left, Right, OK, Back, Home, Play/Pause, Volume up, Volume down.
- A key press from the glasses reaches the TV in well under a second.
- AIO Bridge is built so a new module (a new set of routes) can be added without touching the TV module.

## Non-goals

- iOS (dropped by Mostafa).
- Text input, voice search, launching apps by deep link (the protocol supports them; later).
- Classic (non-Google-TV) Chromecast cast control.
- More than one paired TV.
- Store publishing (Google Play, Even Hub store).

## Anti-goals (fails even if it works)

- AIO Bridge reachable from anything but the phone itself (must bind `127.0.0.1`, never `0.0.0.0`).
- Needing a PC or server running at home.
- Asking for permissions the module doesn't need (no notification access, no microphone for the TV module).

## Constraints and facts (verified 2026-12-18)

Even Hub (G2 plugins), from hub.evenrealities.com/docs:

- A plugin is a web app (HTML/TS) running in the Even Realities phone app's WebView, using
  `@evenrealities/even_hub_sdk` (version not confirmed: npm page blocked; docs cite 0.0.14–0.0.16).
- Display: 576×288 per eye, 4-bit greyscale green. Per page: up to 4 image + 8 other containers; exactly one text or
  list container has `isEventCapture: 1`. Text up to 1000 chars; list up to 20 items × 64 chars, rebuilt to update.
  ([display](https://hub.evenrealities.com/docs/build/display))
- Input events (`OsEventTypeList` via `bridge.onEvenHubEvent`): `CLICK_EVENT`, `DOUBLE_CLICK_EVENT`,
  `SCROLL_TOP_EVENT` (swipe up), `SCROLL_BOTTOM_EVENT` (swipe down), `LONG_PRESS_EVENT`, `LONG_PRESS_RELEASE_EVENT`
  (SDK 0.0.14+). `eventSource` tells right temple (1), R1 ring (2), left temple (3) apart (SDK 0.0.15+).
  ([device APIs](https://hub.evenrealities.com/docs/build/device-apis))
- Network: `app.json` `permissions` entry `{name: "network", whitelist: [full origins]}`, no wildcards; requests must
  also pass CORS. **Not documented whether `http://127.0.0.1` is allowed.** ([networking](https://hub.evenrealities.com/docs/build/networking))
- Dev loop: `evenhub-simulator <url>`, `evenhub qr --url http://<lan-ip>:5173` (scan in Even Hub tab),
  `evenhub pack app.json dist -o x.ehpk`. ([CLI](https://hub.evenrealities.com/docs/cli/project))

Google TV remote protocol v2, from [tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0,
used by Home Assistant):

- Discovery: mDNS `_androidtvremote2._tcp`.
- Pairing on TCP 6467 over TLS with a self-signed RSA-2048 client cert (server cert not validated). Protobuf
  `OuterMessage` (polo.proto): PairingRequest → Options → Configuration → TV shows a 6-hex-char code → Secret =
  SHA-256(clientMod ‖ clientExp ‖ serverMod ‖ serverExp ‖ code[2:]) as minimal unsigned big-endian bytes; check
  `digest[0] == code[0:2]` before sending.
- Remote session on TCP 6466, same client cert. Varint-length-prefixed `RemoteMessage` (remotemessage.proto). TV drives
  the handshake: `remote_configure` → reply; `remote_set_active` → reply; `remote_start` = ready. TV pings every ~5 s;
  client must answer `remote_ping_request` or it is dropped (library idles out after 16 s).
- Key press: `remote_key_inject{key_code, direction=SHORT(3)}`. Keycodes: HOME 3, BACK 4, DPAD_UP 19, DOWN 20, LEFT 21,
  RIGHT 22, CENTER 23, VOLUME_UP 24, VOLUME_DOWN 25, MEDIA_PLAY_PAUSE 85.
- Reconnect: back off 0.1 s doubling to 30 s; a TLS error on connect means "pair again".

Machine: the Windows study machine has `adb` and Node, but **no JDK and no Android SDK**.

## Approaches considered

| | Approach | Trade-off | Verdict |
|---|---|---|---|
| A | Plugin + Kotlin Android helper (AIO Bridge) porting the protocol | Most code (the protocol port), but self-contained, works anywhere the phone and TV share Wi-Fi | **Picked by Mostafa** |
| B | Plugin + Python helper on an always-on home machine using androidtvremote2 as-is | Least protocol code, but needs a 24/7 machine and the WebView calling a LAN IP | Rejected |
| — | Protocol inside the plugin | A WebView can't open raw TLS sockets | Impossible |
| — | Node/Python on the phone via Termux | Fragile, started by hand | Dropped |

## Design

### AIO Bridge (Android, Kotlin)

- **Runs as** a foreground service (persistent notification "AIO Bridge running"), started from the app and on boot,
  so the plugin finds it whenever it opens.
- **HTTP server** on `127.0.0.1:8770` (avoids the community bridges' 8766/8767). Every response has
  `Access-Control-Allow-Origin: *` and `Cache-Control: no-store`. JSON bodies.
- **Modules:** each module owns the routes under its own prefix (`/tv/...`) and is registered in one list in the
  server. Adding a module = adding a file and a line; no plugin framework beyond that.
- **Core routes:** `GET /health` → `{"ok": true, "version": "x.y.z", "modules": ["tv"]}`.
- **Auth:** none in v1. *Shortcut: any app on the phone can press TV keys; add a per-plugin token before any module
  exposes personal data (for example media or notifications).*

### TV module

- **Phone UI (in AIO Bridge):** a "TV" screen: scan the Wi-Fi for Google TVs (Android NSD, `_androidtvremote2._tcp`),
  tap one, the TV shows a code, type it, done. Shows paired TV name and connection state; "Forget TV" button.
- **Keys:** generates and stores its client cert/key once in app-private storage; keeps one session to the paired TV
  open while the service runs; answers pings; reconnects with the back-off above; on TLS failure marks
  `not_paired`.
- **Routes:**
  - `GET /tv/status` → `{"paired": bool, "connected": bool, "name": "Living Room TV"}`
  - `POST /tv/key/{key}` with `key` in `up, down, left, right, ok, back, home, playpause, volup, voldown`
    → `204`. Empty body and no custom headers, so it stays a CORS simple request (no preflight).
  - Errors: `404 {"error":"unknown_key"}`, `503 {"error":"not_paired"|"tv_unreachable"}`.
- **Licensing:** the port follows Apache-2.0: keep the license and NOTICE, mark ported files.

### TV Remote plugin (Even Hub, TypeScript)

- **Stack:** Vite + TypeScript + Even Hub SDK, no UI framework. `app.json` network whitelist
  `http://127.0.0.1:8770`.
- **Screen (one text container, event capture on):**

  ```
  TV REMOTE        Living Room TV ●
  ------------------------------------
  Mode: ↕ up/down
  Last: OK ✓

  tap OK · 2×tap Back · hold menu
  ```

- **Gestures (my call, to be calibrated on the glasses):**

  | Gesture | Action |
  |---|---|
  | Swipe up / down | D-pad Up / Down in ↕ mode, Left / Right in ↔ mode |
  | Tap | OK |
  | Double tap | Back |
  | Long press | Opens the menu (list container): **Switch ↕/↔** (first item), Home, Play/Pause, Vol +, Vol −, Exit |
  | R1 ring swipes (if worn) | Always Left / Right, while temple swipes stay Up / Down, so no mode switching |

  In the menu: swipe moves the highlight, tap runs the item and returns to the remote screen, double tap closes it.
- **States shown:** `Bridge not running – open AIO Bridge` (`/health` fails), `Pair your TV in AIO Bridge`
  (`not_paired`), `TV offline` (`tv_unreachable`). Polls `/tv/status` every few seconds only while showing an error.
- **Feedback:** "Last:" line updates after each `204`; failures show briefly with ✗.

### Build and run

- **Repo:** new `even-labs/` in the workspace: `aio-bridge/` (Gradle Android project) and `plugins/tv-remote/`.
- **APK builds (Mostafa's decision):** on the Windows study PC: install a JDK 17 and the Android command-line tools
  (no Android Studio), build with the Gradle wrapper, install with `adb install -r` (adb is already there). One debug
  keystore kept on this PC so reinstalls don't hit signature mismatches.
- **Phone (Mostafa's):** Samsung Galaxy (Android version to be read off the phone in the spike). Setup includes
  Settings → Apps → AIO Bridge → Battery → **Unrestricted**, so One UI doesn't kill the service. The foreground service
  type must be one Android 15 still allows to start from `BOOT_COMPLETED`.
- **Plugin dev loop:** `npm run dev` → `evenhub qr` → scan in Even Hub; simulator for layout checks.
- **Everyday install of the plugin (my call):** `evenhub pack` → `evenhub upload` → `evenhub promote --to beta` with
  Mostafa as the only tester (`evenhub testers add`), so it installs from Even Hub like any app with no PC serving it.
  Verified in spike step 4; fallback: AIO Bridge serves the built plugin itself from `127.0.0.1:8770/plugin/`.

## Spike first (throwaway, gates the build)

1. Plugin in the Even app on Android can `fetch("http://127.0.0.1:8770/health")` with that whitelist entry (a 10-line
   stub server in AIO Bridge, or any localhost server app). **If not (Mostafa's decision):** AIO Bridge binds the
   phone's Wi-Fi address instead and every request must carry a random token (`Authorization: Bearer …`, shown once
   in AIO Bridge and typed or scanned into the plugin's settings, stored in plugin storage); the whitelist entry becomes
   that origin. The anti-goal "phone-only" then relaxes to "unusable without the token". The header makes requests
   non-simple, so the server must also answer CORS `OPTIONS` preflights.
2. Long press and double tap reach the plugin (not swallowed by the Even app), and `eventSource` distinguishes the ring.
3. Pair with Mostafa's TV and send one `DPAD_DOWN`.
4. A packed `.ehpk` promoted to a private beta (Mostafa as tester) installs and runs on his glasses.

## Tests

- Kotlin unit tests: pairing secret computation (including the leading-zero-byte pitfall of
  `BigInteger.toByteArray()`), varint framing round trip, key name → keycode map.
- Plugin unit test: gesture + mode + event source → key route.
- Manual on hardware: each gesture moves the TV as the table says.

## Left to the builder

- HTTP server choice (NanoHTTPD or a small `ServerSocket` loop), protobuf library setup, cert storage format,
  foreground service type, NSD vs a manual-IP fallback UI, exact swipe direction mapping after calibration, poll
  interval, Gradle/Kotlin versions, CI workflow details.
