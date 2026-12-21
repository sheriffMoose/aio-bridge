# even-labs

Plugins for the Even Realities G2 glasses, plus the phone app they talk to.

| Part                          | What it is                                                                                                                                                                                                                                                                                                                                                              |
| ----------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `aio-bridge/`                 | **AIO Bridge**, an Android app (Kotlin): a module hub on the phone at `127.0.0.1:8770`. Glasses plugins call phone features through it. Built-in modules: Google TV, Battery Status, PC Stats.                                                                                                                                                                          |
| `aio-bridge/sdk/`             | The module SDK: extend `AioModuleService` to add a module from your own Android app.                                                                                                                                                                                                                                                                                    |
| `aio-bridge/samples/battery/` | An example module app for other developers: `sample.level` and the `sample.changed` event.                                                                                                                                                                                                                                                                              |
| `protocol/`                   | **aio/1**, the open protocol (JSON-RPC 2.0 + OpenRPC manifests), with schemas and examples.                                                                                                                                                                                                                                                                             |
| `plugins/aio-client/`         | A one-file TypeScript client for plugins.                                                                                                                                                                                                                                                                                                                               |
| `plugins/tv-remote/`          | **TV Remote**, an Even Hub plugin (TypeScript). A Google TV remote on the glasses: D-pad, volume, Home, Power, Mute.                                                                                                                                                                                                                                                    |
| `plugins/battery/`            | **Battery Status**, an Even Hub plugin: battery rings for the phone, glasses, ring and Bluetooth devices.                                                                                                                                                                                                                                                               |
| `plugins/pc-stats/`           | **PC Stats**, an Even Hub plugin: 12 live PC metrics with 60 s sparklines in a grid you lay out on the phone page, or a text view.                                                                                                                                                                                                                                      |
| `aio-server/`                 | **aio-server**, the PC app (Node, no dependencies, port 18795): CPU, GPU, RAM, ping and FPS for PC Stats, read by AIO Bridge's **PC Stats** panel.                                                                                                                                                                                                                      |
| `aio-bridge/.../agent/`       | **Agent notifications**: holds even-agent's `/v1/events` stream open over Tailscale and shows each background task result (done, failed, needs your OK) as a phone notification, which the Even app mirrors to the glasses. Set up in AIO Bridge: **Agent notifications** → tap **Pair** next to your PC, or **Scan QR code** and scan `http://<PC Tailscale IP>:18789/pair` opened on the PC. **Enter manually** takes a server and token instead. |

## Build and install

### AIO Bridge (phone)

Needs JDK 17 and the Android SDK.

```powershell
cd aio-bridge
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Then on the phone:

1. Open **AIO Bridge** once. It starts its background service and keeps it running.
2. Samsung: **Settings → Apps → AIO Bridge → Battery → Unrestricted**, or the system stops the service.
3. After a reboot the bridge starts by itself. Samsung delivers the boot signal about 2 minutes after boot.

### TV Remote (glasses)

```powershell
cd plugins\tv-remote
npm install
npm test
npm run dev
```

Then open the dev URL in the Even app (`evenhub qr --url http://<PC IP>:5173` prints a QR for it). The phone and the
PC must be on the same Wi-Fi, and the dev server must keep running.

To package: `npm run build`, then `evenhub pack app.json dist -o tv-remote.ehpk`.

### Agent (glasses)

```powershell
cd plugins\agent
npm install
npm test
npm run dev
```

Open the dev URL in the Even app (`evenhub qr --url http://<PC IP>:5173`), then on the phone page enter the even-agent
address (`http://<PC Tailscale IP>:18789`) and its token (`token.txt`), and tap **Save**. even-agent and its speech
worker must be running. Tap on the glasses to talk and tap again to stop; double-tap exits.

To package: `npm run build`, then `evenhub pack app.json dist -o agent.ehpk`.

### PC Stats (glasses)

On the PC (Node 24):

1. `cd aio-server`, `node server.js` once: it creates `token.txt` (git-ignored). Stop it, then from an admin
   PowerShell: `pm2 start server.js --name aio-server`, `pm2 save`. Admin is needed for FPS.
2. CPU temperature: HWiNFO in **Sensors-only** mode with **Auto Start**, and in its sensor settings **Enable reporting
   to Gadget** for **DTS → CPU Package**.
3. FPS: PresentMon 2.6.1 console at `C:\Tools\PresentMon\PresentMon.exe`. GPU metrics come from `nvidia-smi`
   (NVIDIA only). Anything missing shows `--`.

In AIO Bridge: **PC Stats** → tap **Pair** next to your PC, or **Scan QR code** and scan the QR from
`http://127.0.0.1:18795/pair` opened on the PC (the page answers only the PC itself). **Enter manually** takes the
server `http://<PC Tailscale IP>:18795` and the token from `aio-server/token.txt`. **Forget** unpairs.

**Found over Tailscale (opt-in):** start aio-server (and even-agent) with `AIO_TAILNET=1` (under pm2: add it to the
app's `env` in `ecosystem.config.js`, or set it and run `pm2 restart <name> --update-env`). Each app finds your
Android devices with `tailscale status --json` and offers itself to AIO Bridge (port 8772 on the phone's Tailscale
address). A new PC shows up as a row to **Pair**; nothing is saved until you tap. The PC you're paired with updates
its address and token by itself, and never switches a panel on or off. The apps then refuse callers that aren't your
devices (aio-server: your Android devices only). See
[the design](docs/superpowers/specs/2026-12-21-pair-picker-qr-design.md).

```powershell
cd plugins\pc-stats
npm install
npm test
npm run dev
```

Open the dev URL in the Even app (`evenhub qr --url http://<PC IP>:5173`). On the glasses, tap switches grid ↔ text,
swipe down turns the display off (a tap wakes it) and double-tap exits. The phone page is the layout editor: grid size and the metric in each cell.
**Ping server** on the phone page picks what PING measures: Google (`www.google.com`, the default), Cloudflare, Google
DNS, or a custom host or URL. PC Stats has no dashboard widget since 1.0.4: the live view on the glasses is the point.

To package: `npm run build`, then `evenhub pack app.json dist -o pc-stats.ehpk`.

## Pair the TV (once)

1. Phone and TV on the same Wi-Fi.
2. Open AIO Bridge. Tap your TV in the list, or type its IP address.
3. Type the code the TV shows and tap **Pair**.
4. The status line shows **Connected**. **Forget** removes the pairing.

## Allow a glasses app (once per app)

The first time TV Remote (or any plugin) opens, the glasses say **Tap Allow on your phone** and AIO Bridge shows
"Allow TV Remote?" with the modules it wants. Tap **Allow**. **Glasses apps** in AIO Bridge lists every allowed app;
**Revoke** takes access back. If you tap Deny, the glasses say **Not allowed · tap to ask**: any tap asks again.

## Add a module

Any Android app can add features to the hub (see [protocol/aio-1.md](protocol/aio-1.md) and the example module app). Your own modules ship built into AIO Bridge; separate module apps are for other developers:

```powershell
cd aio-bridge
.\gradlew.bat :samples:battery:assembleDebug
adb install -r samples\battery\build\outputs\apk\debug\battery-debug.apk
```

It appears as a panel in AIO Bridge; switch it on. A module app signed with a different key than AIO Bridge
can't be bound (the permission is signature-level), so third-party modules need the hub's release signing policy
first (see the design doc's open questions).

## Using TV Remote

Hold cycles the mode. The outline on the glasses shows which one is active.

| Mode                 | Swipe                                                          | Tap      | Hold      |
| -------------------- | -------------------------------------------------------------- | -------- | --------- |
| ↔ Navigate (start)   | Left / Right                                                   | OK       | → ↕       |
| ↕ Navigate           | Up / Down                                                      | OK       | → Volume  |
| Volume (bottom row)  | Vol + / Vol −                                                  | Mute     | → Buttons |
| Buttons (top 2 rows) | move the ring: Power, Connection, Disconnect, Back, Home, Mute | press it | → ↔       |

- Double tap **exits** (the glasses' exit dialog).
- Power, Connection, Disconnect and Home return to ↔; Back and Mute stay in Buttons.
- Connection shows the TV name; pressing it reconnects.

## Bridge API (aio/1)

One endpoint on the phone: `POST http://127.0.0.1:8770/rpc`, JSON-RPC 2.0, `Authorization: Bearer <token>` from
`hub.pair`. Full spec: [protocol/aio-1.md](protocol/aio-1.md).

| Method                         | What it does                                                                                                    |
| ------------------------------ | --------------------------------------------------------------------------------------------------------------- |
| `hub.health`                   | Protocol, version and modules (no token needed)                                                                 |
| `hub.pair {name, modules}`     | Asks the user on the phone; returns `{token}`                                                                   |
| `hub.events {topics, after}`   | Long-poll for events, e.g. `tv.state`, `battery.changed`                                                        |
| `rpc.discover`                 | OpenRPC document of every enabled module                                                                        |
| `tv.key {key}`                 | `up down left right ok back home playpause volup voldown mute power`. Errors 1 `tv_unreachable`, 2 `not_paired` |
| `tv.status`                    | `{paired, connected, name}`                                                                                     |
| `tv.connect` / `tv.disconnect` | Re-open or drop the TV link (the next key also reconnects)                                                      |

Debug builds only, for tests without touching the phone:
`adb shell am broadcast -n com.mosherif.aiobridge/.DebugApproveReceiver --es pair all` allows waiting pairings;
`--es enable <package>` switches a module on.

## Credits

The TV protocol code is ported from [androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0).
Icons are [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0). See
`aio-bridge/NOTICE`.
QR codes on the pairing page use [qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator) (MIT).
