# Even Hub store listing (draft)

**Name** (≤ 20): YouTube Music Player

**Tagline** (≤ 50): What's playing, lyrics and controls on your G2

**Description** (≤ 2000):

See what's playing on your phone and control it without taking the phone out. The cover, title and artist sit at the
top with a progress bar, and time-synced lyrics scroll underneath, line by line.

- Previous, play/pause, next and volume: swipe to pick a button, tap to press it, double tap to exit
- Lyrics from YouTube Music, or from LRCLIB when YouTube Music has none; instrumental breaks show a note
- Arabic and Hebrew titles and lyrics show right to left
- The clock moves every second and the volume follows your phone's buttons
- A phone page with the same player, a progress bar you drag to seek, and the full lyrics
- Made for YouTube Music, and works with any app that shows a player in your notification panel

Needs the free AIO Bridge app on your Android phone: switch on Media there and give it notification access, so it can
see and control what's playing. The first time you open YouTube Music Player, tap Allow on your phone.

Not made by or affiliated with Google. YouTube Music is a trademark of Google LLC.

**Changelog 1.0.6** (≤ 500): The selected button is underlined instead of bracketed; volume down and up are ▼ and ▲.

**Release notes (en)**: See and control what's playing on your phone, with synced lyrics, on your G2.

## Privacy policy

YouTube Music Player collects no personal data itself. It talks only to AIO Bridge on your own phone
(`http://127.0.0.1:8770`, the one `network` permission it requests). AIO Bridge reads the track that is playing (title,
artist, album, length, position, cover) from Android's media controls and, only for YouTube Music and apps that Android lists as
audio apps, sends the title, artist, album and length of whatever they play, videos and podcasts included (and, for
YouTube Music, its video id) to YouTube Music (`music.youtube.com`) and LRCLIB (`lrclib.net`) to look up its lyrics; nothing else about you is sent. No
accounts, no analytics, nothing stored beyond the lyrics of recent tracks, kept in memory on the phone. The access key
AIO Bridge gives YouTube Music Player can be revoked in AIO Bridge at any time.

## Terms and conditions

YouTube Music Player is free and provided as is, without warranty of any kind. It needs the AIO Bridge app on an
Android phone. Lyrics come from YouTube Music and LRCLIB, which may change or stop answering at any time; lyrics belong
to their rights holders and are shown only while the song plays. The developer is not liable for any loss or damage
from using the app. These terms may change with future versions; continuing to use the app means you accept the current
terms. Questions: contact the developer through the Even Hub store page.

## Store review answers

- Permissions: Local network only; Other: "Talks to the AIO Bridge app on this phone (127.0.0.1:8770), which reads and
  controls the phone's media player for you"
- Data collection: none (no location, no AI)
- Third-party services: leave empty, as for SmartThings Hub (listing one makes the generated policy say data is shared)
- AIO Bridge link: https://github.com/sheriffMoose/even-labs/releases/latest (needs AIO Bridge 1.0.7, 1.0.8 for seek)

## Assets

- Cover: `screenshots/0-cover.png` (576×288, transparent)
- Icon: `icon.png` (24×24, Even Hub icon rules); preview `screenshots/icon-preview.png`
- Screenshots: `screenshots/1-playing.png`, `2-paused.png`, `3-volume.png`, `4-arabic.png`, `5-break.png` (simulator
  captures, 576×288, transparent; made-up track and lyrics), `6-phone-page.png` (the phone page)
- Remake the cover and icons: `python screenshots/make.py`
