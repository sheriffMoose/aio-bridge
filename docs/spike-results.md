# Spike results (Task 3)

Date: 2026-12-19 · Phone: Samsung Galaxy Z Fold7 (SM-F966W), Android 17 (API 37) · Even app: developer mode on

| Check | Result |
|---|---|
| AIO Bridge `/health` on the phone (`adb shell curl`) | ✅ 200, CORS + no-store headers present |
| Bridge reachable from the Wi-Fi (`curl 192.168.4.59:8770` from PC) | ✅ refused, so it's phone-only |
| Plugin on glasses (dev QR) fetches `http://127.0.0.1:8770/health` with whitelist `http://127.0.0.1:8770` | ✅ `Bridge: OK (no modules)`, so no token fallback needed |
| Tap, double tap, swipe up/down, long press reach the plugin: right temple | ✅ all |
| Same on left temple | ✅ all |
| Same on R1 ring, tagged `TOUCH_EVENT_FROM_RING` | ✅ |
| Any gesture swallowed by the Even app (exit, system menu) | ✅ none |
| Which physical swipe is `SCROLL_TOP_EVENT` | ⏳ calibrate in Task 8 |
| Battery → Unrestricted, bridge alive after reboot without opening the app | ✅ but late: boot done 00:26:59, Samsung delivered `BOOT_COMPLETED` to AIO Bridge at 00:28:51 (~2 min); FGS start `SYSTEM_ALLOW_LISTED` |
| Private beta `.ehpk` install | ⏭ skipped by Mostafa: local dev QR route for now (needs PC dev server) |

Notes:

- Scan QR appears only after signing in at hub.evenrealities.com with the phone app's account and restarting the app.
- Smart App Control on the study PC blocks the Even simulator, so layout is checked on the glasses only.
