# YouTube Music — G2 plugin design (2026-12-21)

Status: **approved** by him (Dec 21).

## Intent

See and control what YouTube Music is playing on his Fold (SM-F966W) from the G2 lenses, without taking the phone
out: cover, title, artist, a wave-style progress bar, player controls and synced lyrics when they exist.

## Goals

- **Any player, like the notification panel (his ask, Dec 21):** built for YouTube Music, but it shows and controls
  whatever media session the phone's notification panel shows (a browser video, Spotify…). Picked like the panel:
  the first *playing* session in `getActiveSessions` order, else the first session. Lyrics are tried for any of them
  (often none for browser videos); the YouTube Music videoId shortcut only applies to YouTube Music's session.

- Now playing: cover art (left), title, artist, wave progress with `m:ss / m:ss`.
- A control row (his picks, Dec 21): `|◀  ▶/‖  ▶|` on the left (previous, play/pause, next) and `−  80%  +` aligned
  right (volume down, current volume, volume up). No mute button (removed by him).
- Lyrics synced to the playback position: YouTube Music's own first, LRCLIB as backup.

## Non-goals (v1)

- Browsing, search, playlists, likes, queue.
- A phone page. Everything is on the glasses; the AIO Bridge panel only shows the notification-access state.
- Lyrics neither YouTube Music nor LRCLIB has synced.

## Anti-goals

- Gestures that break his habits: **double-tap always exits** (as in SmartThings and TV Remote).
- A display that lags: the cover is re-sent only when the track changes, never on a timer.

## Constraints (from earlier plugins)

- Images: max ~200 × 100 px each, 16 greys, ~1 s per send, one send at a time, max 4 image containers; a page rebuild
  empties images (re-send after a rebuild).
- Text: max 8 text containers per page; no fills; one invisible 0 × 0 box holding "." takes the gestures (TV Remote fix).
- Selection is marked in text (`【 ⏯ 】`), not by border or brightness (both lost on rebuild, checked on glasses Dec 21).
- Font (checked in `@evenrealities/pretext`'s font data, Dec 21): `▁▂▃▄▅▆▇█`, `▶ ◀ ‖ | 【 】 ♪ − +` exist; `⏮ ⏭ ⏯ ░` and emoji do not. **No emoji anywhere** (his rule). Controls are `|◀  ▶/‖  ▶|` and `−  NN%  +`.
- Inputs: swipe up/down, tap, double-tap only.

## Approaches

1. **(Picked, Dec 21) AIO Bridge `media` module on the Fold.** A `NotificationListenerService` lets AIO Bridge call
   `MediaSessionManager.getActiveSessions()`; the module picks YouTube Music's session
   (`com.google.android.apps.youtube.music`) and reads `MediaMetadata` (title, artist, art, duration) and
   `PlaybackState` (position, playing). Controls go through `MediaController.TransportControls`; volume through
   `AudioManager` on `STREAM_MUSIC`. Works with the PC off. Cost: Kotlin work, plus one-time notification access.
2. **YouTube Music desktop app API on the PC.** Ruled out: he plays on the Fold.
3. **Plugin alone.** Ruled out: the plugin's WebView can't see Android media sessions, and YouTube Music has no
   now-playing API.

Built into AIO Bridge (like SmartThings), not a separate module app over Binder: one less install (my call).

## What he sees (glasses, 576 × 288)

```
┌────────┐  Blinding Lights
│ cover  │  The Weeknd
│100x100 │  ▁▃▅█▅▃▁▃▅█▅▃▁▁▁▁▁▁▁  1:42 / 3:20
└────────┘  |◀   【‖】   ▶|            −  80%  +
  I said, ooh, I'm blinded by the lights        (current lyric line, bright)
  No, I can't sleep until I feel your touch      (next line, dimmer)
```

- Cover: one 100 × 100 greyscale image container on the left, re-sent on track change only.
- Title and artist: one text box, cut with `…` to fit (measured with pretext).
- Progress: the played part is a wave of bar glyphs, the rest a flat `▁` line; time on the right.
  Updated every 1 s from the last known position + elapsed time while playing (no call per second).
- Control row: swipe moves the `【 】` highlight (wraps), tap presses; highlight starts on play/pause, which shows `▶` when paused
  and `‖` when playing. Volume shows between `−` and `+` as `NN%` (`0%` at the bottom); the percent is not selectable, so swipes go `|◀ ‖ ▶| − +`.
- Lyrics: current line + next line; if no synced lyrics: plain lyrics are not shown (they can't follow the song);
  the area says `No lyrics`.
- Nothing playing / YouTube Music closed: `Nothing playing on your phone`.
- Notification access not granted: `Allow notification access in AIO Bridge`.
- Errors: the error bar under the content (SmartThings' spot), cleared on the next good state.

## Module API (`media`, aio/1 OpenRPC like the others)

- `state` → `{ available, title, artist, album, durationMs, positionMs, positionAt, playing, volume, maxVolume,
  artId }`. `artId` changes when the art changes; `positionAt` is the phone clock time of `positionMs`.
- `art` → `{ artId, png }`: the cover scaled to 100 × 100 (PNG base64). The plugin greys it the way TV Remote does.
- `control { action }` where action is one of `prev | toggle | next | volDown | volUp` (validated; anything else
  is an invalid-params error).
- Event `state` on metadata / playback / volume changes, so the plugin doesn't poll.
- Volume steps: one `ADJUST_LOWER` / `ADJUST_RAISE` per press through the session's `MediaController.adjustVolume`
  (and `playbackInfo` for the level), so it is also right when YouTube Music casts (builder check, my call).

## Lyrics (his pick, Dec 21: both, YouTube Music first)

The **module** fetches lyrics, not the plugin: YouTube Music's internal API is a POST from a web origin the WebView
would be blocked from (CORS), and this keeps the plugin's whitelist at `http://127.0.0.1:8770`.

1. **YouTube Music's own lyrics** (unofficial InnerTube API, the one `ytmusicapi` uses, no login): find the song's
   videoId (from the media session's `MEDIA_ID` if YouTube Music puts it there, else search title + artist), then
   `next` → lyrics browseId → `browse`. Use them only if they are **time-synced** (the Android music client returns
   timestamps for many songs; the builder checks which client context gives them).
2. **LRCLIB** otherwise: `GET https://lrclib.net/api/get?track_name=&artist_name=&album_name=&duration=` (seconds),
   `syncedLyrics` in LRC (`[mm:ss.xx] line`). No API key.
3. Neither synced → `No lyrics` (plain lyrics can't follow the song).

Probe result (Dec 21): `ANDROID_MUSIC` 7.27.52 returns timestamps from `browse` (`timedLyricsModel.lyricsData.timedLyricsData[].cueRange.startTimeMilliseconds`, no login) for Blinding Lights and Bohemian Rhapsody; `WEB_REMIX` returns plain text only. So `search` uses `WEB_REMIX` (songs filter), `next` and `browse` use `ANDROID_MUSIC`.

Module method `lyrics` → `{ source: "ytmusic" | "lrclib" | null, lines: [{ ms, text }] }`, fetched once per track,
last 20 tracks cached. Any failure in step 1 (Google changes the API) falls through to step 2 silently, logged once.

## Rules

- Validate `action` at the module boundary; never pass plugin strings to Android APIs.
- Art is downscaled on the phone before sending (never full-size bitmaps over the bridge).
- A failed control shows `failed` in the error bar for 3 s.
- Like the Agent plugin: stop the 1 s timer on FOREGROUND_EXIT, resume on FOREGROUND_ENTER with a fresh `state`.

## My calls (correct me)

- No phone page in v1.
- Package `com.mosherif.youtubemusic`, folder `plugins/youtube-music`, name "YouTube Music Player" (the store may
  refuse a name that is just a Google trademark; builder checks the listing rules).

## Check on the device during the build

- Whether YouTube Music puts the videoId in `MEDIA_ID` (else: search title + artist).
- Whether InnerTube returns synced lyrics without login (else: LRCLIB covers it).
- First-run text: a sideloaded AIO Bridge may need "Allow restricted settings" in App info before notification access.

## Left to the builder

Exact coordinates, glyph fallbacks, wave shape, art greying/contrast, error copy, test layout.
Mockups: [2026-12-21-youtube-music-mockups.png](./2026-12-21-youtube-music-mockups.png) (source: the .html next to it).
