# Tailnet auto-pairing — design (2026-12-21)

## Intent

Today AIO Bridge's **PC Stats** and **Agent notifications** panels need a server address and a token typed or pasted by
hand. He wants AIO Bridge to connect to the desktop apps (aio-server, even-agent) by itself, over his Tailscale network,
and the desktop apps to accept connections only from AIO Bridge.

Success: he starts the PC apps, has Tailscale on the phone, opens AIO Bridge, and both panels show **Connected** without
him typing anything.

## Goals

- No typing: the PC apps hand their address and token to AIO Bridge themselves.
- Works anywhere the phone is on Tailscale (home Wi-Fi, mobile data), not only on the home LAN.
- The PC apps refuse callers that aren't his phone, even with the right token.

## Non-goals

- Pairing devices that aren't on his tailnet, or other people's phones. PC Stats' store users keep typing the server and
  token; nothing changes for them unless they opt in (see Settings).
- iOS. A UI on the PC.
- Replacing the token. It stays, as the second lock.

## Anti-goals

- A way for anything on the LAN or the tailnet to ask for a token and get it.
- Breaking today's callers of even-agent: the Even app's Custom Agent and the Agent glasses plugin use the same token
  from the same phone.
- The phone accepting an offer that points somewhere other than the device that sent it.

## Constraints (found)

- Tailscale carries no multicast, so the phone can't discover the PC (mDNS/NSD don't cross it), and Android gives apps
  no access to the Tailscale app's device list. The PC can see the phone: `tailscale status --json` on DESKTOP-ORION
  lists "Mostafa's Z Fold7", `OS: android`, `100.118.44.69`, same `UserID` as Self.
- Tailscale addresses (100.64.0.0/10) can't be forged inside the tailnet (WireGuard keys), so the source IP of a tailnet
  connection identifies the device.
- No server can tell which **app** on a phone is calling. "Only AIO Bridge" is reached by: only his phone may call (IP
  check) **and** only AIO Bridge holds the token (it is pushed, never handed out on request).
- AIO Bridge already listens on `127.0.0.1:8770` (HTTP) and `127.0.0.1:8771` (HTTPS, widgets). Both stay localhost.
- aio-server: Node, no dependencies, listens `0.0.0.0:18795`, `token.txt` beside it, runs under pm2 (admin).
- even-agent: listens on its Tailscale IP `100.84.78.41:18789` only, `token.txt`, one token shared by the Even app's
  Custom Agent, the Agent plugin and AIO Bridge's Agent notifications.
- Mobile carriers also use 100.64.0.0/10 (CGNAT), so "source IP starts with 100." is not proof of tailnet on the phone
  side.

## Approaches

1. **(Picked) The PC offers itself to the phone.** Each PC app finds his Android devices with `tailscale status --json`
   and POSTs an offer (address + token) to AIO Bridge on the phone's Tailscale address. The PC apps accept only callers
   whose source IP is one of the allowed devices.
2. QR code: a PC command prints a QR with an `aiobridge://pair?...` link; the phone camera opens it in AIO Bridge.
   Smallest (about a third of the work), works over Tailscale, but he scans once per app. He chose 1.
3. LAN discovery (NSD) + approval: doesn't cross Tailscale; the PC apps have no screen to approve on.

## Design

### The offer (PC → phone)

`POST http://<phone Tailscale IP>:8772/v1/offer`, JSON:

```json
{ "app": "pc", "url": "http://100.84.78.41:18795", "token": "<token.txt>", "host": "DESKTOP-ORION" }
```

`app` is `pc` (aio-server → PC Stats panel) or `agent` (even-agent → Agent notifications panel). `host` is the PC's
Tailscale host name, shown in the panel.

Reply: `200 {"ok":true}` when saved (or already the same), `400` for a bad body, `403` when the rules below refuse it.

### AIO Bridge (phone)

- A third listener, **port 8772**, bound only to the phone's **Tailscale interface address** (the 100.64.0.0/10 address
  of the VPN `tun` interface, found by enumerating network interfaces). Not 0.0.0.0, because of CGNAT. It rebinds when
  that address appears, changes or goes away (Tailscale off → no listener). Only `POST /v1/offer`; everything else 404.
- Accepts an offer only when:
  - the source IP is in 100.64.0.0/10 (it arrived over the tun interface), and
  - the host in `url` **equals the source IP** of the request (an offer can only point at the device that sent it), and
  - `app` is `pc` or `agent`, `url` is `http://<ip>:<port>`, `token` is 16–256 printable characters.
- On accept: saves url + token with the panel's existing `save(c, url, token)` (`PcModule`, `AgentListener`), switches
  the panel on (Agent notifications: `on = true`; PC Stats: enabled in the registry), and sets a line in the panel:
  **"Paired with DESKTOP-ORION"**.
- Manual entry stays as is. A later offer overwrites what was typed (the PC knows its own token best).
- No prompt on the phone: any device on his tailnet is his own. (If he later shares nodes into the tailnet, this rule
  needs a tap-to-allow; out of scope.)

### PC apps (aio-server, even-agent)

One small shared file, `tailnet.js` (no dependencies), copied into both repos the way `aio-client.ts` is copied:

- `devices()`: runs `tailscale status --json` (PATH, else `C:\Program Files\Tailscale\tailscale.exe`) and returns Self
  plus peers with the **same `UserID` as Self**: `{ name, os, ip, online }`.
- `allowed(ip)`: true if `ip` is a Tailscale IP of an allowed device. The list is refreshed every 60 s and cached; a
  lookup never spawns a process. 127.0.0.1 is also allowed (local tests, health checks).
- `offer(app, port, token)`: every 60 s, for each **online Android** device of his that hasn't acknowledged this
  `(device ip, token, url)`, POSTs the offer with a 3 s timeout. Acknowledged triples are kept in memory, so a restart
  re-offers once (harmless: the phone answers 200 for the same values).

Who is allowed to call:

| App        | Allowed callers                                     | Why                                                                                                      |
| ---------- | --------------------------------------------------- | -------------------------------------------------------------------------------------------------------- |
| aio-server | his **Android** devices (same UserID, `OS android`) | only AIO Bridge calls it                                                                                 |
| even-agent | **all** his devices (same UserID)                   | the Even app's Custom Agent and the Agent plugin call from the phone; keeps other devices of his working |

Every request first checks `allowed(req.socket.remoteAddress)` (IPv4-mapped `::ffff:` stripped), then the token as
today. Refused callers get `403 {"error":"not your device"}`, logged once per IP per hour.

If `tailscale` can't be run or returns no Self, both apps log it and fall back to today's token-only behaviour (so a
Tailscale hiccup doesn't lock him out), and offers stop until it works again.

### Settings (opt-in)

His decision: **off by default**, so store users of aio-server see no change. One setting turns both offers and the
device check on: `AIO_TAILNET=1` in the app's environment (his pm2 config / `ecosystem.config.js`). Without it the apps
behave exactly as today. Same name in both apps. AIO Bridge's 8772 listener is always on (it only accepts offers from
the user's own tailnet), so anyone who opts in on their PC gets auto-pairing.

### Health signal (my call)

The device list can fail quietly (see Open risks), so each app's log says on start which mode it runs in
(`tailnet: on, 3 devices` / `tailnet: unavailable, token only`), and AIO Bridge's panel shows "Paired with <host>" only
after a real offer, so a missing offer is visible as the panel staying empty.

## Tests

- tailnet.js: parse a recorded `tailscale status --json` (fixture from DESKTOP-ORION, IPs kept, keys stripped);
  `allowed` for self, his phone, a foreign-user peer, a non-tailnet IP, `::ffff:` form; offer retry/ack with a fake
  fetch.
- aio-server / even-agent: handler refuses a non-allowed IP with the right token (403), accepts an allowed IP with the
  right token, keeps 401 for the wrong token; token-only fallback when the device list is unavailable.
- AIO Bridge (unit): offer rules — source ≠ url host → 403, non-100.64 source → 403, bad app/url/token → 400, accepted
  offer calls the panel's save and switches it on.
- On device: with both panels cleared, start the PC apps, open AIO Bridge → both panels Connected within 60 s; a curl to
  aio-server from the MacBook (allowed device for even-agent, not aio-server) → 403.

## Left to the builder

- How AIO Bridge finds the Tailscale interface address and rebinds (interface name differs by Android build).
- Whether the 8772 listener is a second `BridgeServer` with its own small front or a separate tiny NanoHTTPD class.
- Exact panel wording besides "Paired with <host>".

## Existing callers (checked)

The phone's saved URLs are already the Tailscale ones (`http://100.84.78.41:18795` and `:18789`), so the device check
breaks no saved setup. No other aio-server caller is known; LAN callers would be refused once he opts in, by design.

## Open risks (first build step: one spike covering both)

**Spike results (2026-12-21):** both pass. A listener on the phone's Tailscale address (`100.118.44.69:8772`, via
`adb shell toybox nc`) received a curl from the PC. A pm2-started script ran `tailscale status --json` from PATH as
user `moshe` (elevated) and saw `DESKTOP-ORION` with 3 peers.

- **Inbound to the phone over Tailscale.** Tailscale on Android must deliver incoming TCP to an app's socket bound to
  the tun address. Expected to work, unverified. Spike: bind 8772 on the phone, curl it from the PC over Tailscale.
- **`tailscale status --json` from the pm2 service.** pm2 runs as the Windows service `pm2.exe` (its node processes
  aren't owned by his user), so the apps run as a service account, not as `moshe`. The Tailscale CLI may refuse an
  account that isn't the signed-in one. Spike: run the command from a pm2-started script and log the result. If it's
  refused, fix it before building (Tailscale unattended mode, or run these apps as his user); the plan must not ship a
  check that silently falls back forever.
- Samsung battery limits: the listener lives in `BridgeService`, which already runs unrestricted.
