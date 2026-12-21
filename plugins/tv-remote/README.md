# <img src="../../docs/assets/icons/tv-remote.png" width="32" height="32" align="top" alt=""> TV Remote

<p align="center"><img src="../../docs/assets/plugins/tv-remote-cover.png" alt="TV Remote on the G2 display" width="576"></p>

Control a Google TV (or Android TV) from the G2 glasses: D-pad, OK, volume, mute, Back, Home and Power.

- Package: `com.mosherif.tvremote` (Even Hub, version in `app.json`)
- Needs: **AIO Bridge** on the Android phone, with the TV paired. Phone and TV on the same Wi-Fi.

## Set up (once)

1. Install [AIO Bridge](../../aio-bridge/README.md) on the phone
   ([releases](https://github.com/sheriffMoose/even-labs/releases/latest)) and open it once.
2. Pair the TV in AIO Bridge: tap your TV in the list (or type its IP address), type the code the TV shows, tap
   **Pair**. The status line shows **Connected**.
3. Open TV Remote on the glasses. They say **Tap Allow on your phone**: tap **Allow** in AIO Bridge.

## Use it

Hold cycles the mode. The outline on the glasses shows the active one, and the hint line says what each gesture does.

| Mode               | Swipe                                                          | Tap      | Hold      |
| ------------------ | -------------------------------------------------------------- | -------- | --------- |
| ↔ Navigate (start) | Left / Right                                                   | OK       | → ↕       |
| ↕ Navigate         | Up / Down                                                      | OK       | → Volume  |
| Volume             | Vol + / Vol −                                                  | Mute     | → Buttons |
| Buttons            | move the ring: Power, Connection, Disconnect, Back, Home, Mute | press it | → ↔       |

- Double tap exits.
- Power, Connection, Disconnect and Home return to ↔; Back and Mute stay in Buttons.
- **Connection** shows the TV name; pressing it reconnects.
- The phone page shows the same help and a **Forget** button for the paired TV.

## Troubleshooting

| Glasses say              | Do this                                                                              |
| ------------------------ | ------------------------------------------------------------------------------------ |
| Not allowed · tap to ask | Tap on the glasses, then **Allow** in AIO Bridge.                                    |
| No TV / not paired       | Pair the TV in AIO Bridge (step 2 above).                                            |
| Bridge not running       | Open AIO Bridge. Samsung: Settings → Apps → AIO Bridge → Battery → **Unrestricted**. |

## Screenshots

<p align="center"><img src="../../docs/assets/plugins/tv-remote-gallery.png" alt="TV Remote screens on the G2 display" width="100%"></p>

## Develop

```powershell
npm install
npm test
npm run dev
```

Open the dev URL in the Even app: `evenhub qr --url http://<PC IP>:5173` prints a QR. Phone and PC on the same Wi-Fi,
dev server kept running.

Package: `npm run build`, then `evenhub pack app.json dist -o tv-remote.ehpk`. Store text and assets:
[store-listing.md](store-listing.md).

---

<sub>Part of <a href="../../README.md">even-labs</a> · <a href="../../LICENSE">Apache-2.0</a> · <a href="../../CONTRIBUTING.md">Contributing</a></sub>
