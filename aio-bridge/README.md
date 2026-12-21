# AIO Bridge

An Android app that lets Even Hub plugins on your G2 glasses use your phone. It runs a small hub on the phone
(`127.0.0.1:8770`); plugins call it with the [aio/1 protocol](../protocol/README.md), and it talks to the TV, the
batteries and your PC.

- Package: `com.mosherif.aiobridge`, version `1.0.3` (`app/build.gradle.kts`). Android 8.0 (API 26) or newer.
- Needs for the build: JDK 17 and the Android SDK.
- It keeps running in the background (a foreground service with a notification). After a reboot it starts by itself.

## Install

Easiest: the APK from the [latest release](https://github.com/sheriffMoose/aio-bridge/releases/latest). To build it:

```powershell
cd aio-bridge
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## Set up (once)

1. Open **AIO Bridge**. It starts its service and asks for **Notifications** and **Nearby devices**: allow both (see
   Permissions).
2. Samsung: **Settings → Apps → AIO Bridge → Battery → Unrestricted**, or Samsung's battery saver stops the service.
   Samsung also delivers the boot signal about 2 minutes after a reboot, so give it that long.
3. Turn on the panels you use (next section).
4. Open a glasses plugin. The glasses say **Tap Allow on your phone** and AIO Bridge shows **Allow `<plugin>` to use
   `<modules>`?** (also as a notification with **Allow** and **Deny**). Tap **Allow**. Only allow apps you just opened.
5. Optional: tap the picture of the glasses at the top and pick your frame and colour.

## Panels

| Panel                   | What it does                                                                                                                                       | Set up                                                                                                                                     |
| ----------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------ |
| **Google TV**           | Sends remote keys from [TV Remote](../plugins/tv-remote/README.md) to your TV.                                                                     | Phone and TV on the same Wi-Fi. Tap your TV in the list (or type its IP), type the code the TV shows, tap **Pair**. **Forget** removes it. |
| **Battery Status**      | Shares the phone's, earbuds' and watch's battery, and the glasses' and ring's over Bluetooth, with [Battery Status](../plugins/battery/README.md). | Switch on. Tap **Allow Nearby devices** if asked.                                                                                          |
| **Agent notifications** | Shows even-agent's background task results (done, failed, needs your OK) as phone notifications, which the Even app mirrors to the glasses.        | Server `http://<PC Tailscale IP>:18789`, token from even-agent's `token.txt`, **Save**, switch on. Phone needs Tailscale.                  |
| **PC Stats**            | Reads your PC's numbers from [aio-server](../aio-server/README.md) for [PC Stats](../plugins/pc-stats/README.md).                                  | Server `http://<PC Tailscale IP>:18795`, token from `aio-server/token.txt`, **Save**. Status shows Connected or Can't reach the PC.        |
| **Access**              | Lists the glasses apps you allowed and what each can use. **Remove** takes access back; it asks again next time.                                   | none                                                                                                                                       |

The glasses and ring cells at the top show each device's battery and whether it is connected.

Dashboard widgets: Battery Status and PC Stats widgets are uploaded by this app to the [relay](../relay/README.md)
(Battery about every minute, PC Stats at the plugin's **Widget refresh**), because Even Hub widgets need an HTTPS
address. Removing an app in **Access** stops its uploads.

## Permissions

| Permission                 | Why                                                                                                                         |
| -------------------------- | --------------------------------------------------------------------------------------------------------------------------- |
| Internet, network state    | Talk to the TV, aio-server, even-agent and the relay.                                                                       |
| Nearby devices (Bluetooth) | Earbuds' battery, and whether the glasses and ring are connected. Without it those show "Allow Nearby devices to see this". |
| Notifications              | Pairing requests and agent notifications.                                                                                   |
| Foreground service, boot   | Keep the hub running, and start it after a reboot.                                                                          |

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

| Method                                     | What it does                                                                                                    |
| ------------------------------------------ | --------------------------------------------------------------------------------------------------------------- |
| `hub.health`                               | Protocol, version and modules (no token needed)                                                                 |
| `hub.pair {name, modules}`                 | Asks you on the phone; returns `{token}`                                                                        |
| `hub.events {topics, after}`               | Long-poll for events: `tv.state`, `battery.changed`, `battery.devices_changed`                                  |
| `rpc.discover`                             | OpenRPC document of every enabled module                                                                        |
| `tv.key {key}`                             | `up down left right ok back home playpause volup voldown mute power`. Errors 1 `tv_unreachable`, 2 `not_paired` |
| `tv.status`                                | `{paired, connected, name}`                                                                                     |
| `tv.connect` / `tv.disconnect`             | Re-open or drop the TV link (the next key also reconnects)                                                      |
| `battery.level`, `battery.devices`         | The phone's battery, and every device that reports one                                                          |
| `pc.metrics {ping, layout, widgetRefresh}` | One poll of aio-server (error 1 not configured, 2 PC unreachable)                                               |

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
