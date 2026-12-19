# Overnight work, 19 Dec: what was built, what I decided, what only you can check

Branch `aio-bridge-tv-remote`, nothing pushed. Commits 3bc0c91 → 7df41a2 (plus `5896e1b` store text).

## What now works (checked on your phone and in the simulator)

- **AIO Bridge is a module hub** speaking **aio/1**: JSON-RPC 2.0 on `POST 127.0.0.1:8770/rpc`, OpenRPC manifests,
  long-poll events. Spec: [`protocol/aio-1.md`](../../../protocol/aio-1.md), schemas and examples beside it.
- **Any Android app can add a module** with the SDK (`aio-bridge/sdk`). The sample `samples/battery` works end to end
  over Binder: `battery.level`, `battery.changed`.
- **Glasses apps ask first.** A plugin calls `hub.pair`; the phone shows "Allow TV Remote to use Google TV?" (dialog
  when the app is open, notification otherwise). Tokens are bound to the plugin's origin and revocable.
- **TV Remote moved to aio/1** through `plugins/aio-client` (one-file TS client). The connection dot now updates from
  events, not a 2 s poll. First launch shows "Tap Allow on your phone".
- **AIO Bridge screen redesigned** (your ask from the other session): a calm settings-style screen that follows the
  phone's light/dark theme. Top: one status sentence ("Ready for your glasses" / "Bedroom TV 2 is offline") with a
  coloured bar. Then TV, Phone features (switches), Glasses apps (Remove access), with confirm dialogs and plain
  wording. New launcher icon (two lenses and a bridge).
- Tests: bridge app 108, SDK 7, battery 3, aio-client 9, plugin 38, all green. A fresh reviewer read the branch; its
  4 Important findings are fixed (module dead after an update, stale manifest, 25 s stall after a hub restart, prompt
  hiding the origin).

## Decisions I made for you (please check)

1. Design and plan treated as approved, as you asked overnight.
2. SDK stays inside the repo, not published (JitPack needs a public repo: your call).
3. No release signing key created. The SDK trusts this PC's debug key. **Third-party module apps signed with their own
   key can't be bound yet**: that needs your release key and signing policy.
4. Pairing: one waiting prompt per origin. After "Don't allow", the glasses say "Not allowed · tap to ask" and ask
   again only when you press something.
5. `tv.status` lost volume/app fields (that card was removed earlier). `/tv/*` REST and `/health` are gone; only `/rpc`.
6. Added the Private Network Access CORS header so a WebView page can call 127.0.0.1.
7. Screen look: lens-blue accent, no ALL-CAPS labels, no gradients, one bold element (the status line).
8. Store listing updated: double tap exits; "tap Allow on your phone" on first open. `tv-remote.ehpk` re-packed.

## Only you can check (about 10 minutes)

1. **The new AIO Bridge screen** (2 min): open the app in light and dark mode. Is it comfortable? Anything ugly?
2. **First launch on the glasses** (3 min): open TV Remote from `http://192.168.4.45:5174`. The glasses say "Tap Allow
   on your phone"; tap Allow on the phone; the pill shows "Bedroom TV 2 ●".
3. **The 3-row layout** (3 min, from the other session): swipe in ↔, hold to Buttons, press Back, Disconnect then
   Connection, double tap → exit dialog.
4. **Origin on real glasses**: in the Allow prompt, what does "Asked from …" say when it comes from the Even app?
5. Decide: publish the SDK (public repo?), and create a release signing key.

## Left as known minors (reviewer, not fixed)

Lock held while binding (up to 3 s), idle unbind can race a call, module timeouts not clamped, a timed-out Binder call
holds a thread, events pruned only on poll, SDK `onUnbind` kills its listener list, any -32003 wipes the plugin token,
re-pairing leaves old grants, pairing retries flicker the status while the bridge is down.
