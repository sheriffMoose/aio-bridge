# <img src="../../docs/assets/icons/smartthings.png" width="32" height="32" align="top" alt=""> SmartThings Hub

<p align="center"><img src="../../docs/assets/plugins/smartthings-cover.png" alt="SmartThings Hub on the G2 display" width="576"></p>

An Even Hub plugin: your SmartThings switches and outlets as a grid of tiles on the G2 (3 × 2, 2 × 2, 3 × 1 or 2 × 1, picked on the phone page). Swipe to move, tap to
turn the selected device on or off, double-tap to exit. More than 6 picks continue on the next page. Errors show in a bar under the tiles; swipes pause until it clears.

It talks only to [AIO Bridge](../../aio-bridge/README.md) on the phone (`http://127.0.0.1:8770`); AIO Bridge signs in to
SmartThings and keeps the tokens.

## Set up

1. In AIO Bridge, open **SmartThings**, switch it on and tap **Sign in** (Samsung account, in the browser).
2. Open the plugin. The first time, the glasses say **Tap Allow on your phone**: tap **Allow** in AIO Bridge.
3. On the plugin's phone page, tap the star next to the devices you want on the glasses (up to 20). The arrows change the order.

## What the glasses say

| Message                              | Meaning                                                   |
| ------------------------------------ | --------------------------------------------------------- |
| Pick devices on your phone           | Nothing picked yet                                        |
| Sign in to SmartThings in AIO Bridge | Not signed in, or SmartThings ended the sign-in           |
| SmartThings offline. Retrying…       | AIO Bridge can't reach SmartThings (or is rate-limited)   |
| Open AIO Bridge on your phone        | AIO Bridge isn't running                                  |
| `…` / `failed` on a tile             | A switch in flight / it failed (the real state after 3 s) |

The selected tile's name is in 【 】 with a line under it; each tile's bulb is lit when the device is on, a cloud when
it's offline.

States refresh every 15 s while the plugin is open (faster polling hits SmartThings' rate limit). Only on/off switches (no locks, dimming or thermostats).

## Screenshots

<p align="center"><img src="../../docs/assets/plugins/smartthings-gallery.png" alt="SmartThings Hub screens on the G2 display" width="100%"></p>

## Develop

```powershell
npm install
npm test
npm run dev
```

`npm run dev` serves on Vite's port; in dev builds `?seed=<id>,<id>` pre-picks devices (the simulator can't tap the
phone page). Package: `npm run build`, then `evenhub pack app.json dist -o smartthings.ehpk`.

Store text, privacy policy and assets: [store-listing.md](store-listing.md).

---

<sub>Part of <a href="../../README.md">even-labs</a> · <a href="../../LICENSE">Apache-2.0</a> · <a href="../../CONTRIBUTING.md">Contributing</a></sub>
