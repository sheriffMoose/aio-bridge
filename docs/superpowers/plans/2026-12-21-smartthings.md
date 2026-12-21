# SmartThings Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Toggle SmartThings switches from the G2 glasses: AIO Bridge signs in to SmartThings on the phone and serves a
`smartthings` module; a new Even Hub plugin lists the devices he picked on its phone page and toggles them.

**Architecture:** AIO Bridge gets a built-in `smartthings` module (like `pc`): PKCE login with the SmartThings CLI's
public client, tokens in SharedPreferences, REST calls to `api.smartthings.com`. The plugin (Vite + TS, like PC Stats)
talks only to AIO Bridge at `http://127.0.0.1:8770` through `aio-client`.

**Tech Stack:** Kotlin + NanoHTTPD + org.json (AIO Bridge, JUnit 4); TypeScript + `@evenrealities/even_hub_sdk` 0.0.16

- vitest (plugin).

**Spec:** `docs/superpowers/specs/2026-12-21-smartthings-design.md`

## Global Constraints

- Client id `d18cf96e-c626-4433-bf51-ddbb10c5d1ed`, scope `controller:stCli`, `client_type=USER_LEVEL`,
  `code_challenge_method=S256`.
- Authorize `https://oauthin-regional.api.smartthings.com/oauth/authorize`; code exchange
  `https://oauthin-regional.api.smartthings.com/oauth/token` (`grant_type=authorization_code`, `client_id`,
  `code_verifier`, `code`, `redirect_uri`); refresh `https://auth-global.api.smartthings.com/oauth/token`
  (`grant_type=refresh_token`, `client_id`, `refresh_token`); form-encoded POST, no secret.
- Redirect `http://localhost:61973/finish` (the client only accepts ports 61973–61975).
- Refresh tokens are single-use: persist the new pair before using the new access token. Refresh when <1 h is left.
- Tokens never leave AIO Bridge. Device ids must match a UUID before any command URL is built.
- Switches only (`switch` capability on component `main`). No locks.
- Plugin whitelist exactly `["http://127.0.0.1:8770"]`; double-tap exits via `shutDownPageContainer(1)`.
- Glasses poll every 5 s while open; list max 20 items, item text max 64 chars.

## Review Focus

1. Refresh token rejected (expired or revoked) → module error 1, glasses say "Sign in to SmartThings in AIO Bridge",
   panel says "Signed out". Test: `SmartThingsModuleTest.refreshFailureSignsOut`.
2. A picked device was deleted or renamed in SmartThings → it silently drops from the glasses list (by id), the phone
   page keeps the rest. Test: `devices.test.ts › favorites drops unknown ids`.
3. A toggle fails (offline device, HTTP error) → line shows `failed` for 3 s, then the real state. Test:
   `devices.test.ts › label shows failed`.
4. More than one page of devices (`_links.next`) → all pages read. Test: `SmartThingsModuleTest.followsNextPages`.
5. A device with no room or no label → grouped under "No room", named by `name`. Test:
   `SmartThingsModuleTest.missingRoomAndLabel`.

---

### Task 1: SmartThings auth (PKCE + tokens)

**Files:** Create `aio-bridge/app/src/main/java/com/mosherif/aiobridge/smartthings/StAuth.kt`; Test
`aio-bridge/app/src/test/java/com/mosherif/aiobridge/smartthings/StAuthTest.kt`

**Interfaces — Produces:**

- `class StAuth(post: (url: String, form: Map<String, String>) -> String, kv: KeyValue, now: () -> Long = System::currentTimeMillis)`
- `fun authorizeUrl(): String` — makes a new verifier (32 random bytes, base64url no padding), keeps it in memory,
  returns the authorize URL with the constraint params.
- `fun finish(code: String)` — exchanges the code, saves `access`, `refresh`, `expires` (epoch ms) in kv; throws
  `IOException` on failure.
- `fun accessToken(): String?` — null when signed out; refreshes when <1 h left; on refresh failure clears tokens and
  returns null.
- `fun signedIn(): Boolean`, `fun signOut()`.
- `companion fun challenge(verifier: String): String` (base64url SHA-256).

- [ ] Tests: `challengeMatchesRfc7636Vector` (RFC 7636 appendix B: verifier
      `dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk` → `E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM`),
      `authorizeUrlHasAllParams`, `finishSavesTokens`, `refreshesWhenUnderAnHour` (asserts the refresh form and that the
      new pair is saved), `refreshFailureClearsTokens`, `signOutClears`.
- [ ] Run `.\gradlew :app:testDebugUnitTest --tests "*StAuthTest"` → fail, implement, → pass. Commit.

### Task 2: `smartthings` module + manifest

**Files:** Create `.../smartthings/SmartThingsModule.kt`, `app/src/main/res/raw/smartthings_module.json`; Test
`.../smartthings/SmartThingsModuleTest.kt`

**Interfaces — Consumes:** `StAuth.accessToken()`. **Produces:**

- `class SmartThingsModule(http: (method: String, url: String, token: String, body: String?) -> String, token: () -> String?, manifest: JSONObject) : Module`,
  `id = "smartthings"`, `@Volatile var status: String`.
- Method `devices` → `{"devices":[{"id","label","room","on":Boolean|null,"online":Boolean}]}`: GET
  `https://api.smartthings.com/v1/devices?includeStatus=true&includeHealth=true` (follow `_links.next.href`), rooms from
  GET `/v1/locations` then `/v1/locations/{id}/rooms` (cached 10 min). Only devices whose `main` component has `switch`;
  `on` = status `switch.value == "on"` (null when absent); `online` = `healthState.state == "ONLINE"`; label = `label`
  or `name`; room = room name or `"No room"`; sorted by room, then label.
- Method `switch` params `{id: string, on: boolean}` → `{"on": Boolean}`: POST `/v1/devices/{id}/commands` body
  `{"commands":[{"component":"main","capability":"switch","command":"on|off"}]}`.
- Errors: `1 "not signed in"` (no token or HTTP 401), `2 "SmartThings unreachable"` (IOException, other non-2xx, bad
  JSON), `3 "bad device id"` (not a UUID).
- `http` throws `HttpStatus(code)` (an `IOException` subclass defined here) for non-2xx.

- [ ] Tests: `manifestIsTheModule` (methods `devices`, `switch`), `notSignedInIsError1`, `listsOnlySwitches`,
      `followsNextPages`, `missingRoomAndLabel`, `switchPostsTheCommand`, `badIdIsError3`, `http401IsError1`,
      `refreshFailureSignsOut` (token lambda returns null → 1, status "Signed out").
- [ ] Run, fail, implement, pass. Commit.

### Task 3: Login on the phone + panel + wiring

**Files:** Create `.../smartthings/StLogin.kt`; Modify `core/BridgeService.kt`, `MainActivity.kt`, add
`res/drawable/ic_panel_home.xml`; README section.

- `object StLogin { fun start(c: Context): String }` — starts a NanoHTTPD on `127.0.0.1:61973` serving `/finish` (calls
  `StAuth.finish(code)`, answers a small HTML page "Signed in to SmartThings. Go back to AIO Bridge." or the error),
  stops itself after success or 10 min; returns the authorize URL, which the panel opens with `ACTION_VIEW`.
- `SmartThingsModule.create(c)` / `StAuth.create(c)` use prefs `smartthings` and an `HttpURLConnection` helper
  (connect/read timeouts 4 s, `Authorization: Bearer`).
- BridgeService registers it with the builtins. MainActivity `smartThingsPanel()` like `pcPanel()`: switch "Let glasses
  apps use SmartThings", status, **Sign in** / **Sign out** button.
- [ ] `.\gradlew :app:testDebugUnitTest` all green and `.\gradlew :app:assembleDebug` builds. Commit.

### Task 4: SmartThings plugin

**Files:** Create `plugins/smartthings/` (`app.json` `com.mosherif.smartthings` 0.1.0, `package.json`, `index.html`,
`vite.config.ts`, `tsconfig.json`, `.gitignore` copied from pc-stats), `src/devices.ts`, `src/devices.test.ts`,
`src/phone.ts`, `src/phone.test.ts`, `src/main.ts`, `README.md`.

**Interfaces — Consumes:** `smartthings.devices`, `smartthings.switch` (Task 2). **Produces (`devices.ts`):**

- `type Device = { id: string; label: string; room: string; on: boolean | null; online: boolean }`
- `parseFavorites(raw: string | null): string[]` (JSON array of ids, ≤20, bad → `[]`)
- `favorites(all: Device[], ids: string[]): Device[]` (in `ids` order, unknown ids dropped)
- `label(d: Device, pending: "busy" | "failed" | undefined): string` → `"MO Outlet · on"`, `"· off"`, `"· offline"`,
  `"· …"`, `"· failed"`; cut to 64 chars.
- `toggleFavorite(ids: string[], id: string): string[]`, `move(ids: string[], id: string, by: -1 | 1): string[]`.
- `phone.ts`: `phoneHtml(all: Device[], ids: string[], status: string): string` — devices grouped by room, a star button
  (`data-star=id`) per device, picked list with ↑/↓ buttons (`data-up`, `data-down`); all text escaped.
- `main.ts`: pairing and errors as PC Stats (`Open AIO Bridge on your phone`, `Tap Allow on your phone`, code 1 →
  `Sign in to SmartThings in AIO Bridge`, code 2 → `SmartThings offline`); no picks → `Pick devices on your phone`; list
  page rebuilt only when the labels change; tap → `smartthings.switch` with `!on`, then re-poll.
- [ ] Tests for every `devices.ts`/`phone.ts` function incl. `favorites drops unknown ids`, `label shows failed`,
      escaping. `npm test`, `npm run build`, `evenhub pack app.json dist -o smartthings.ehpk`. Commit.
