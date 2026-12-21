# YouTube Music Player: phone page (short design)

Approved by Mostafa, Dec 21 2026 ("Sounds right, build the phone page with lyrics").

## Why

Opening the plugin in the Even app shows only the words "YouTube Music". The music already has a full screen on the phone, so the
page is mostly for what the glasses are doing and why something might not work, plus the lyrics, which only the glasses show today.

## What he sees (top to bottom)

1. **Status line**: "Connected to AIO Bridge", or the same message the glasses show ("Open AIO Bridge on your phone",
   "Allow notification access in AIO Bridge", "Media is off in AIO Bridge", "Nothing playing on your phone", "Tap Allow on
   your phone"). Problems in red text (not colour alone: the words say it).
2. **Now playing card** (hidden while nothing plays): cover, title, artist (Arabic shows natively here), the app being
   controlled ("YouTube Music", "Chrome" …), a progress bar with `0:42 / 3:20`, and buttons previous, play/pause, next,
   volume −, `NN%`, volume + that run the same `media.control` actions as the glasses.
3. **Lyrics card**: heading notes the source ("from YouTube Music" / "from LRCLIB"), then every line; the current line
   bold and scrolled into view as the song plays. "Looking for lyrics…" while pending, "No lyrics for this song" when none.

No settings: nothing needs choosing yet.

## Approaches

- **One page fed by the glasses code (picked):** main.ts already holds the state, lyrics and errors in `Player`; a pure
  `phoneHtml(player, now)` renders the page from it and main.ts redraws on the same triggers. No second connection.
- Separate phone-only polling: double the calls and two sources of truth. Rejected.

## Rules

- The module's state gains `app`: the player app's label (package name if unreadable). Optional for old AIO Bridge.
- Cover on the phone: the same `media.art` PNG, shown as-is (colour), fetched when artId changes.
- Redraw: on every state/lyrics change, and every 250 ms tick while playing only updates the progress and the current
  lyric line (no full re-render, so scrolling isn't fought). Auto-scroll only when the current line changes.
- Even Hub look: the tokens and card styles already in `index.html`.

## Left to the builder

Exact spacing, button glyphs (inline SVG like SmartThings' symbols, or the text glyphs), and how big the cover is.
