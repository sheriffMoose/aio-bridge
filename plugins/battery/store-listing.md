# Even Hub store listing (beta)

**Name** (≤ 20): Battery Status

**Tagline** (≤ 50): Battery for your phone, glasses, ring and earbuds

**Description** (≤ 2000):

See every battery you carry on your glasses: your phone, your G2, your R1 ring, your earbuds and your watch, each as a
ring gauge with its percentage, and a bolt shows what's charging.

- Phone, G2 and R1 levels and charging state, read live from the devices
- Bluetooth earbuds and headphones that report their battery
- A Galaxy watch, through AIO Bridge's watch app
- Updates by itself while it's open; double tap to exit

Needs the free AIO Bridge app on your Android phone, running in the background. The first time you open Battery
Status, tap Allow on your phone. To see earbuds, allow Nearby devices in AIO Bridge.

**Changelog 1.0.0** (≤ 500): First beta: phone, G2, R1 ring, earbuds and watch batteries.

The dashboard widget is left out of the package: Even Hub needs an HTTPS widget URL, and the Even app rejects AIO
Bridge's self-signed certificate. It stays in dev preview (`npm run dev`).

## Privacy policy

Battery Status collects no personal data and sends nothing to the internet. It talks only to AIO Bridge on your own
phone (`http://127.0.0.1:8770` and `https://127.0.0.1:8771`, the one `network` permission it requests). AIO Bridge
reads battery levels from your phone and your own Bluetooth devices. The access key AIO Bridge gives Battery Status is
kept in the app's own storage and can be revoked in AIO Bridge at any time. No analytics, no accounts, no third-party
servers.

## Assets

- Icon: `icon.png` (24×24, Even Hub icon rules); `icon-preview.png` is a 10× preview, not uploaded
