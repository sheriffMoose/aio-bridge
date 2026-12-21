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
- Tap to switch between tiles and text; double tap to exit
- Dashboard widget: the card shows your phone-page tile grid (no trend line); expanded, the same stats as text across the
  full panel. Refreshed while AIO Bridge runs: while PC Stats is allowed in AIO Bridge, aio-server samples your
  PC for it at the widget refresh rate
- Refresh settings on the phone page: the glasses every 1, 2 or 5 seconds; the widget every 15 s, 30 s, 1 min or 5 min.
  The Even app shows the widget's newest copy about once a minute

Needs the free AIO Bridge app on your Android phone, and the aio-server app running on your Windows PC with an NVIDIA
GPU, reachable from your phone (for example over Tailscale). Enter the PC's address and token in AIO Bridge → PC Stats.
CPU temperature needs HWiNFO (free) with Gadget reporting on; FPS needs PresentMon, with aio-server running as admin or your
Windows user in the Performance Log Users group.
Anything missing shows --. The first time you open PC Stats, tap Allow on your phone.

**Changelog 1.0.3** (≤ 500): The expanded widget now fills the panel: your grid as text tiles. Choose how often the glasses and the widget refresh. Needs the latest AIO Bridge.

**Changelog 0.1.2** (≤ 500): The dashboard widget now shows your whole tile grid, the same layout as on the glasses. Needs the latest AIO Bridge.

**Changelog 0.1.1** (≤ 500): Store description added; no app changes.

**Changelog 0.1.0** (≤ 500): First beta: 12 live PC metrics with sparklines, a custom tile grid, a text view and a
choice of ping server and a dashboard widget.

## Privacy policy

PC Stats collects no personal data. On the glasses and the phone page it talks only to AIO Bridge on your own phone
(`http://127.0.0.1:8770`). AIO Bridge talks only to the aio-server app on your own PC, using the token you entered, to
read its CPU, GPU, memory and FPS figures. aio-server pings the ping server you choose and nothing else.

The dashboard widget can't reach your phone directly (Even Hub widgets need a public HTTPS address), so AIO Bridge
sends the widget's pictures of your PC stats (the figures above, as images and text) to a small relay run by the
developer on Cloudflare, at the widget refresh rate you choose (15 seconds to 5 minutes, default once a minute). It is stored under a one-way hash of the access key, and the widget
fetches it with that key. Nothing else is sent: no account, no location, no phone or PC identifiers. The relay keeps
only the latest copy. Revoking PC Stats in AIO Bridge stops the uploads, but the relay keeps the last copy it received.

The access key AIO Bridge gives PC Stats and your layout, ping server and refresh choices are kept in the app's own
storage; the key can be revoked in AIO Bridge at any time. AIO Bridge keeps the widget's grid layout, ping server and
refresh rate too. No
analytics, no accounts, no ads.

## Terms and conditions

PC Stats is free and provided as is, without warranty of any kind. Figures are read from your PC and may be late,
missing or wrong; don't rely on them to protect your hardware. PC Stats needs the AIO Bridge app on an Android phone and
aio-server on a Windows PC with an NVIDIA GPU; CPU temperature needs HWiNFO and FPS needs PresentMon. The developer is
not liable for any loss or damage from using the app. These terms may change with future versions; continuing to use
the app means you accept the current terms. Questions: contact the developer through the Even Hub store page.

## Store review answers

- Permissions: Local network; Network for the widget (the relay address); Other: "Talks to the AIO Bridge app on this
  phone (127.0.0.1:8770), which reads the stats from the user's own PC; the dashboard widget reads them from the
  developer's relay"
- Data collection: none (no location, no AI). PC stats pass through the relay for the widget.
- Third-party services: Cloudflare (hosts the widget relay); HWiNFO and PresentMon run on the user's own PC
- AIO Bridge link: https://github.com/sheriffMoose/aio-bridge/releases/latest

## Assets

- Cover: `screenshots/0-cover.png` (576×288, transparent; tiles cut from the real `1-grid.png` capture)
- Screenshots (Even simulator, 576×288): `screenshots/1-grid.png`, `2-text.png`, `3-grid-2x2.png`, `4-grid-4x4.png`,
  `6-pc-offline.png`; `5-phone-editor.png` is the simulator's phone view and predates the Ping server setting
- Widget: `screenshots/7-widget.png` (expanded, built from AIO Bridge's real widget images per
  `public/widget/layout.json`, with the border the glasses draw; real values from a PC, default 3×4 grid) and `8-widget-card.png` (dashboard as on
  the glasses: 40/60 split, clock from Battery Status' dashboard screenshot, bordered card from the real images)
- Icon: `icon.png` (24×24, Even Hub icon rules); `icon-preview.png` is a 10× preview, not uploaded
