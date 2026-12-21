# Pair picker and QR — design (2026-12-21)

Builds on [tailnet auto-pairing](2026-12-21-tailnet-auto-pairing-design.md) (branch `tailnet-pairing`).

## Intent

AIO Bridge's **PC Stats** and **Agent notifications** panels drop the address and token boxes. Like the **Google TV**
panel, they show the PCs AIO Bridge found, each with a **Pair** button, plus **Scan QR code**. No typing, for him and
for PC Stats' store users (who don't run `AIO_TAILNET=1` and so never send offers: QR is their way in).

## Goals

- Pairing is a tap on a found PC, or a QR scan. Nothing to type.
- New PCs never pair by themselves: they wait for the tap (a change from the auto-pairing spec, which saved offers at
  once).
- Store users can pair PC Stats with a QR from their own aio-server.

## Non-goals

- iOS; pairing other modules (TV keeps its own flow); changing who the PC apps accept (device check unchanged).
- Opening AIO Bridge from the phone's camera app (`aiobridge://` links): any app or web page could fire one. The scan
  happens inside AIO Bridge only.

## Anti-goals

- A PC appearing in the list that the user didn't start (offers keep the tailnet rules: source in 100.64.0.0/10, url
  host = source).
- The token visible to anything off the PC (the QR page answers only the PC itself).
- Typing as the main path. It stays only as a hidden fallback.

## Approaches

1. **(Picked)** Found list fed by the existing offers (held until **Pair**) + in-app QR scan with Google's code
   scanner + a `/pair` page on each PC app that draws the QR.
2. Deep link from the phone's camera app instead of an in-app scanner: no new dependency, but any app or page can
   trigger it, and he asked for a scan button in the app.
3. QR printed in the terminal / pm2 log: no page needed, but store users don't read pm2 logs, and a QR in a log is hard
   to scan.

## What he sees (phone)

```
PC Stats                                   [Connected]
Paired with DESKTOP-ORION                  [Forget]
──────────────────────────────────────────────────────
Found on your Tailscale
  DESKTOP-ORION · 100.84.78.41              [Pair]
  (or: Looking for your PC…)
[Scan QR code]
Enter manually                (link; opens today's boxes)
```

- **Not paired:** found rows + **Scan QR code** + **Enter manually**. "Looking for your PC…" when the list is empty,
  with one line under it: "Start aio-server with AIO_TAILNET=1, or scan the QR from http://127.0.0.1:18795/pair on your
  PC." (Agent notifications: even-agent's address, see below.)
- **Paired:** "Paired with <host>" + **Forget**; the found list hides the paired PC; **Scan QR code** stays (re-pair).
- **Forget:** clears url, token and `paired_host` (Agent notifications: also switches off). Confirm dialog like the TV's
  Forget.
- **Enter manually:** shows today's address/token boxes and **Save** (unchanged behaviour, clears `paired_host`).
- The open panel refreshes when the found list changes (today the panel only redraws on `render()`; the found list must
  trigger it, the way TV discovery does with `found[host] = name`).

## Offers become "found" (phone)

`OfferServer` keeps the rules in `Offers.check`. What changes is what an accepted offer does:

| Offer from…                                            | Phone does                                                    | Replies |
| ------------------------------------------------------ | ------------------------------------------------------------- | ------- |
| the PC this panel is paired with (see "Same PC" below) | saves url and token if they changed; **never touches on/off** | 200     |
| any other PC                                           | adds/refreshes it in the panel's found list                   | 202     |

- **Paired** means the panel has a url and token saved, however they got there (Pair, QR, or typed). A typed setup has
  no `paired_host`; the panel then says "Paired with <url host>".
- **Same PC** (my call): the offer's url host:port equals the saved url's, **or** the offer's host name equals
  `paired_host`. The second covers a PC paired by QR over a LAN address that later offers from its Tailscale address:
  the saved url moves to the offered one silently. A typed setup without `paired_host` matches by url only.
- The 200 path never switches a panel on or off (final review I1: a PC restart re-offers, and must not undo the user's
  off switch). Only **Pair** and a QR scan switch a panel on.
- This also closes final review I2: a device of another tailnet member can at most add a row; nothing is saved without a
  tap.

- Found list: in memory, per panel (`pc`, `agent`), keyed by url, value `{ host, url, token, seenAt }`. An entry not
  re-offered for **3 minutes** drops off (PC gone).
- **Pair** on a row: `save(url, token)`, switch the panel on, set `paired_host`, remove the row. Same apply path as the
  auto-pairing spec's offers.

## Offers keep coming (PC, `tailnet.js`)

- Only a 200 counts as acknowledged (already true), so a found-but-not-paired PC keeps offering every 60 s and stays in
  the list.
- Acks **expire after 10 minutes**: after a phone Forget, or a phone restart (found list is in memory), the PC shows up
  again within 10 minutes without a PC restart. Change: `acked` becomes a map key → time.
- Copy the changed `tailnet.js` (+ test) into even-agent again (byte-identical apart from the header line).

## QR (PC side)

Payload: `aiobridge:pair?app=<pc|agent>&url=<url-encoded http://ip:port>&token=<token>&host=<host>`.

- Each PC app serves **`GET /pair`**: an HTML page with the QR, the app name, host, address, and "Scan this in AIO
  Bridge → <panel> → Scan QR code". Answered only when the caller is the PC itself: remote address `127.0.0.1`, `::1`,
  or the PC's own Tailscale IP. Others get 403. No token needed (anything on the PC can read `token.txt` anyway).
  `/pair` sits before the device check and token check in the handler, with its own rule.
- The QR is drawn in the browser by a vendored copy of **qrcode-generator** (Kazuhiko Arase, MIT, one JS file), served
  at `GET /pair/qrcode.js` (same local-only rule). aio-server stays dependency-free (vendored file, no npm package);
  license header kept, noted in the README credits.
- **Address in the QR:**
  - aio-server (binds 0.0.0.0): a picker on the page lists the PC's IPv4 addresses (Tailscale first, then LAN addresses
    from `os.networkInterfaces()`, no internal ones); the QR redraws for the one picked. Default: Tailscale if present,
    else the first LAN address. **With `AIO_TAILNET=1` only the Tailscale address is listed** (my call): the device
    check refuses LAN callers, so a LAN QR would pair and then fail with 403.
  - even-agent (binds its Tailscale IP only): that address, no picker. Its page is reached at
    `http://100.84.78.41:18789/pair` (127.0.0.1 doesn't reach it).
- aio-server logs `pair: open http://127.0.0.1:<port>/pair on this PC` at start; even-agent logs its own link.

## QR (phone side)

- **Scan QR code** opens Google's code scanner (`com.google.android.gms:play-services-code-scanner`, QR format only, no
  camera permission). The `app` module already depends on Play Services (`play-services-wearable`). On a phone without
  Play Services the button shows a toast "Scanning needs Google Play services; use Enter manually" (my call).
- Parse with a new pure `Qr.parse(text): Check` (same `Offer`/`Check` types as `Offers`): scheme `aiobridge:pair`, `app`
  must match the panel the scan was started from, `url` = `http://<canonical ipv4>:<1..65535>` (any IPv4: store users
  may use a LAN address), token and host rules as in `Offers`. No source check (the scan itself is the trust).
- Valid → same apply path as **Pair** (save, switch on, `paired_host` = host or "your PC"). Invalid → toast "That isn't
  an AIO Bridge pairing code" (or "That code is for Agent notifications" when `app` is the other panel).

## Also in this work (final review of auto-pairing)

- **Mode log (M1):** `tailnet.js` logs when the mode changes (`tailnet: on, <n> devices` ↔
  `tailnet: unavailable, token only`), not only at start, and the first non-200/202 reply per device
  (`tailnet: offer to <ip> got <code>`).
- **Ack expiry (M2):** covered by the 10-minute expiry above.
- **pm2 docs (M6):** README sections say how to set `AIO_TAILNET=1` under pm2 (ecosystem `env`, or
  `pm2 restart <name> --update-env` after setting it), and even-agent's README mentions it and the `/pair` page.

## Tests

- `tailnet.js`: ack expires after 10 min (fake `now`); 202 not acked.
- PC apps: `/pair` 200 HTML from 127.0.0.1 and the PC's Tailscale IP, 403 from another IP; page contains the payload for
  the default address; `/pair/qrcode.js` served; even-agent: `/pair` reachable without token.
- Phone (unit): offer from the paired PC → 200, token updated, on/off unchanged (panel off stays off); offer from the
  paired host name with a new url → 200 and url moved; typed setup matched by url only; from a new PC → 202 and found
  entry; entry expires after 3 min; `Qr.parse` good/bad cases (wrong scheme, wrong app, bad url, bad token, LAN IP
  accepted).
- Device: from cleared panels, the found row appears within 60 s, **Pair** connects; **Forget** then the row comes back
  within 10 min; scanning the `/pair` QR pairs PC Stats; **Enter manually** still works.

## Left to the builder

- Row and button styling (reuse the TV panel's `listRow` / `button`), toast wording beyond the above.
- Page layout and styling of `/pair` (plain, readable, dark like AIO Bridge).
- How the found list notifies the open activity (callback, LiveData-free; the TV discovery pattern is fine).
