# even-labs

Plugins for the Even Realities G2 glasses, plus the phone app they talk to.

| Part                 | What it is                                                                                                                                                                                                                      |
| -------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `aio-bridge/`        | **AIO Bridge**, an Android app (Kotlin). A local HTTP server on the phone at `127.0.0.1:8770` that plugins call for things a web plugin can't do. Its first module controls a Google TV over the Android TV Remote v2 protocol. |
| `plugins/tv-remote/` | **TV Remote**, an Even Hub plugin (TypeScript). A Google TV remote on the glasses: D-pad, volume, Home, Power, Mute.                                                                                                            |

## Build and install

### AIO Bridge (phone)

Needs JDK 17 and the Android SDK.

```powershell
cd aio-bridge
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Then on the phone:

1. Open **AIO Bridge** once. It starts its background service and keeps it running.
2. Samsung: **Settings → Apps → AIO Bridge → Battery → Unrestricted**, or the system stops the service.
3. After a reboot the bridge starts by itself. Samsung delivers the boot signal about 2 minutes after boot.

### TV Remote (glasses)

```powershell
cd plugins\tv-remote
npm install
npm test
npm run dev
```

Then open the dev URL in the Even app (`evenhub qr --url http://<PC IP>:5173` prints a QR for it). The phone and the
PC must be on the same Wi-Fi, and the dev server must keep running.

To package: `npm run build`, then `evenhub pack app.json dist -o tv-remote.ehpk`.

## Pair the TV (once)

1. Phone and TV on the same Wi-Fi.
2. Open AIO Bridge. Tap your TV in the list, or type its IP address.
3. Type the code the TV shows and tap **Pair**.
4. The status line shows **Connected**. **Forget TV** removes the pairing.

## Using TV Remote

Hold cycles the mode. The outline on the glasses shows which one is active.

| Mode                 | Swipe                                                          | Tap      | Hold      |
| -------------------- | -------------------------------------------------------------- | -------- | --------- |
| ↔ Navigate (start)   | Left / Right                                                   | OK       | → ↕       |
| ↕ Navigate           | Up / Down                                                      | OK       | → Volume  |
| Volume (bottom row)  | Vol + / Vol −                                                  | Mute     | → Buttons |
| Buttons (top 2 rows) | move the ring: Power, Connection, Disconnect, Back, Home, Mute | press it | → ↔       |

- Double tap **exits** (the glasses' exit dialog).
- Power, Connection, Disconnect and Home return to ↔; Back and Mute stay in Buttons.
- Connection shows the TV name; pressing it reconnects.

## Bridge API

All on `http://127.0.0.1:8770`, phone-local only.

| Method | Path             | Answer                                                                                                                                              |
| ------ | ---------------- | --------------------------------------------------------------------------------------------------------------------------------------------------- |
| GET    | `/health`        | `{ok, version, modules}`                                                                                                                            |
| GET    | `/tv/status`     | `{paired, connected, name, volume, volumeMax, muted, app}`. `volume` and `app` are null when the TV doesn't report them.                            |
| POST   | `/tv/key/{key}`  | 204. Keys: `up down left right ok back home playpause volup voldown mute power`. Errors: 404 `unknown_key`, 503 `not_paired`, 503 `tv_unreachable`. |
| POST   | `/tv/disconnect` | 204. The next key reconnects.                                                                                                                       |
| POST   | `/tv/connect`    | 204. Reconnects without sending a key.                                                                                                              |

## Credits

The TV protocol code is ported from [androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0).
Icons are [Material Symbols](https://github.com/google/material-design-icons) (Apache-2.0). See
`aio-bridge/NOTICE`.
