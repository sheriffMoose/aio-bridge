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

**Changelog 1.0.3** (≤ 500): The dashboard widget is back: see your phone, glasses, ring and earbud batteries on the
Even dashboard. Needs AIO Bridge 1.0.2 or newer.

**Changelog 1.0.4** (≤ 500): The phone page shows the glasses gestures with icons.

## Privacy policy

Battery Status collects no personal data. On the glasses and the phone page it talks only to AIO Bridge on your own
phone (`http://127.0.0.1:8770`). AIO Bridge reads battery levels from your phone and your own Bluetooth devices.

The dashboard widget can't reach your phone directly (Even Hub widgets need a public HTTPS address), so AIO Bridge
sends the widget's picture of your battery levels (device names and percentages) to a small relay run by the
developer on Cloudflare, about once a minute when the levels change. It is stored under a one-way hash of the access
key, and the widget fetches it with that key. Nothing else is sent: no account, no location, no phone identifiers. The
relay keeps only the latest copy. Revoking Battery Status in AIO Bridge stops the uploads.

The access key AIO Bridge gives Battery Status is kept in the app's own storage and can be revoked in AIO Bridge at any
time. No analytics, no accounts, no ads.

## Terms and conditions

Battery Status is free and provided as is, without warranty of any kind. Battery levels are read from your devices and
may be late or wrong; don't rely on them where a flat battery would cause harm. Battery Status needs the AIO Bridge app
on an Android phone and works only with devices that report their battery. The developer is not liable for any loss or
damage from using the app. These terms may change with future versions; continuing to use the app means you accept the
current terms. Questions: contact the developer through the Even Hub store page.

## Store review answers

- Permissions: Local network; Network for the widget (the relay address); Other: "Talks to the AIO Bridge app on this
  phone (127.0.0.1:8770) to read battery levels; the dashboard widget reads them from the developer's relay"
- Data collection: none (no location, no AI). Battery levels and device names pass through the relay for the widget.
- Third-party services: Cloudflare (hosts the widget relay)
- AIO Bridge link: https://github.com/sheriffMoose/aio-bridge/releases/latest

## Assets

- Cover: `screenshots/0-cover.png` (576×288, the size Even Hub requires, same as the screenshots); `0-cover-alt.png` is the same in the TV Remote cover layout (gauge cut from `1-live-glasses.png`, pixel icon, title)
- Screenshots (store): only original Even simulator captures, 576×288 RGBA, green on transparent, unedited:
  `screenshots/1-live-glasses.png`, `2-ring-glasses.png`, `3-low-glasses.png`. Review rejected a built image
  (non-green pixels, not a simulator capture); the simulator can't show widgets, so no widget screenshot goes in.
- Not for the store: `4-widget.png`, `5-widget-card.png` (widget pictures built from its real images) and
  `phone-page.png` (the phone page)
- Icon: `icon.png` (24×24, Even Hub icon rules); `icon-preview.png` is a 10× preview, not uploaded
