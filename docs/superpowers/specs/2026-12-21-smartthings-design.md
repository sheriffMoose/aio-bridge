# SmartThings — G2 plugin design (2026-12-21, draft for review)

Status: **draft**. Written overnight from the Dec 21 spike; the approach (below) is his to pick before anything is
built.

## Intent

Toggle his SmartThings devices (TP-Link switches and outlets, lamps) from the G2 lenses without taking the phone out. An
existing third-party SmartThings plugin doesn't work, almost certainly because SmartThings personal access tokens made
after Dec 30, 2024 expire after 24 hours.

## What we learned (spike, `mosherif-labs/smartthings-devices/devices.mjs`)

- `smartthings devices --json --status --health --verbose` returns all 89 devices with values, health and room names in
  one call (~10 s through the CLI; one REST call underneath).
- `smartthings devices:commands <id> main:switch:on|off` toggles a device in ~1–2 s. Verified on MO Outlet.
- Gotcha: the CLI waits for input on stdin when it isn't a terminal; a child process must close stdin or it hangs.
- **How the CLI logs in:** OAuth authorization code + PKCE with a public client built into the CLI
  (`d18cf96e-c626-4433-bf51-ddbb10c5d1ed`, scope `controller:stCli`, redirect `http://localhost:61973–61975/finish`).
  Refresh needs no secret (`POST https://auth-global.api.smartthings.com/oauth/token`, `grant_type=refresh_token`,
  `client_id`, `refresh_token`). The token reads **and** controls devices. SmartThings does not document this client or
  scope; hobby projects (a KDE widget, an openHAB binding, a Rust tray app) reuse it.
- The official long-term route (OAuth API Access app) needs a **paid** SmartThings Developer plan, and its consent
  screen is reported broken. Samsung announced paid longer-lived tokens on Dec 14, 2026, no date yet.

## What he sees (proposal)

- **Glasses:** a list of his favorite devices, one per line: `● MO Outlet   on` / `○ FO Ceiling  off`, offline devices
  marked `offline`. Scroll moves the cursor, tap toggles the selected device (line shows `…` until SmartThings confirms,
  then the new state). States refresh every 5 s while the plugin is open. Double-tap exits (store rule).
- **Phone page (his decision, Dec 21):** the plugin's phone page lists the devices and he selects which ones show on the
  glasses. Proposal for how: every switchable device grouped by room (like the spike page), a star to add or remove it
  from the glasses list, drag to reorder. Saved in the SDK's local storage. Default: no favorites → glasses say "Pick
  devices on your phone".
- v1 is switches only (`switch` capability). Locks, thermostat, dimming and scenes are non-goals for v1; locks stay out
  on purpose (no unlocking the back door from a mis-tap).

## Approaches (his pick)

1. **AIO Bridge `smartthings` module, login on the phone (my pick).** The module does the CLI-style PKCE login on the
   phone itself: it listens on `localhost:61973`, opens the browser at SmartThings' login, catches the redirect, stores
   the tokens, refreshes them, and calls the SmartThings REST API (`/v1/devices?includeStatus=true`,
   `/v1/devices/{id}/commands`). Plugin whitelist stays `http://127.0.0.1:8770`. Works with the PC off and for other
   people with no PC at all. Cost: Kotlin work in AIO Bridge; borrows the CLI's client identity (unofficial, Samsung can
   close it any time).
2. **aio-server route on the PC.** aio-server reads the tokens the CLI already saved (or runs the CLI, as the spike
   does) and exposes `GET /v1/smartthings/devices` and `POST /v1/smartthings/switch`; AIO Bridge's `pc` module forwards
   to it. Fastest to build (the spike is most of it), but the PC must be on and the CLI installed and logged in. Same
   unofficial-client risk.
3. **Home Assistant.** Plugin → HA REST API with a 10-year long-lived token → HA's SmartThings integration. The only
   officially supported free route, and it also reaches Tapo, ecobee and MyQ. Cost: HA's SmartThings link must be set up
   (not checked yet), HA must stay running, and other users would need HA.

## Rules

- Tokens never reach the plugin; they stay in AIO Bridge (1) or on the PC (2). Refresh tokens are single-use: save the
  new pair before using the new access token; on refresh failure, the glasses say "Sign in to SmartThings in AIO Bridge"
  instead of failing silently.
- Validate device ids (UUID) and component ids before building any command.
- A toggle that fails shows `failed` on that line for 3 s, then the real state.

## Open questions for him

1. Approach 1, 2 or 3?
2. Which devices to select first for testing (he picks them on the phone page)?
3. Is 5 s polling fine, or does he want instant updates (would need SmartThings subscriptions, much more work)?

## Left to the builder

Glasses layout details (text container vs list container), phone page styling (evenhub-app-ui), error copy.
