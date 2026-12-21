# Even Hub store listing (beta)

**Name** (≤ 20): PC Stats

**Tagline** (≤ 50): Your gaming PC's live stats on your glasses

**Description** (≤ 2000):

Keep an eye on your gaming PC without alt-tabbing. PC Stats shows its live numbers on your G2 as Stream Deck-style
tiles, each with a 60-second sparkline, or as a fast plain-text view.

- CPU %, °C and W; GPU %, °C and W; RAM % and GB; VRAM % and GB; FPS; and Ping
- Pick which tiles show and the grid, from 1×1 up to 4×4, on the phone page
- Ping server: choose Google (www.google.com, the default), Cloudflare (1.1.1.1) or Google DNS (8.8.8.8), or type any
  host or URL, such as your game server. Your PC pings it every 2 seconds
- Tap to switch between tiles and text; swipe down to turn the display off (a tap wakes it); double tap to exit
- Glasses refresh on the phone page: every 1, 2 or 5 seconds

Needs the free AIO Bridge app on your Android phone, and the aio-server app running on your Windows PC with an NVIDIA
GPU, reachable from your phone (for example over Tailscale). Enter the PC's address and token in AIO Bridge → PC Stats.
CPU temperature needs HWiNFO (free) with Gadget reporting on; FPS needs PresentMon, with aio-server running as admin or your
Windows user in the Performance Log Users group.
Anything missing shows --. The first time you open PC Stats, tap Allow on your phone.

**Changelog 1.0.7** (≤ 500): The phone page shows the glasses gestures with icons.

**Changelog 1.0.6** (≤ 500): Swipe down turns the display off (tap then hold may open the glasses' menu instead); a tap wakes it.

**Changelog 1.0.5** (≤ 500): Tap then hold turns the display off and pauses updates; a tap wakes it.

**Changelog 1.0.4** (≤ 500): Removed the dashboard widget: PC Stats is the live view on your glasses. New default tile order: CPU, RAM, GPU, VRAM.

**Changelog 1.0.3** (≤ 500): The expanded widget now fills the panel: your grid as text tiles. Choose how often the glasses and the widget refresh. Needs the latest AIO Bridge.

**Changelog 0.1.2** (≤ 500): The dashboard widget now shows your whole tile grid, the same layout as on the glasses. Needs the latest AIO Bridge.

**Changelog 0.1.1** (≤ 500): Store description added; no app changes.

**Changelog 0.1.0** (≤ 500): First beta: 12 live PC metrics with sparklines, a custom tile grid, a text view and a
choice of ping server and a dashboard widget.

## Privacy policy

PC Stats collects no personal data. On the glasses and the phone page it talks only to AIO Bridge on your own phone
(`http://127.0.0.1:8770`). AIO Bridge talks only to the aio-server app on your own PC, using the token you entered, to
read its CPU, GPU, memory and FPS figures. aio-server pings the ping server you choose and nothing else.

No relay and no cloud: your PC stats never leave your phone and your PC.

The access key AIO Bridge gives PC Stats and your layout, ping server and refresh choices are kept in the app's own
storage; the key can be revoked in AIO Bridge at any time. No analytics, no accounts, no ads.

## Terms and conditions

PC Stats is free and provided as is, without warranty of any kind. Figures are read from your PC and may be late,
missing or wrong; don't rely on them to protect your hardware. PC Stats needs the AIO Bridge app on an Android phone and
aio-server on a Windows PC with an NVIDIA GPU; CPU temperature needs HWiNFO and FPS needs PresentMon. The developer is
not liable for any loss or damage from using the app. These terms may change with future versions; continuing to use
the app means you accept the current terms. Questions: contact the developer through the Even Hub store page.

## Store review answers

- Permissions: Local network; Other: "Talks to the AIO Bridge app on this phone (127.0.0.1:8770), which reads the stats
  from the user's own PC"
- Data collection: none (no location, no AI).
- Third-party services: none; HWiNFO and PresentMon run on the user's own PC
- AIO Bridge link: https://github.com/sheriffMoose/even-labs/releases/latest

## Assets

- Cover: `screenshots/0-cover.png` (576×288, transparent; tiles cut from the real `1-grid.png` capture)
- Screenshots: `screenshots/1-grid.png`, `2-text.png`, `3-grid-2x2.png`, `4-grid-4x4.png`, `6-pc-offline.png`: original
  576×288 RGBA glasses captures from the simulator (`/api/screenshot/glasses`), green UI on a transparent background
  (Even Hub rejects black backgrounds), live data from aio-server with HWiNFO and a game running, default tile order.
  `5-phone-editor.png` is the simulator's phone view, not a glasses capture: don't upload it
- Icon: `icon.png` (24×24, Even Hub icon rules); `icon-preview.png` is a 10× preview, not uploaded
