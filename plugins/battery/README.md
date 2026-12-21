# <img src="../../docs/assets/icons/battery.png" width="32" height="32" align="top" alt=""> Battery Status

<p align="center"><img src="../../docs/assets/plugins/battery-cover.png" alt="Battery Status on the G2 display" width="576"></p>

Every battery you carry on the G2 glasses: phone, G2, R1 ring and Bluetooth earbuds, each as a ring gauge with its
percentage. A bolt marks what's charging. Also a dashboard widget for the Even dashboard.

- Package: `com.mosherif.batterystatus` (Even Hub beta, version in `app.json`)
- Needs: **AIO Bridge** on the Android phone, running in the background. The widget needs AIO Bridge 1.0.2 or newer.

## Set up (once)

1. Install [AIO Bridge](../../aio-bridge/README.md) on the phone
   ([releases](https://github.com/sheriffMoose/even-labs/releases/latest)) and open it once. Samsung: Settings → Apps →
   AIO Bridge → Battery → **Unrestricted**.
2. For earbuds and headphones: allow **Nearby devices** in AIO Bridge.
3. Open Battery Status on the glasses and tap **Allow** in AIO Bridge when it asks.

## Use it

- **Glasses:** the gauges update by themselves while the app is open. Double tap the temple or the ring to exit.
- **Phone page:** the same gauges, larger, with a **Live on your glasses** line, or a note saying what's missing.
- **Dashboard widget:** add Battery Status in the Even app's dashboard widgets. AIO Bridge pushes the picture to the
  relay ([`relay/`](../../relay/README.md), Cloudflare) about once a minute when levels change; the widget reads it from
  there, because Even Hub widgets need an HTTPS address. Revoking the app in AIO Bridge stops the uploads.

Only devices that report their battery show up.

## Troubleshooting

| You see                  | Do this                                                            |
| ------------------------ | ------------------------------------------------------------------ |
| Not allowed · tap to ask | Tap on the glasses, then **Allow** in AIO Bridge.                  |
| No earbuds               | Allow Nearby devices in AIO Bridge; check they're connected.       |
| Bridge not running       | Open AIO Bridge; set its battery use to Unrestricted.              |
| Widget empty or stale    | Open AIO Bridge (1.0.2+) so it uploads; check the phone is online. |

## Screenshots

<p align="center"><img src="../../docs/assets/plugins/battery-gallery.png" alt="Battery Status screens on the G2 display" width="100%"></p>

## Develop

```powershell
npm install
npm test
npm run dev
```

Open the dev URL in the Even app: `evenhub qr --url http://<PC IP>:5173`. The widget files are in `public/widget/`
(`manifest.json`, `layout.json`).

Package: `npm run build`, then `evenhub pack app.json dist -o battery-status.ehpk`. Store text, privacy policy and
assets: [store-listing.md](store-listing.md).

---

<sub>Part of <a href="../../README.md">even-labs</a> · <a href="../../LICENSE">Apache-2.0</a> · <a href="../../CONTRIBUTING.md">Contributing</a></sub>
