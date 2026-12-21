# PC Stats — G2 plugin design (2026-12-20)

## Intent

Glance at the gaming PC's vitals on the G2 lenses mid-game, the way the Stream Deck "System Vitals" tiles show them,
without alt-tabbing or looking down. Data reaches the glasses through AIO Bridge.

## What he sees

- **Metrics (12):** CPU %, CPU °C, CPU W · RAM %, RAM GB, PING · GPU %, GPU °C, GPU W · VRAM %, VRAM GB, FPS (this
  order since 1.0.4; before it VRAM and FPS came before GPU).
- **Grid view (default):** Stream Deck-style tiles drawn as images: label, big value + unit, 60 s sparkline. The
  whole 576×288 screen is four 288×144 image containers (the SDK maximum: 4 images, each ≤288×144); the grid is
  drawn on one 576×288 canvas and sliced. Images cost ~0.5–2 s each over BLE, so the view redraws as fast as the
  glasses accept (latest data wins, frames dropped, never queued); only changed quadrants are sent. The PC samples
  every 1 s, so sparklines stay smooth. The G2 is green-only: a value past its "hot" threshold gets a thick frame.
- **Text view:** a tap toggles to a plain-text grid in the glasses' fixed font, updated every 1 s
  (`textContainerUpgrade`), same cells and order as the grid. Tap again → grid view. Double-tap exits (store rule).
- **Layout editor (phone page):** he sets columns (1–4) and rows (1–4), then picks a metric or "empty" for each
  cell. Default: 3 columns × 4 rows in the order above. Saved with the SDK's local storage, applied on the glasses
  at once. A metric may appear in only one cell.
- **Ping server (phone page):** Google `www.google.com` (default), Cloudflare `1.1.1.1`, Google DNS `8.8.8.8`, or
  Custom (a host or URL, reduced to its host name). Saved in local storage and sent with every poll.
- **Refresh (phone page):** glasses 1 s (default), 2 s or 5 s between polls.
- **Offline:** PC unreachable for >3 s → "PC offline", never frozen numbers. A metric with no reading (FPS with no
  game, HWiNFO not running) shows "--" on its tile only.

## Approaches

1. **(Picked)** Plugin → AIO Bridge new `pc` module → **aio-server** (the PC companion to AIO Bridge), a new small Node service in `even-labs/aio-server/`
   (`GET /v1/metrics`, over Tailscale). He ruled out putting it in even-agent: the PC side lives in even-labs. The
   plugin's network whitelist stays `http://127.0.0.1:8770`. He asked for the bridge.
2. Plugin calls aio-server directly over Tailscale (like the Agent plugin): needs its own setup, skips the bridge.
3. A route in even-agent: reuses its port and token, but even-agent is his personal tool, not for others yet, and PC Stats is meant to be used by other people.

Sensor source: he rejected LibreHardwareMonitor. Windows has no real CPU temperature on Intel (its thermal zones are
motherboard sensors, 17–28 °C), and NVIDIA's overlay has no public API, so CPU °C uses **HWiNFO** (he chose it over
dropping the tile). Everything else needs no extra software.

## aio-server (PC)

`even-labs/aio-server/`: Node 24, CommonJS, no dependencies, `node --test`. Listens on `0.0.0.0:18795`; every request
needs `Authorization: Bearer <token>` (token from `aio-server/token.txt`, created with 32 random bytes hex on first
start, git-ignored). Runs under the existing pm2 service (his user `.\moshe`, elevated, which PresentMon's ETW needs)
as app `aio-server`. Only route: `GET /v1/metrics`.

## Where each number comes from

| Metric | Source |
| --- | --- |
| CPU % | Node `os.cpus()` time deltas |
| RAM %, RAM GB | Node `os.totalmem()` / `os.freemem()` |
| CPU W | Windows "Energy Meter" counter `\Energy Meter(rapl_package0_pkg)\Power` (mW), one long-running `typeperf -si 1` |
| CPU °C | HWiNFO 8.60 (installed) "Gadget" registry values `HKCU\Software\HWiNFO64\VSB` (`Label<n>` / `ValueRaw<n>`), the entry whose label is the CPU package temperature |
| GPU %, °C, W, VRAM %, VRAM GB | one long-running `nvidia-smi --query-gpu=utilization.gpu,temperature.gpu,power.draw,memory.used,memory.total --format=csv,noheader,nounits -lms 1000` (RTX 5070 Ti) |
| PING | ICMP ping (`ping.exe -n 1 -w 1000`) of the chosen host every 2 s (default `www.google.com`) |
| FPS | PresentMon 2.6.1 console at `C:\Tools\PresentMon\PresentMon.exe` (downloaded, Intel-signed), stdout CSV; FPS = presents in the last 1 s of the busiest non-`dwm.exe` process |

Samplers start on the first `/v1/metrics` call and stop 10 s after the last one (anti-goal: costing FPS). The route
returns the cached snapshot at once: `{ts, values: {cpu_pct, cpu_temp, cpu_w, ram_pct, ram_gb, ping_ms, vram_pct,
vram_gb, fps, gpu_pct, gpu_temp, gpu_w}, history: {<same keys>: number[] /* last 60 s, null gaps */}}`.

## AIO Bridge `pc` module

`pc.metrics` RPC → GET `<pc url>/v1/metrics` with the aio-server token → returns the JSON. AIO Bridge gets a
**PC Stats** panel (like Agent notifications): server `http://<PC Tailscale IP>:18795`, token, status line. Not set
→ module error `1` "not configured"; the glasses say "Set up the PC in AIO Bridge".

## Audience

v1 is built for his PC (Node + pm2, NVIDIA, HWiNFO, Tailscale) but self-contained in even-labs with no personal
paths or secrets; packaging for other people (single .exe, Wi-Fi pairing, AMD/Intel GPUs) is a later step.

## His one-time setup

aio-server: `npm test`, add it to pm2 and `pm2 save` (admin PowerShell); type its address and token into
AIO Bridge's PC Stats panel. HWiNFO: Sensors-only, auto start, minimised to tray, and "Report value in Gadget" ticked for CPU Package temperature.

## Non-goals / anti-goals

- No logging, alerts or PC control. No colours (hardware can't).
- Anti-goal: anything that costs FPS. ~1 Hz sampling, stopped when nobody is looking.

## Left to the builder

Drawing reuses `plugins/battery` `png.ts` (copied, as the plugins don't share code). Hot thresholds in one table
(CPU °C ≥ 90, GPU °C ≥ 83, PING ≥ 80, FPS < 30, any % ≥ 95).

## Widget (removed in 1.0.4, 2026-12-21)

Removed: the live plugin is the point, and a snapshot the Even app shows about once a minute defeats it. The plugin no
longer sends `layout` or `widgetRefresh`; AIO Bridge keeps `widget`, `layout` and `widgetRefresh` declared on
`pc.metrics` but ignores them, because installed 0.1.1–1.0.3 builds still send them. History below.

### Widget (revised 2026-12-20)

The dashboard widget now shows the plugin's whole grid instead of four tiles plus a text line. With every
`pc.metrics` poll the plugin sends its layout as `layout: {cols, rows, cells}`; AIO Bridge's `pc` module validates
it (1-4 cols and rows, cols*rows cells, each a metric key or null) and keeps it, defaulting to the plugin's 3×4.
The old `widget` param (0.1.1's first four keys) stays declared but is ignored. `PcWidget` draws the grid like the
plugin's grid view on a 200×200 canvas (same cell maths, label, big value + unit, hot frame, `--` when missing,
blank empty cells, no sparklines, so no per-minute history) and sends it as four 100×100 quarters. Card: the 2×2
block centred in 352×288. Expanded: the block centred with one status line under it ("PC offline" / "Set up PC in
AIO Bridge", empty while live).
Expanded (1.0.3, 2026-12-21): text instead of the four images: four column containers `x0`..`x3` (label line, value
line per grid row, " !" when hot, blank lines for empty cells) across 576×288 above the status line.
