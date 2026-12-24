# <img src="../../docs/assets/icons/youtube-music.png" width="32" height="32" align="top" alt=""> YouTube Music Player

<p align="center"><img src="../../docs/assets/plugins/youtube-music-cover.png" alt="YouTube Music Player on the G2 display" width="576"></p>

An Even Hub plugin: what's playing on your phone, on the G2. Cover on the left, title and artist, a wave progress bar,
the controls `|◀ ▌▌ ▶|` and `▼ 53% ▲`, and time-synced lyrics under them (YouTube Music first, LRCLIB as a backup).
Made for YouTube Music, it also controls anything else with a player in the notification panel (Spotify, a video in
the browser…); lyrics are looked up only for YouTube Music
and apps that Android lists as audio apps. Whatever those apps play is looked up, including videos and podcasts in
YouTube Music; titles from other apps, such as a browser or a chat app, stay on the phone.

It talks only to [AIO Bridge](../../aio-bridge/README.md) on the phone (`http://127.0.0.1:8770`), whose **Media**
module reads the phone's media sessions and fetches the lyrics.

## Set up

1. In AIO Bridge, switch on **Media** and tap **Turn on** next to **Notification access** (only you can grant it).
2. Play something, then open the plugin. The first time, the glasses say **Tap Allow on your phone**: tap **Allow** in AIO Bridge.

## Use it

| On the glasses | Does                                                            |
| -------------- | --------------------------------------------------------------- |
| Swipe          | Moves the selection (the bar under a button) along the controls |
| Tap            | Previous, play/pause, next, volume down or up                   |
| Double-tap     | Exit                                                            |

- The clock and progress move every second; volume follows the phone's buttons.
- Arabic and Hebrew titles and lyrics are drawn as pictures, right to left (the glasses' font has no Arabic).
- Instrumental breaks show **♪**.

**Phone page:** the same player with the cover, buttons and a slider you drag to seek, and the full lyrics, scrolled to
the current line. Light and dark follow the phone. Seeking needs AIO Bridge 1.0.8 or newer.

## Screenshots

<p align="center"><img src="../../docs/assets/plugins/youtube-music-gallery.png" alt="YouTube Music Player screens on the G2 display" width="100%"></p>

## Develop

```powershell
npm install
npm test
npm run dev
```

In dev builds `?fake` replaces AIO Bridge with a made-up track (the simulator has no phone): `&track=2` starts on the
Arabic one, `&at=40000` at 0:40. Package: `npm run build`, then `evenhub pack app.json dist -o youtube-music.ehpk`.

Store text, privacy policy and assets: [store-listing.md](store-listing.md).

---

<sub>Part of <a href="../../README.md">even-labs</a> · <a href="../../LICENSE">Apache-2.0</a> · <a href="../../CONTRIBUTING.md">Contributing</a></sub>
