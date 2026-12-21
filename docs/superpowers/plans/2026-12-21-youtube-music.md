# YouTube Music Player Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Show and control YouTube Music, or whatever else the notification panel's player shows, on the G2: cover, title, artist, wave progress,
`|◀ ▶/‖ ▶|` + `− NN% +`, synced lyrics (YouTube Music first, LRCLIB backup).

**Architecture:** A new built-in AIO Bridge module `media` reads YouTube Music's media session (notification-listener
permission), serves `state` / `art` / `control` / `lyrics` and a `state` event. A new plugin `plugins/youtube-music`
calls it through `AioClient` and draws one page of 7 text boxes + 1 image.

**Tech Stack:** Kotlin (AIO Bridge app, JUnit JVM tests), TypeScript + Vite + Vitest, `@evenrealities/even_hub_sdk`
0.0.16, `@evenrealities/pretext`, `../aio-client`.

**Spec:** `docs/superpowers/specs/2026-12-21-youtube-music-design.md` (mockups next to it).

## Global Constraints

- Branch `youtube-music` in `even-labs`. Commit messages end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Any media session, picked like the notification panel: first playing session in `getActiveSessions` order, else the
  first; none → unavailable. `videoId` from `METADATA_KEY_MEDIA_ID` only when the session's package is
  `com.google.android.apps.youtube.music`.
- No emoji anywhere. Glyphs used: `▁▂▃▄▅▆▇█ ▶ ◀ ‖ | 【 】 ♪ − +` (all in the G2 font). Never `⏮ ⏭ ⏯ ░`.
- Selection order (wraps): `prev, toggle, next, volDown, volUp`; starts on `toggle`. Double-tap always exits
  (`bridge.shutDownPageContainer(1)`).
- Cover: 100 × 100, 16 greys, sent only when `artId` changes (or after a rebuild). One image send at a time.
- Plugin whitelist stays `["http://127.0.0.1:8770"]`. Package `com.mosherif.youtubemusic`, name "YouTube Music Player".
- Copy: `Nothing playing on your phone`, `Allow notification access in AIO Bridge`, `No lyrics`, `failed: <what>` (3 s).
- Module errors: code 1 `notification access off`, code 2 `nothing playing`; invalid `action` → invalid params.
- Format: Kotlin as the surrounding code; TS with Prettier.
- Build/test: `aio-bridge\gradlew.bat testDebugUnitTest assembleDebug` (PowerShell); plugin `npm test`, `npm run build`.

## Review Focus

1. **Track change mid-lyrics** — the lyrics and cover from the old track must never show under the new title: lyrics
   fetch results are dropped if `artId`/title changed meanwhile (test in Task 6).
2. **Position while paused / after seek** — progress must not keep running when paused, and must jump on seek
   (`positionAt` re-sent on every PlaybackState change) (tests in Tasks 3 and 5).
3. **Durations of 0 / live streams** — `durationMs` 0 must not divide by zero; show `m:ss` alone and a flat wave
   (Task 5 test).
4. **Volume at the ends** — `−` at 0% and `+` at 100% are no-ops that still show the level (Task 3 test).
5. **YouTube Music lyrics API breaking** — any exception or odd JSON from InnerTube falls through to LRCLIB, never an
   error on the glasses (Task 2 test).

---

### Task 1: LRC parser + LRCLIB client (Kotlin)

**Files:**
- Create: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/media/Lyrics.kt`
- Test: `aio-bridge/app/src/test/java/com/mosherif/aiobridge/media/LyricsTest.kt`

**Interfaces:**
- Produces: `data class Line(val ms: Long, val text: String)`; `fun parseLrc(lrc: String): List<Line>` (sorted, empty
  text lines kept as `""`); `class LrcLib(http: (url: String) -> String?)` with
  `fun synced(title: String, artist: String, album: String, durationMs: Long): List<Line>?` (`http` returns null on 404).

- [ ] **Step 1: Write failing tests**

```kotlin
@Test fun parsesLrcSorted() {
    assertEquals(listOf(Line(1_500, "a"), Line(62_340, "b")), parseLrc("[01:02.34] b\n[00:01.50] a\n[ar:x]"))
}
@Test fun lrclibQueryAndParse() {
    var asked = ""
    val lib = LrcLib { url -> asked = url; """{"syncedLyrics":"[00:01.00] hi"}""" }
    assertEquals(listOf(Line(1_000, "hi")), lib.synced("Blinding Lights", "The Weeknd", "After Hours", 200_400))
    assertEquals("https://lrclib.net/api/get?track_name=Blinding+Lights&artist_name=The+Weeknd&album_name=After+Hours&duration=200", asked)
}
@Test fun lrclibNoSyncedIsNull() {
    assertNull(LrcLib { """{"syncedLyrics":null,"plainLyrics":"x"}""" }.synced("a", "b", "", 1_000))
    assertNull(LrcLib { null }.synced("a", "b", "", 1_000))
}
```

- [ ] **Step 2: Run** `.\gradlew.bat testDebugUnitTest --tests "*LyricsTest"` → FAIL (unresolved references).
- [ ] **Step 3: Implement** in `Lyrics.kt`. LRC tag regex `\[(\d+):(\d+(?:\.\d+)?)\]`; URL-encode with `URLEncoder.encode(s, "UTF-8")`.
- [ ] **Step 4: Run** the same command → PASS.
- [ ] **Step 5: Commit** `media: LRC parser and LRCLIB client`.

### Task 2: YouTube Music lyrics + chooser (Kotlin)

**Files:**
- Create: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/media/YtLyrics.kt`
- Modify: `.../media/Lyrics.kt` (add `LyricsFinder`)
- Test: `.../media/YtLyricsTest.kt` with fixtures in `aio-bridge/app/src/test/resources/media/` (`yt-search.json`,
  `yt-next.json`, `yt-browse-synced.json`, `yt-browse-plain.json`)

**Interfaces:**
- Consumes: `Line`, `LrcLib` (Task 1).
- Produces: `class YtLyrics(post: (endpoint: String, body: String) -> String)` with
  `fun synced(videoId: String?, title: String, artist: String): List<Line>?`;
  `class LyricsFinder(yt: YtLyrics, lrc: LrcLib, log: (String) -> Unit = {})` with
  `fun find(t: Track): Pair<String?, List<Line>>` (source `"ytmusic" | "lrclib" | null`), caching the last 20 by
  `"$title|$artist|$durationMs"`.
- `data class Track(val videoId: String?, val title: String, val artist: String, val album: String, val durationMs: Long)`
  lives in `Lyrics.kt`.

- [ ] **Step 1: Record fixtures (live probe).** Write a throwaway script outside the repo (scratchpad) that POSTs to
  `https://music.youtube.com/youtubei/v1/{search,next,browse}?prettyPrint=false` with context
  `{"client":{"clientName":"ANDROID_MUSIC","clientVersion":"7.27.52","hl":"en"}}` (try `WEB_REMIX` if no timestamps)
  for a song known to have synced lyrics in the app, and one with plain lyrics only. Trim each response to the paths
  used and save as the fixtures. Record in the spec which client gave timestamps. If none gives them without login,
  note it in the spec and make `YtLyrics.synced` return null (LRCLIB covers it); keep the tests for the fallthrough.
- [ ] **Step 2: Write failing tests**: `searchesWhenNoVideoId` (asserts first `post` endpoint is `search` and the
  `next` body holds the found videoId), `skipsSearchWithVideoId`, `parsesSyncedTimestamps` (fixture → expected first
  two `Line`s), `plainOnlyIsNull`, `finderPrefersYt`, `finderFallsBackOnPlain`, `finderFallsBackOnException`
  (`post` throws `IOException` → lrclib used, `log` called once), `finderGarbageJsonFallsBack` (`post` returns `"{}"`),
  `finderCaches` (second `find` makes no calls).
- [ ] **Step 3: Run** `--tests "*YtLyricsTest"` → FAIL.
- [ ] **Step 4: Implement.** All InnerTube parsing behind one `try` that returns null on any exception.
- [ ] **Step 5: Run** → PASS. **Step 6: Commit** `media: YouTube Music lyrics first, LRCLIB backup`.

### Task 3: `media` module (Kotlin, JVM-testable)

**Files:**
- Create: `aio-bridge/app/src/main/java/com/mosherif/aiobridge/media/MediaModule.kt`
- Create: `aio-bridge/app/src/main/res/raw/media_module.json` (OpenRPC like `smartthings_module.json`, with
  `x-aio-id: "media"`, methods `state`, `art`, `control`, `lyrics`, and `x-aio-events.state`)
- Test: `.../media/MediaModuleTest.kt`

**Interfaces:**
- Consumes: `LyricsFinder`, `Track` (Task 2).
- Produces:
  ```kotlin
  interface Player {            // null from MediaModule's `player()` = YouTube Music has no session
      val track: Track; val artId: String; val playing: Boolean
      val positionMs: Long; val positionAt: Long          // phone clock ms of positionMs
      val volume: Int; val maxVolume: Int
      fun artPng(): ByteArray                              // 100x100 PNG
      fun prev(); fun toggle(); fun next(); fun volDown(); fun volUp()
  }
  class MediaModule(manifest: JSONObject, access: () -> Boolean, player: () -> Player?, lyrics: LyricsFinder) : Module
  fun pickSession(playing: List<Boolean>): Int?   // top-level in MediaModule.kt: index per Global Constraints, null if empty
  fun MediaModule.changed()     // called by Task 4's listener on any session/metadata/playback/volume change
  ```
- `state` → `{ available:true, title, artist, album, durationMs, positionMs, positionAt, playing, volume, maxVolume, artId }`;
  no session → `{ available:false }`. `art` → `{ artId, png: base64 }`. `lyrics` → `{ source, lines:[{ms,text}] }`.
  `control {action}` → runs it and returns the new `state`.

- [ ] **Step 1: Write failing tests** (with a `FakePlayer`): `stateMapsPlayer`, `stateUnavailableWithoutSession`,
  `accessOffIsError1` (code 1), `controlNoSessionIsError2`, `controlRunsEachAction` (all five), `controlRejectsUnknown`
  (`"mute"` → invalid-params `AioError`, nothing called), `volUpAtMaxStillReturnsState`, `artIsBase64`,
  `pickSessionLikePanel` (`[]`→null, `[false,false]`→0, `[false,true,true]`→1), `changedEmitsStateEvent` (sink receives `"state"` with the same JSON as `state`), `pausedPositionAtIsSessionTime`.
- [ ] **Step 2: Run** `--tests "*MediaModuleTest"` → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `media: aio/1 module`.

### Task 4: Android glue + panel

**Files:**
- Create: `.../media/MediaListener.kt` (`NotificationListenerService`; on connect/disconnect and
  `MediaSessionManager.OnActiveSessionsChangedListener` it registers a `MediaController.Callback` on every active
  session; each callback re-picks with `pickSession` and calls `module.changed()`)
- Create: `.../media/AndroidPlayer.kt` (`Player` over `MediaController`: transport controls; volume through
  `controller.adjustVolume(ADJUST_LOWER|ADJUST_RAISE, 0)` and `playbackInfo.currentVolume/maxVolume`; `positionAt`
  from `PlaybackState.lastPositionUpdateTime` converted from elapsedRealtime to wall clock; `artId` = hash of
  title+artist+album; art from `METADATA_KEY_ART` or `ALBUM_ART`, scaled to 100 × 100, PNG; `videoId` from
  `METADATA_KEY_MEDIA_ID` only for YouTube Music's package and only if it matches `^[A-Za-z0-9_-]{11}$`)
- Modify: `AndroidManifest.xml` (service with `BIND_NOTIFICATION_LISTENER_SERVICE` permission and the
  `android.service.notification.NotificationListenerService` intent filter)
- Modify: `core/BridgeService.kt` (`MediaModule.create(app)` in `builtins`, `@Volatile var media`)
- Modify: `MainActivity.kt` (`mediaPanel()` after `smartThingsPanel()`: toggle "Let glasses apps see and control what's playing",
  status `Ready` / `Notification access off`, button opening
  `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`, info text mentioning "Allow restricted settings" in App info if
  the switch is greyed out; icon: reuse an existing panel drawable or add `ic_panel_music` from Material Symbols)

- [ ] **Step 1:** Implement the files above.
- [ ] **Step 2: Run** `.\gradlew.bat testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL, all tests pass.
- [ ] **Step 3: Commit** `media: notification listener, YouTube Music player, AIO Bridge panel`.

### Task 5: Plugin scaffold + view functions (TS)

**Files:**
- Create `plugins/youtube-music/` by copying `plugins/smartthings/{package.json,tsconfig.json,vite.config.ts,index.html,icon.png}`
  (rename to `youtube-music`, version `0.1.0`), `app.json` (package_id `com.mosherif.youtubemusic`, name
  `YouTube Music Player`, network permission desc "Shows and controls YouTube Music on this phone through AIO Bridge",
  whitelist `["http://127.0.0.1:8770"]`), `src/png.ts` (copy of smartthings `png.ts`).
- Create: `plugins/youtube-music/src/view.ts`, Test: `src/view.test.ts`

**Interfaces (produces, `view.ts`):**
```ts
export type Sel = 0 | 1 | 2 | 3 | 4; // prev, toggle, next, volDown, volUp
export type State = { available: boolean; title?: string; artist?: string; album?: string; durationMs?: number;
  positionMs?: number; positionAt?: number; playing?: boolean; volume?: number; maxVolume?: number; artId?: string };
export type Line = { ms: number; text: string };
export const ACTIONS = ["prev", "toggle", "next", "volDown", "volUp"] as const;
export function move(sel: Sel, dir: 1 | -1): Sel;                     // wraps
export function positionNow(s: State, now: number): number;           // paused → positionMs; clamps to durationMs
export function fmt(ms: number): string;                              // "1:42", "61:05"
export function wave(pos: number, dur: number, cols: number): string; // played = fixed wave pattern, rest "▁"
export function progressText(pos: number, dur: number): string;       // wave + right-aligned "1:42 / 3:20"
export function controlsText(sel: Sel, playing: boolean, volPct: number): string; // "|◀ 【‖】 ▶|" … right-aligned "− 80% +"
export function volPct(s: State): number;                             // round(volume/maxVolume*100), 0 if maxVolume 0
export function lyricAt(lines: Line[], ms: number): [string, string]; // current + next, ["",""] before first
export function fit(text: string, width: number): string;             // pretext-measured, cut with "…"
```
Right alignment: pad with spaces measured by `@evenrealities/pretext` so the right group ends at the box width (528 px
for a box at x 32 → 560).

- [ ] **Step 1: Write failing tests**, e.g.:
```ts
expect(move(4, 1)).toBe(0); expect(move(0, -1)).toBe(4);
expect(positionNow({ available: true, positionMs: 1000, positionAt: 0, playing: false, durationMs: 5000 }, 9000)).toBe(1000);
expect(positionNow({ available: true, positionMs: 1000, positionAt: 0, playing: true, durationMs: 5000 }, 9000)).toBe(5000);
expect(fmt(102_000)).toBe("1:42");
expect(wave(0, 0, 18)).toBe("▁".repeat(18));                          // live stream / no duration
expect(wave(100, 100, 18)).not.toContain("▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁▁");
expect(progressText(0, 0)).toMatch(/0:00$/);                          // no "/ 0:00"
expect(controlsText(1, true, 80)).toMatch(/^\|◀ +【‖】 +▶\| +− 80% \+$/);
expect(controlsText(4, false, 0)).toMatch(/▶ .*【\+】$/);
expect(volPct({ available: true, volume: 7, maxVolume: 15 })).toBe(47);
expect(lyricAt([{ ms: 1000, text: "a" }, { ms: 2000, text: "b" }], 1500)).toEqual(["a", "b"]);
expect(fit("x".repeat(200), 300).endsWith("…")).toBe(true);
for (const s of [wave(5, 10, 18), controlsText(0, true, 50)]) expect(s).not.toMatch(/[⏮⏭⏯░]|\p{Extended_Pictographic}/u);
```
- [ ] **Step 2: Run** `npm install; npm test` in `plugins/youtube-music` → FAIL. **Step 3: Implement.** **Step 4:** PASS.
- [ ] **Step 5: Commit** `youtube-music: plugin scaffold and view functions`.

### Task 6: Plugin page, gestures, cover, lyrics (TS)

**Files:**
- Create: `plugins/youtube-music/src/main.ts`, `src/cover.ts` (+ `src/cover.test.ts`), `src/player.ts` (+ `src/player.test.ts`)

**Interfaces:**
- Consumes: everything in `view.ts`; `AioClient` (`name: "YouTube Music Player"`, `modules: ["media"]`); events topic
  `["media.state"]`; pairing / BRIDGE_DOWN handling copied from smartthings `main.ts`.
- `cover.ts`: `export async function coverPng(png: Uint8Array): Promise<number[]>` → decodes into a canvas, greys to 16
  levels as TV Remote's `art.ts` does, returns `greyPng` bytes.
- `player.ts` (no SDK imports, so it tests in jsdom): `export class Player` holding `state`, `sel`, `lines`, `error`,
  with `apply(s: State)`, `press(): Action | null`, `swipe(dir)`, `lyricsFor(artId, result)` (ignored if `artId` is no
  longer current), `render(now): { meta, progress, controls, lyric1, lyric2, error, message }` (`message` non-empty
  when not available / access off — then only that box is shown).

Page (one `CreateStartUpPageContainer`, ids fixed): image `cover` (16,16,100,100); text `meta` (132,8,428,64:
title line + artist line), `progress` (132,72,428,32), `controls` (132,110,428,36), `lyric1` (16,170,544,34),
`lyric2` (16,206,544,30, lower brightness), `error` (16,248,544,30), `capture` 0 × 0 holding "." with
`isEventCapture: 1`. Updates via `TextContainerUpgrade` only for boxes whose text changed; 1 s tick while playing,
stopped on FOREGROUND_EXIT, `media.state` re-read on FOREGROUND_ENTER. On `artId` change: `media.art` → `coverPng`
→ `ImageRawDataUpdate`, and `media.lyrics` (timeout 15000) → `player.lyricsFor`. Tap → `media.control` with
`ACTIONS[sel]`; failure → `error` = `failed: <prev|play/pause|next|volume>` for 3 s.

- [ ] **Step 1: Write failing tests** (`player.test.ts`): `startsOnToggle`, `swipeWraps`, `pressMapsAction`,
  `staleLyricsIgnored` (apply track A, apply track B, `lyricsFor(A)` → lyric boxes stay empty/`No lyrics` for B),
  `noLyricsText` (`source: null` → lyric1 `No lyrics`), `notAvailableMessage`, `accessOffMessage` (error code 1 →
  `Allow notification access in AIO Bridge`), `errorClearsAfter3s`. `cover.test.ts`: output is a PNG
  (starts with `[137,80,78,71]`) of 100 × 100.
- [ ] **Step 2: Run** `npm test` → FAIL. **Step 3: Implement** `player.ts`, `cover.ts`, `main.ts`. **Step 4:** PASS, and
  `npm run build` succeeds.
- [ ] **Step 5: Commit** `youtube-music: glasses page, controls, cover and lyrics`.

### Task 7: Simulator check + pack

- [ ] **Step 1:** Run the plugin in the Even Hub simulator (evenhub-test-with-simulator skill) with a dev fake for
  `media.*` (as SmartThings' fake hub under `import.meta.env.DEV`): playing, paused, 0%, no lyrics, not available.
  Screenshot each; compare with the mockups; confirm every glyph renders and the right-aligned groups line up.
- [ ] **Step 2:** Fix what differs; rerun `npm test`.
- [ ] **Step 3:** `npm run build` and pack `youtube-music.ehpk` (evenhub-build-and-deploy skill). Do not upload.
- [ ] **Step 4: Commit** `youtube-music: 0.1.0 packed, simulator-checked`.
- [ ] **Step 5:** Left for him on the Fold: install the AIO Bridge debug APK, grant notification access, play a song,
  check `MEDIA_ID`, YouTube Music synced lyrics, casting volume, and the plugin on the glasses.
