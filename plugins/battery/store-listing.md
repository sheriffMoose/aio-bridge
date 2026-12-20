# Even Hub store listing (beta)

**Name** (≤ 20): Battery Status

**Tagline** (≤ 50): Battery for your phone, glasses, ring and earbuds

**Description** (≤ 2000):

See every battery you carry on your glasses: your phone, your G2, your R1 ring and your earbuds, each as a
ring gauge with its percentage, and a bolt shows what's charging.

- Phone, G2 and R1 levels and charging state, read live from the devices
- Bluetooth earbuds and headphones that report their battery
- Updates by itself while it's open; double tap to exit

Needs the free AIO Bridge app on your Android phone, running in the background. The first time you open Battery
Status, tap Allow on your phone. To see earbuds, allow Nearby devices in AIO Bridge.

**Changelog 1.0.0** (≤ 500): First beta: phone, G2, R1 ring and earbud batteries.

The dashboard widget is left out of the package: Even Hub needs an HTTPS widget URL, and the Even app rejects AIO
Bridge's self-signed certificate. It stays in dev preview (`npm run dev`).

## Privacy policy

Battery Status collects no personal data and sends nothing to the internet. It talks only to AIO Bridge on your own
phone (`http://127.0.0.1:8770` and `https://127.0.0.1:8771`, the one `network` permission it requests). AIO Bridge
reads battery levels from your phone and your own Bluetooth devices. The access key AIO Bridge gives Battery Status is
kept in the app's own storage and can be revoked in AIO Bridge at any time. No analytics, no accounts, no third-party
servers.

## Terms and conditions

Battery Status is free and provided as is, without warranty of any kind. Battery levels are read from your devices and
may be late or wrong; don't rely on them where a flat battery would cause harm. Battery Status needs the AIO Bridge app
on an Android phone and works only with devices that report their battery. The developer is not liable for any loss or
damage from using the app. These terms may change with future versions; continuing to use the app means you accept the
current terms. Questions: contact the developer through the Even Hub store page.

## Store review answers

- Permissions: Local network only; Other: "Talks to the AIO Bridge app on this phone (127.0.0.1:8770) to read battery
  levels"
- Data collection: none (no location, no AI)
- AIO Bridge link: https://github.com/sheriffMoose/aio-bridge/releases/tag/v1.0.0

## Assets

- Cover: `screenshots/0-cover.png` (576×288, the size Even Hub requires, same as the screenshots)
- Screenshots: `screenshots/1-live-glasses.png`, `2-ring-glasses.png` (Even simulator, 576×288), `3-phone-page.png` (the
  simulator's phone view)
- Icon: `icon.png` (24×24, Even Hub icon rules); `icon-preview.png` is a 10× preview, not uploaded
