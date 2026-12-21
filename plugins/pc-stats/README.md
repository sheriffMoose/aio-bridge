# PC Stats

Live PC metrics on the G2 glasses: up to 12 tiles with 60 s sparklines in a grid you lay out on the phone, or a plain
text view. Also a dashboard widget.

- Package: `com.mosherif.pcstats` (Even Hub beta, version in `app.json`)
- Needs: **AIO Bridge** on the Android phone, and **aio-server** (`../../aio-server`) on a Windows PC with an NVIDIA
  GPU, reachable from the phone (Tailscale).

Metrics: CPU % · CPU °C · CPU W · RAM % · RAM GB · PING ms · VRAM % · VRAM GB · FPS · GPU % · GPU °C · GPU W. A tile
turns "hot" past its limit (for example CPU ≥ 95 %, GPU ≥ 83 °C, FPS < 30). Anything the PC can't read shows `--`.

## Set up (once)

On the PC (Node 24):

1. `cd aio-server`, run `node server.js` once: it creates `token.txt`. Stop it, then from an **admin** PowerShell:
   `pm2 start server.js --name aio-server` and `pm2 save`. Admin (or your user in **Performance Log Users**) is needed
   for FPS.
2. CPU temperature: HWiNFO in **Sensors-only** mode with **Auto Start**, and **Enable reporting to Gadget** for **DTS →
   CPU Package**.
3. FPS: PresentMon 2.6.1 console at `C:\Tools\PresentMon\PresentMon.exe`. GPU figures come from `nvidia-smi`.

On the phone:

4. AIO Bridge → **PC Stats**: tap **Pair** next to your PC (needs aio-server started with `AIO_TAILNET=1` and
   Tailscale on both), or tap **Scan QR code** and scan the QR from `http://127.0.0.1:18795/pair` opened on the PC.
   **Enter manually** takes the server `http://<PC Tailscale IP>:18795` and the token from `aio-server/token.txt`.
5. Open PC Stats on the glasses and tap **Allow** in AIO Bridge when it asks.

## Use it

- **Glasses:** tap the temple or the ring to switch grid ↔ text. Double tap exits.
- **Phone page:**
  - **Layout**: pick Columns and Rows (1–4 each), then the metric in each cell. A metric already in use is greyed out.
  - **Ping server**: what PING measures: Google (`www.google.com`, default), Cloudflare, Google DNS, or **Custom…** (any
    host or URL).
- **Dashboard widget:** add PC Stats in the Even app's dashboard widgets. AIO Bridge sends its pictures to the relay
  about once a minute; the widget reads them from there. The relay keeps the last copy after you revoke the app.

## Troubleshooting

| You see                  | Do this                                                                                 |
| ------------------------ | --------------------------------------------------------------------------------------- |
| PC offline               | Check aio-server runs (`pm2 ls`), Tailscale is up, and the address/token in AIO Bridge. |
| CPU °C shows `--`        | Start HWiNFO with Gadget reporting on for CPU Package.                                  |
| FPS shows `--`           | Run aio-server as admin; check PresentMon's path. FPS needs a game in front.            |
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
