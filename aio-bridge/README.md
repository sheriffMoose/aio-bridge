# AIO Bridge

<p align="center"><img src="../docs/assets/architecture.svg" alt="AIO Bridge sits between the plugins in the Even app and your TV, SmartThings, PC, watch and the relay" width="100%"></p>

An Android app that lets Even Hub plugins on your G2 glasses use your phone. It runs a small hub on the phone
(`127.0.0.1:8770`); plugins call it with the [aio/1 protocol](../protocol/README.md), and it talks to the TV, the
batteries and your PC.

- Package: `com.mosherif.aiobridge`, version `1.0.5` (`app/build.gradle.kts`). Android 8.0 (API 26) or newer.
- Needs for the build: JDK 17 and the Android SDK.
- It keeps running in the background (a foreground service with a notification). After a reboot it starts by itself.

## Install

Easiest: the APK from the [latest release](https://github.com/sheriffMoose/even-labs/releases/latest). To build it:

```powershell
cd aio-bridge
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Set up (once)

1. Open **AIO Bridge**. It starts its service and asks for **Notifications**: allow it (see Permissions).
2. Turn on the panels you use (next section). Battery Status shows a checklist; tap the button next to each item that
   isn't done. Samsung: its **Battery unrestricted** button opens **Settings → Apps → AIO Bridge → Battery →
   Unrestricted**; without it Samsung's battery saver stops the service. Samsung also delivers the boot signal about 2
   minutes after a reboot, so give it that long.
3. PC Stats and Agent notifications: start [aio-server](../aio-server/README.md) / even-agent on the PC with
   `AIO_TAILNET=1`, then tap **Pair** next to your PC in the panel (or use **Scan QR code** / **Enter manually**).
4. Open a glasses plugin. The glasses say **Tap Allow on your phone** and AIO Bridge shows **Allow `<plugin>` to use
   `<modules>`?** (also as a notification with **Allow** and **Deny**). Tap **Allow**. Only allow apps you just opened.
5. Optional: tap the picture of the glasses at the top and pick your frame and colour.

## Panels

Each panel has a switch (Access has none); tap the **ⓘ** for a short description. The header badges show the status and
the paired device. Panels are grouped as **On your glasses** (Google TV, Battery Status and any module apps), **From
your PC** (Agent notifications) and **Privacy** (Access); PC Stats, SmartThings and Media sit after the module apps.

| Panel                   | What it does                                                                                                                                                                                                 | Set up                                                                                                                                                                                                                                                                                  |
| ----------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Google TV**           | Sends remote keys from [TV Remote](../plugins/tv-remote/README.md) to your TV.                                                                                                                               | Phone and TV on the same Wi-Fi. Tap your TV in the list (or type its IP), type the code the TV shows, tap **Pair**. **Forget** removes it. TV Remote's phone page can also pair, switch and forget TVs (see its README).                                                                |
| **Battery Status**      | Shares the phone's, earbuds' and watch's battery, and the glasses' and ring's over Bluetooth, with [Battery Status](../plugins/battery/README.md).                                                           | Switch on and open it: a checklist (Bluetooth, Nearby devices, Glasses, Ring (optional), Notifications, Battery unrestricted) with a button for each missing item.                                                                                                                      |
| **Agent notifications** | Shows even-agent's background task results (done, failed, needs your OK) as phone notifications, which the Even app mirrors to the glasses.                                                                  | Pick or scan: tap **Pair** next to your PC (even-agent started with `AIO_TAILNET=1`), or **Scan QR code** from `http://<PC Tailscale IP>:18789/pair`, or **Enter manually** (server and token from `token.txt`). Needs Tailscale on the phone.                                          |
| **PC Stats**            | Reads your PC's numbers from [aio-server](../aio-server/README.md) for [PC Stats](../plugins/pc-stats/README.md).                                                                                            | Pick or scan: tap **Pair** next to your PC (aio-server started with `AIO_TAILNET=1`), or **Scan QR code** from `http://127.0.0.1:18795/pair` on the PC, or **Enter manually** (`http://<PC Tailscale IP>:18795`, `aio-server/token.txt`). Status shows Connected or Can't reach the PC. |
| **SmartThings**         | Lists and switches your SmartThings switches and outlets for [SmartThings](../plugins/smartthings/README.md).                                                                                                | Tap **Sign in**: the browser opens SmartThings' sign-in, then comes back to `localhost:61973` on this phone. AIO Bridge keeps you signed in (tokens never leave the phone). **Sign out** forgets them.                                                                                  |
| **Media**               | Shows and controls what's playing (any app with a player in the notification panel) and finds synced lyrics for YouTube Music and apps Android lists as audio apps (YouTube Music, else LRCLIB) for [YouTube Music Player](../plugins/youtube-music/README.md). | Tap **Turn on** next to **Notification access** and allow AIO Bridge (only you can grant it); **Settings** opens it again.                                                                                                                                                              |
| **Access**              | Lists the glasses apps you allowed and what each can use. **Remove** takes access back; it asks again next time. An app that asks again under the same name replaces its old entry.                          | none                                                                                                                                                                                                                                                                                    |

**Forget** on a paired PC unpairs it. Found PCs offer themselves to the phone over Tailscale; nothing is saved until you
tap **Pair**. The paired PC updates its own address and token, and never switches a panel on or off.

Agent notifications needs even-agent, which is still experimental and isn't published yet.

The glasses and ring cells at the top show each device's battery and whether it is connected.

Dashboard widget: the Battery Status widget is uploaded by this app to the [relay](../relay/README.md) about every
minute, because Even Hub widgets need an HTTPS address. Removing an app in **Access** stops its uploads. (PC Stats has no
widget since plugin 1.0.4.)

## Permissions

| Permission                 | Why                                                                                                                                                                     |
| -------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Internet, network state    | Talk to the TV, aio-server, even-agent and the relay.                                                                                                                   |
| Nearby devices (Bluetooth) | Earbuds' battery, and whether the glasses and ring are connected. Without it those show "Allow Nearby devices to see this" (Battery Status's checklist has the button). |
| Notifications              | Pairing requests and agent notifications.                                                                                                                               |
| Foreground service, boot   | Keep the hub running, and start it after a reboot.                                                                                                                      |

## Watch battery (optional)

`wear/` is a small Wear OS app (same package id, so the phone app receives it). Open it once on the watch: it sends the
watch's battery now and every 15 minutes.

```powershell
cd aio-bridge
.\gradlew.bat :wear:assembleDebug
```

## Built-in methods

Full spec: [protocol/aio-1.md](../protocol/aio-1.md). Send `POST http://127.0.0.1:8770/rpc` with
`Authorization: Bearer <token>` from `hub.pair`. Ask `rpc.discover` for the exact params of every enabled module.

| Method                                    | What it does                                                                                                                                                                                    |
| ----------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `hub.health`                              | Protocol, version and modules (no token needed)                                                                                                                                                 |
| `hub.pair {name, modules}`                | Asks you on the phone; returns `{token}`                                                                                                                                                        |
| `hub.events {topics, after}`              | Long-poll for events: `tv.state`, `battery.changed`, `battery.devices_changed`, `media.state`                                                                                                   |
| `rpc.discover`                            | OpenRPC document of every enabled module                                                                                                                                                        |
| `tv.key {key}`                            | `up down left right ok back home playpause volup voldown mute power`. Errors 1 `tv_unreachable`, 2 `not_paired`                                                                                 |
| `tv.status`                               | `{paired, connected, name, tvs?}`                                                                                                                                                               |
| `tv.connect {host?}` / `tv.disconnect`    | Re-open or drop the TV link (the next key also reconnects); with `host`, switch to that paired TV (error 2)                                                                                     |
| `tv.find`                                 | Google TVs on this Wi-Fi: `{tvs: [{name, host}]}`                                                                                                                                               |
| `tv.pair {host, name?}`, `tv.code {code}` | Start pairing (the TV shows a code), then finish it. Errors 3 `pair_failed`, 4 `wrong_code`                                                                                                     |
| `tv.forget {host?}`                       | Forget the TV at `host` (the active one if omitted)                                                                                                                                             |
| `battery.level`, `battery.devices`        | The phone's battery, and every device that reports one                                                                                                                                          |
| `pc.metrics {ping}`                       | One poll of aio-server (error 1 not configured, 2 PC unreachable). `layout`, `widget`, `widgetRefresh` are accepted and ignored                                                                 |
| `smartthings.devices`                     | Switchable devices: `{devices: [{id, label, room, on, online}]}` (error 1 not signed in, 2 SmartThings unreachable)                                                                             |
| `media.state`, `media.art`                | What's playing `{available, title, artist, album, durationMs, positionMs, positionAt, playing, volume, maxVolume, artId, app}`; the cover as a 100×100 PNG. Event `media.state` on every change |
| `media.control {action, positionMs?}`     | `prev toggle next volDown volUp seek` (seek needs `positionMs`, 1.0.8+); returns the new state                                                                                                  |
| `media.lyrics`                            | Synced lines `{source, lines: [{ms, text}]}`; `source` is `ytmusic`, `lrclib` or null                                                                                                           |
| `smartthings.switch {id, on}`             | Turns a device on or off; returns `{on}` (errors 1, 2, 3 bad device id)                                                                                                                         |

## Add your own module

Any Android app can add features to the hub: [protocol/aio-1.md](../protocol/aio-1.md) section 2 is the contract, and
`sdk/` has `AioModuleService` to extend. `samples/battery/` is a small example (`sample.level`, event `sample.changed`):

```powershell
cd aio-bridge
.\gradlew.bat :samples:battery:assembleDebug
adb install -r samples\battery\build\outputs\apk\debug\battery-debug.apk
```

It shows up as a panel in AIO Bridge; switch it on. Binding is signature-level: a module app signed with a different key
than AIO Bridge can't be bound yet, so outside modules need a release-signing policy first (see
`../docs/superpowers/specs/2026-12-19-aio-bridge-module-hub-design.md`, open questions). The built-in modules (TV,
Battery, PC Stats) are part of the app.

## Develop

| Task                                                  | Command (from `aio-bridge/`)      |
| ----------------------------------------------------- | --------------------------------- |
| Unit tests (app)                                      | `.\gradlew.bat testDebugUnitTest` |
| Debug APK                                             | `.\gradlew.bat assembleDebug`     |
| All modules (`app`, `sdk`, `samples:battery`, `wear`) | `.\gradlew.bat build`             |

Debug builds only: tests without tapping the phone.

```powershell
adb shell am broadcast -n com.mosherif.aiobridge/.DebugApproveReceiver --es pair all
adb shell am broadcast -n com.mosherif.aiobridge/.DebugApproveReceiver --es enable <package>
```

The first allows every waiting pairing; the second switches a module app on.

Ports on the phone (loopback only): `8770` HTTP for plugins; `8771` the same over HTTPS with a self-signed certificate
(for widgets).

`tools/glasses.py` and `tools/icon.py` make the app's glasses and launcher art from Even Realities' store images; the
header of each says how to run it.

## Credits

The Google TV protocol code is ported from [androidtvremote2](https://github.com/tronikos/androidtvremote2)
(Apache-2.0). Icons are [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0). See
[NOTICE](NOTICE).

---

<sub>Part of <a href="../README.md">even-labs</a> · <a href="../LICENSE">Apache-2.0</a> · <a href="../CONTRIBUTING.md">Contributing</a></sub>
