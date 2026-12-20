# Battery Status: G2 and R1 levels over Bluetooth (short design)

Date: 2026-12-20. Branch: `aio-bridge-agent`. Proven by the spike on `aio-bridge-ring-ble-spike` (`DebugRingSpike.kt`).

## Why

The G2's and R1's battery levels came from the Even app's ongoing notification. AIO Bridge's notification reader is
often allowed but unbound, so the levels only appeared after opening the glasses plugin (which reports the G2's level
itself). Mostafa wants AIO Bridge to get both levels on its own, from the devices, and to drop the notification route.

## Goals

- The app's gauges, the dashboard widget and the glasses plugin show the G2's and the R1's level without opening the
  plugin and without notification access.
- The R1 also reports charging state (1 charging, 2 not, 3 full); the G2 reports a charging flag.

## Non-goals and anti-goals

- No background polling: AIO Bridge asks only when something wants a level (his choice, option A).
- Never write the ring's CCCD (in the spike that preceded the ring dropping its link) and never send anything but the
  two read requests below. Breaking the Even app's link to either device is a failure even if a level shows.
- No fallback to the notification.

## Approaches

1. **Short-lived connection per ask, inside Battery Status (chosen).** Open an AIO Bridge GATT client on the link
   the Even app already holds (~60 ms in the spike), send one request, wait for the reply, close.
2. Keep the clients open: only useful with background polling, which he declined; keeps the devices busy for nothing.
3. A separate module app via the SDK: a second install for something the built-in Battery Status already owns.

He chose "ask only when someone looks" (A) over background polling every 5 min (B) and plugin-open-only (C).

## Decided

- **Asks happen on demand**: when `level`/`devices`, the widget or the app's gauges need the G2/R1 level and the last
  answer is older than 1 min. One ask is shared by everyone waiting on it.
- **Wait up to 1.5 s** for a fresh answer before replying (the spike answered in under 1 s); past that, reply with the
  last answer if it is under 10 min old, else no level.
- **No answer means no gauge**: the device is left out of `devices` and the widget, and the app's gauge shows only the
  dimmed picture (commit `cc5b7d8`).
- **`devices_changed`** fires when a new answer differs from the last (level or charging).
- **Requests (exact bytes from the spike):**
  - G2, either arm, write `00002760-08c2-11e1-9073-0e8ac72e5401` without response, reply on `…5402` (comes from the
    right arm): `aa 21 seq len 01 01 09 20` + `G2SettingPackage{commandId 2, magicRandom, deviceReceiveRequestFromApp
    {settingInfoType 1}}` + CRC-16/CCITT-FALSE of the payload, LE. Reply: sid 0x09, commandId 2, field 4 →
    `battery` (12), `chargingStatus` (13). Match the reply by our magicRandom.
  - R1, write `bae80012-4f05-4503-8e65-3af1f7329d1f` without response, reply on `bae80013` (notifications already on;
    only `setCharacteristicNotification`, no CCCD write): fragment `00` + CRC-32 (poly 0x1edc6f41, init 0, LE) of
    the model; model `64 01 64 <serial LE> 00 00 01 0c 00 <crc16>` with CRC-16/MODBUS over the model, CRC bytes as
    zero. Reply: module 1, cmd 0, sub 1, status 3, our serial; payload `[percent, state, …]`.
- **Removed**: `EvenNotification` (class, manifest listener, the rebind in `BridgeService`, the app's notification
  access prompt and its setup check), and the `hub.device` report as a G2 battery source in the widget and the app.

## Left to the builder

- File layout (one `EvenBle.kt` in `battery/` is expected), the serial/magicRandom/seq choice (vary them, avoid the
  Even app's ranges seen in the spike: magicRandom ~100–450, ring serials ~80–110).
- Which G2 arm to write to (the spike used both; the right arm always answered).
- Unit tests for request bytes and reply decoding against the spike's captured bytes, e.g. request
  `00f6efb6786401645e7a0000010c005a72` and reply payload `[0x60, 0x02, …]` → 96%, not charging.
