# even-labs

Plugins for the Even Realities G2 glasses, plus the phone and PC apps they talk to.

```
G2 glasses ── Even app (runs the plugins) ──▶ AIO Bridge on your phone ──▶ Google TV, batteries
                                                      │                  └▶ your PC (aio-server) over Tailscale
                                                      └▶ relay (Cloudflare) ──▶ dashboard widgets
```

## The parts

| Part                                                                      | What it is                                                                                                                                                |
| ------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [`aio-bridge/`](aio-bridge/README.md)                                     | **AIO Bridge**, an Android app (Kotlin): a module hub on the phone at `127.0.0.1:8770`. Panels: Google TV, Battery Status, Agent notifications, PC Stats. |
| [`aio-bridge/sdk/`](aio-bridge/README.md#add-your-own-module)             | The module SDK: extend `AioModuleService` to add a module from your own Android app.                                                                      |
| [`aio-bridge/samples/battery/`](aio-bridge/README.md#add-your-own-module) | An example module app: `sample.level` and the `sample.changed` event.                                                                                     |
| [`protocol/`](protocol/README.md)                                         | **aio/1**, the open protocol (JSON-RPC 2.0 + OpenRPC manifests), with schemas and examples.                                                               |
| [`plugins/aio-client/`](plugins/aio-client/README.md)                     | A one-file TypeScript client for plugins.                                                                                                                 |
| [`plugins/tv-remote/`](plugins/tv-remote/README.md)                       | **TV Remote**, an Even Hub plugin: a Google TV remote on the glasses.                                                                                     |
| [`plugins/battery/`](plugins/battery/README.md)                           | **Battery Status**, an Even Hub plugin: battery rings for the phone, glasses, ring and Bluetooth devices, plus a widget.                                  |
| [`plugins/pc-stats/`](plugins/pc-stats/README.md)                         | **PC Stats**, an Even Hub plugin: 12 live PC metrics with 60 s sparklines in a grid you lay out on the phone, or a text view.                             |
| [`plugins/smartthings/`](plugins/smartthings/README.md)                   | **SmartThings Hub**, an Even Hub plugin: your SmartThings switches as a grid of bulb tiles (4 layouts); swipe and tap to switch them.                     |
| [`aio-server/`](aio-server/README.md)                                     | **aio-server**, the PC app (Node, no dependencies, port 18795): CPU, GPU, RAM, ping and FPS for PC Stats.                                                 |
| [`relay/`](relay/README.md)                                               | A Cloudflare Worker that holds the latest dashboard widget, because Even Hub widgets need an HTTPS address.                                               |
| [`docs/`](docs/)                                                          | Design specs, plans and notes (`docs/superpowers/`).                                                                                                      |

## Start here

1. Install **AIO Bridge** on the phone: [aio-bridge/README.md](aio-bridge/README.md) (build or release APK, Samsung
   battery setting, panels).
2. Pick a plugin and follow its README:
   - [TV Remote](plugins/tv-remote/README.md): pair your TV in AIO Bridge first.
   - [Battery Status](plugins/battery/README.md): works right after step 1.
   - [PC Stats](plugins/pc-stats/README.md): also set up [aio-server](aio-server/README.md) on the PC.
   - [SmartThings Hub](plugins/smartthings/README.md): sign in to SmartThings in AIO Bridge first.
3. The first time a plugin opens, the glasses say **Tap Allow on your phone**. Tap **Allow** in AIO Bridge.

## Run a plugin from source

Every plugin in `plugins/` is a Vite project with the same scripts:

```powershell
cd plugins\<plugin>
npm install
npm test
npm run dev
```

Open the dev URL in the Even app (`evenhub qr --url http://<PC IP>:5173` prints a QR). Phone and PC on the same Wi-Fi,
dev server kept running. To package: `npm run build`, then `evenhub pack app.json dist -o <name>.ehpk`.

## Credits

The TV protocol code is ported from [androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0). Icons
are [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0). See
[`aio-bridge/NOTICE`](aio-bridge/NOTICE). QR codes on the pairing page use
[qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator) (MIT).
