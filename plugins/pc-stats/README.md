# PC Stats

Live PC metrics on the G2 glasses: up to 12 tiles with 60 s sparklines in a grid you lay out on the phone, or a plain
text view. Also a dashboard widget.

- Package: `com.mosherif.pcstats` (Even Hub beta, version in `app.json`)
- Needs: **[AIO Bridge](../../aio-bridge/README.md)** on the Android phone, and
  **[aio-server](../../aio-server/README.md)** on a Windows PC with an NVIDIA GPU, reachable from the phone (Tailscale).

Metrics: CPU % · CPU °C · CPU W · RAM % · RAM GB · PING ms · VRAM % · VRAM GB · FPS · GPU % · GPU °C · GPU W. A tile
turns "hot" past its limit (for example CPU ≥ 95 %, GPU ≥ 83 °C, FPS < 30). Anything the PC can't read shows `--`.

## Set up (once)

On the PC (details in the [aio-server README](../../aio-server/README.md)) (Node 24):

1. `cd aio-server`, run `node server.js` once: it creates `token.txt`. Stop it, then from an **admin** PowerShell:
   `pm2 start server.js --name aio-server` and `pm2 save`. Admin (or your user in **Performance Log Users**) is needed
   for FPS.
2. CPU temperature: HWiNFO in **Sensors-only** mode with **Auto Start**, and **Enable reporting to Gadget** for **DTS →
   CPU Package**.
3. FPS: PresentMon 2.6.1 console at `C:\Tools\PresentMon\PresentMon.exe`. GPU figures come from `nvidia-smi`.

On the phone:

4. AIO Bridge → **PC Stats**: server `http://<PC Tailscale IP>:18795`, token from `aio-server/token.txt`.
5. Open PC Stats on the glasses and tap **Allow** in AIO Bridge when it asks.

## Use it

- **Glasses:** tap the temple or the ring to switch grid ↔ text. Double tap exits.
- **Phone page:**
  - **Layout**: pick Columns and Rows (1–4 each), then the metric in each cell. A metric already in use is greyed out.
  - **Ping server**: what PING measures: Google (`www.google.com`, default), Cloudflare, Google DNS, or **Custom…** (any
    host or URL).
  - **Glasses refresh**: how often the glasses poll (1, 2 or 5 s; default 1 s). **Widget refresh**: how often AIO Bridge
    updates the dashboard widget (15 s, 30 s, 1 min or 5 min; default 1 min).
- **Dashboard widget:** add PC Stats in the Even app's dashboard widgets. AIO Bridge sends its pictures to the relay at
  the widget refresh rate; the widget reads them from there. The [relay](../../relay/README.md) keeps the last copy
  after you remove the app in AIO Bridge.

## Troubleshooting

| You see                  | Do this                                                                                 |
| ------------------------ | --------------------------------------------------------------------------------------- |
| PC offline               | Check aio-server runs (`pm2 ls`), Tailscale is up, and the address/token in AIO Bridge. |
| CPU °C shows `--`        | Start HWiNFO with Gadget reporting on for CPU Package.                                  |
| FPS shows `--`           | Run aio-server as admin; check PresentMon's path. FPS needs a game in front.            |
| Update AIO Bridge        | Your AIO Bridge is too old for the refresh settings: install the latest one.            |
| Not allowed · tap to ask | Tap on the glasses, then **Allow** in AIO Bridge.                                       |

## Develop

```powershell
npm install
npm test
npm run dev
```

Open the dev URL in the Even app: `evenhub qr --url http://<PC IP>:5173`. Widget files: `public/widget/` (`fixture.json`
is sample data).

Package: `npm run build`, then `evenhub pack app.json dist -o pc-stats.ehpk`. Store text and assets:
[store-listing.md](store-listing.md).
