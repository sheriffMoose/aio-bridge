<div align="center">

<img src="docs/assets/banner.svg" alt="even-labs: plugins, a phone hub and an open protocol for the Even Realities G2 glasses" width="100%">

<br>

[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-39ff6a?style=flat-square&labelColor=0b1a10)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/sheriffMoose/even-labs?style=flat-square&color=39ff6a&labelColor=0b1a10&label=AIO%20Bridge)](https://github.com/sheriffMoose/even-labs/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-39ff6a?style=flat-square&labelColor=0b1a10&logo=android&logoColor=white)
![TypeScript](https://img.shields.io/badge/plugins-TypeScript%20%2B%20Vite-39ff6a?style=flat-square&labelColor=0b1a10&logo=typescript&logoColor=white)
![Kotlin](https://img.shields.io/badge/hub-Kotlin-39ff6a?style=flat-square&labelColor=0b1a10&logo=kotlin&logoColor=white)
[![PRs welcome](https://img.shields.io/badge/PRs-welcome-39ff6a?style=flat-square&labelColor=0b1a10)](CONTRIBUTING.md)

**[Plugins](#the-plugins)** · **[How it works](#how-it-works)** · **[Quick start](#quick-start)** ·
**[Develop](#develop)** · **[Repository map](#repository-map)** · **[Contributing](CONTRIBUTING.md)**

</div>

---

Your G2 glasses run Even Hub plugins inside the Even app, which can't reach your TV, your PC or your other devices on its
own. **even-labs** fills that gap: a set of glasses plugins, **AIO Bridge** (an Android hub on the same phone that does
the reaching), and **aio/1**, the open protocol between them, so any app can add its own module.

<div align="center">
<img src="docs/assets/tv-remote-hud.jpg" alt="TV Remote on the G2 HUD, over a living room" width="80%">
<br><sub><i>TV Remote as it reads through the lenses (mockup: the transparent simulator capture over a room photo)</i></sub>
</div>

## <img src="docs/assets/icons/extension.svg" width="26" height="26" align="top" alt=""> The plugins

<div align="center">
<img src="docs/assets/gallery.png" alt="TV Remote, Battery Status, PC Stats, SmartThings Hub and YouTube Music on the 576×288 G2 display" width="100%">
</div>

| &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;Plugin&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; | What you get on the lenses                                                                                           | Needs                                                   |
| ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------- |
| <img src="docs/assets/icons/tv-remote.png" width="24" height="24" align="top" alt="">&nbsp;**[TV&nbsp;Remote](plugins/tv-remote/README.md)**                                                                                                           | A Google TV remote: swipe to navigate, tap for OK, hold to cycle modes (arrows, volume, power, home, back).          | A Google TV paired in AIO Bridge                        |
| <img src="docs/assets/icons/battery.png" width="24" height="24" align="top" alt="">&nbsp;**[Battery&nbsp;Status](plugins/battery/README.md)**                                                                                                          | Battery rings for the phone, glasses, R1 ring, earbuds and watch, plus a dashboard widget.                           | AIO Bridge only                                         |
| <img src="docs/assets/icons/pc-stats.png" width="24" height="24" align="top" alt="">&nbsp;**[PC&nbsp;Stats](plugins/pc-stats/README.md)**                                                                                                              | 12 live PC metrics (CPU, GPU, RAM, ping, FPS…) with 60 s sparklines, in a grid you lay out on the phone.             | [aio-server](aio-server/README.md) on the PC, Tailscale |
| <img src="docs/assets/icons/smartthings.png" width="24" height="24" align="top" alt="">&nbsp;**[SmartThings&nbsp;Hub](plugins/smartthings/README.md)**                                                                                                 | Your SmartThings switches as bulb tiles in four layouts; swipe and tap to switch them.                               | SmartThings sign-in in AIO Bridge                       |
| <img src="docs/assets/icons/youtube-music.png" width="24" height="24" align="top" alt="">&nbsp;**[YouTube&nbsp;Music&nbsp;Player](plugins/youtube-music/README.md)**                                                                                   | What's playing on the phone with synced lyrics; previous, play/pause, next and volume. Any app's media player works. | Media with notification access in AIO Bridge            |

## <img src="docs/assets/icons/account_tree.svg" width="26" height="26" align="top" alt=""> How it works

<div align="center">
<img src="docs/assets/architecture.svg" alt="G2 glasses talk to the Even app over Bluetooth; plugins call AIO Bridge over aio/1; AIO Bridge reaches Google TV, SmartThings, the PC, a Wear OS watch and the relay" width="100%">
</div>

1. **Plugins** run in the Even app on your phone and draw on the 576×288 G2 display.
2. They call **AIO Bridge** at `127.0.0.1:8770` with **[aio/1](protocol/README.md)**: JSON-RPC 2.0 over HTTP, with
   OpenRPC manifests so `rpc.discover` tells a plugin exactly what each module offers.
3. The first time a plugin connects, you approve it on the phone (**Allow `<plugin>` to use `<modules>`?**). You can take
   access back any time in the **Access** panel.
4. AIO Bridge does the work: TV keys over your Wi-Fi, SmartThings calls, media controls and lyrics, PC metrics over Tailscale, and uploads to the
   **[relay](relay/README.md)** because dashboard widgets need an HTTPS address.

## <img src="docs/assets/icons/rocket_launch.svg" width="26" height="26" align="top" alt=""> Quick start

> [!TIP]
> Five minutes, no build tools: install the APK, then open a plugin.

1. **Install AIO Bridge** on your Android phone from the
   [latest release](https://github.com/sheriffMoose/even-labs/releases/latest). Open it and allow notifications.
   On Samsung, also set **Battery → Unrestricted** (the panel has a button for it). Details:
   [aio-bridge/README.md](aio-bridge/README.md).
2. **Switch on the panels** you want and finish their setup:

   | Plugin               | Setup in AIO Bridge                                                                             |
   | -------------------- | ----------------------------------------------------------------------------------------------- |
   | TV Remote            | **Google TV** panel → find your TV → enter the code it shows                                    |
   | Battery Status       | Nothing more: works right away                                                                  |
   | PC Stats             | Start [aio-server](aio-server/README.md) on the PC, then tap **Pair** in the **PC Stats** panel |
   | SmartThings Hub      | **SmartThings** panel → sign in                                                                 |
   | YouTube Music Player | **Media** panel → **Turn on** notification access                                               |

3. **Open the plugin** on your glasses. They say **Tap Allow on your phone**: tap **Allow** in AIO Bridge. Done.

## <img src="docs/assets/icons/code.svg" width="26" height="26" align="top" alt=""> Develop

<table>
<tr><th>Glasses plugins</th><th>AIO Bridge (Android)</th><th>aio-server (PC)</th></tr>
<tr valign="top"><td>

```powershell
cd plugins\<plugin>
npm install
npm test
npm run dev
```

</td><td>

```powershell
cd aio-bridge
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

</td><td>

```powershell
cd aio-server
npm test
npm start
```

</td></tr>
</table>

- **Try a plugin on the glasses:** run `evenhub qr --url http://<PC IP>:5173` and scan the QR with the Even app. Phone
  and PC on the same Wi-Fi, dev server kept running.
- **Package a plugin:** `npm run build`, then `evenhub pack app.json dist -o <name>.ehpk`.
- **Add your own module:** any Android app can extend the hub. Extend `AioModuleService` from
  [`aio-bridge/sdk/`](aio-bridge/README.md#add-your-own-module); [`samples/battery/`](aio-bridge/samples/battery) is a
  working example.
- **Call the hub from a plugin:** copy the one-file [`aio-client.ts`](plugins/aio-client/README.md).

## <img src="docs/assets/icons/folder_open.svg" width="26" height="26" align="top" alt=""> Repository map

```text
even-labs/
├── aio-bridge/          Android hub (Kotlin) · 127.0.0.1:8770
│   ├── app/             the AIO Bridge app and its built-in modules
│   ├── sdk/             AioModuleService, to add a module from your own app
│   ├── samples/battery/ example module app
│   └── wear/            Wear OS app that reports the watch battery
├── plugins/
│   ├── tv-remote/       TV Remote
│   ├── battery/         Battery Status
│   ├── pc-stats/        PC Stats
│   ├── smartthings/     SmartThings Hub
│   ├── youtube-music/   YouTube Music Player
│   └── aio-client/      one-file TypeScript client for aio/1
├── protocol/            aio/1 spec, JSON schemas and examples
├── aio-server/          PC metrics server (Node, no dependencies) · port 18795
├── relay/               Cloudflare Worker for dashboard widgets
└── docs/                design specs, plans and reports (docs/superpowers/)
```

## <img src="docs/assets/icons/handshake.svg" width="26" height="26" align="top" alt=""> Contributing

Bug reports, new plugins and new modules are all welcome. Read **[CONTRIBUTING.md](CONTRIBUTING.md)** for the setup,
the checks to run and how to write a commit.

## <img src="docs/assets/icons/license.svg" width="26" height="26" align="top" alt=""> License and credits

even-labs is released under the **[Apache License 2.0](LICENSE)**. Copyright © 2026 Mostafa Sherif.

- TV protocol code is ported from [androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0).
- Icons are [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0). See
  [`aio-bridge/NOTICE`](aio-bridge/NOTICE).
- QR codes on the pairing page use [qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator) (MIT).
- The living-room photo in the TV Remote mockup is by [Vlad Khmara](https://unsplash.com/@hvdesignhv) on
  [Unsplash](https://unsplash.com/photos/9PRDJ6XRp4c) ([Unsplash License](https://unsplash.com/license)).

<sub>even-labs is an independent project, not affiliated with or endorsed by Even Realities, Google or Samsung.</sub>
