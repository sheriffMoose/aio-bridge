# PC Stats — G2 plugin design (2026-12-20)

## Intent

Glance at the gaming PC's vitals on the G2 lenses mid-game, the way the Stream Deck "System Vitals" tiles show them,
without alt-tabbing or looking down. Data reaches the glasses through AIO Bridge.

## What he sees

- **Glasses:** a grid of tiles, 3 columns, up to 4 rows (576×288). Each tile: label, big value + unit, a 60 s
  sparkline under it (Stream Deck style). The G2 is green-only, so a value past its "hot" threshold gets a thick
  frame instead of a colour. Refresh 1 s, only while the plugin is open. Double-tap exits (store rule).
- **Tiles (12, default all on, in this order):**
  CPU %, CPU °C, CPU W · RAM %, RAM GB, PING · VRAM %, VRAM GB, FPS · GPU %, GPU °C, GPU W.
- **Phone page:** a checklist of the 12 tiles; he picks which show. The grid reflows: 3 columns, rows = ceil(n/3),
  tiles grow taller when there are fewer rows. Saved with the SDK's local storage.
- **Offline:** PC unreachable for >3 s → a single "PC offline" message, never frozen numbers. A missing sensor
  (e.g. FPS with no game running) shows "--" on that tile only.

## Approaches

1. **(Picked)** Plugin → AIO Bridge new `pc` module → even-agent `GET /v1/metrics` over Tailscale. Reuses the
   even-agent address + token AIO Bridge already stores for Agent notifications, so the plugin needs no setup and its
   network whitelist stays `127.0.0.1:8770`. He asked for the bridge.
2. Plugin calls even-agent directly over Tailscale (like the Agent plugin). One hop fewer, but the plugin needs its
   own address/token setup and skips the bridge he asked for.
3. A separate PC metrics service. Another process, port and token to secure for no gain over even-agent.

## How the numbers are read (PC, inside even-agent)

- **LibreHardwareMonitor** (installed at `C:\Program Files\LibreHardwareMonitor`, not running today): run it at login,
  elevated, with its Remote Web Server on `127.0.0.1:8085`. even-agent reads `/data.json` and picks: CPU Total load,
  CPU Package temp, CPU Package power, Memory load / used GB, GPU Core load, GPU Core temp, GPU Package power,
  GPU memory used / total. Sensor names are matched in one small mapping table (Intel Core Ultra 7 265KF,
  RTX 5070 Ti).
- **Ping:** even-agent times a TCP connect to `8.8.8.8:443` every 2 s (no admin, no ping.exe spawn).
- **FPS:** Intel **PresentMon** console (GitHub GameTechDev/PresentMon, needs downloading). even-agent spawns it
  with `--output_stdout --stop_existing_session --session_name even-pcstats` (pm2 runs as admin, which ETW needs),
  and reports the FPS of the foreground process over the last second.
- even-agent caches the latest snapshot; `/v1/metrics` returns it instantly with `{ts, values: {cpu_pct: 19, ...}}`,
  unknown values `null`. Samplers only run while something asked for metrics in the last 10 s.

## AIO Bridge `pc` module

`pc.metrics` RPC: GETs `<agent url>/v1/metrics` with the agent token, returns the JSON. Needs Agent notifications'
server + token set (it doesn't need them switched on). Error `not_configured` if not set; plugin shows
"Set up PC in AIO Bridge".

## Non-goals / anti-goals

- No history, logging, alerts or control of the PC. No colours (hardware can't).
- Anti-goal: anything that costs FPS on the PC. Sampling stays ~1 Hz and stops when nobody is looking.

## Left to the builder

Tile drawing reuses `plugins/battery` drawing code (`draw.ts`/`png.ts`) where it fits; hot thresholds
(e.g. CPU °C ≥ 85, GPU °C ≥ 80, ping ≥ 80 ms, FPS < 30) are builder's calls, kept in one table.
