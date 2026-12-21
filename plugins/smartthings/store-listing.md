# Even Hub store listing (draft)

**Name** (≤ 20): SmartThings Hub

**Tagline** (≤ 50): Switch your SmartThings lights from your glasses

**Description** (≤ 2000):

Turn your SmartThings lights, outlets and switches on and off without reaching for your phone. Your picks show as a
grid of tiles on the glasses, each with a bulb that's lit when the device is on.

- Swipe to move between tiles, tap to switch the selected one, double tap to exit
- Pick the tile layout on the phone page: 3 × 2, 2 × 2, or 3 or 2 big tiles
- Pick up to 20 devices on the phone page and put them in any order; more than fit on one screen continue on the next
- States refresh while the app is open; offline devices show a cloud
- Problems (signed out, no connection) show in a bar under the tiles, which stay on screen

Needs the free AIO Bridge app on your Android phone: sign in to SmartThings there once with your Samsung account, and it
keeps you signed in. The first time you open SmartThings Hub, tap Allow on your phone. Only on/off devices are
supported (no locks, dimmers or thermostats).

Not made by or affiliated with Samsung. SmartThings is a trademark of Samsung Electronics.

**Changelog 1.0.0** (≤ 500): First release.

**Release notes (en)**: First release: switch your SmartThings lights and outlets from your G2.

## Privacy policy

SmartThings Hub collects no personal data itself. It talks only to AIO Bridge on your own phone
(`http://127.0.0.1:8770`, the one `network` permission it requests). AIO Bridge signs in to Samsung SmartThings with
your account and talks to the SmartThings cloud (`api.smartthings.com`) to list your devices and switch them; the
sign-in tokens stay on your phone and are deleted when you sign out in AIO Bridge. The devices you pick are kept in the
app's own storage. The access key AIO Bridge gives SmartThings Hub can be revoked in AIO Bridge at any time. No
analytics, no accounts of our own, no other servers.

## Terms and conditions

SmartThings Hub is free and provided as is, without warranty of any kind. It needs the AIO Bridge app on an Android
phone and a Samsung SmartThings account. It relies on SmartThings' services, which Samsung may change or limit at any
time. The developer is not liable for any loss or damage from using the app, including devices switched on or off.
These terms may change with future versions; continuing to use the app means you accept the current terms. Questions:
contact the developer through the Even Hub store page.

## Store review answers

- Permissions: Local network only; Other: "Talks to the AIO Bridge app on this phone (127.0.0.1:8770), which talks to
  Samsung SmartThings for you"
- Data collection: none (no location, no AI)
- Third-party services: leave empty, as for TV Remote (listing one makes the generated policy say data is shared)
- AIO Bridge link: https://github.com/sheriffMoose/even-labs/releases/latest (needs AIO Bridge 1.0.6 or newer)

## Assets

- Cover: `screenshots/0-cover.png` (576×288, transparent)
- Icon: `icon.png` (24×24, Even Hub icon rules); preview `screenshots/icon-preview.png`
- Screenshots: `screenshots/1-tiles.png`, `2-switch.png`, `3-page-two.png`, `4-big-tiles.png` (simulator captures, 576×288, transparent;
  generic device names)
- Remake the cover and icon: `python screenshots/make.py`
