# Battery Status: the phone page (short design)

**Why:** opening Battery Status in the Even app shows one dead line ("open on the glasses"). Beta testers get no help
on the phone when AIO Bridge is missing or not allowed.

**What (approved by Mostafa, "both, run with it"):**
- Everything works: dark page in the Even app's style, a "Live on your glasses" line, one card per device (phone,
  G2, R1, earbuds, watch; all of them, not the glasses' four), each with a ring gauge, percentage, name and charging.
- Something missing: one card on top with the same words the glasses show ("Open AIO Bridge on your phone",
  "Tap Allow on your phone", "Allow Nearby devices…"); device cards fill in once fixed.
- Bottom: a short "How to use" block.
- Same data and timer as the glasses (rendered from `draw()` and `setNote()` in `main.ts`), so they never disagree.

**Approaches:** (a) render from the existing state in `main.ts` into the page's own DOM: picked, no new plumbing;
(b) a separate page polling AIO Bridge: two sources that can disagree; (c) a framework UI: a dependency for one page.

**Builder's calls:** a pure `phoneHtml(state, note, idle)` in `src/phone.ts` (testable without a DOM); device names
are escaped (they come from Bluetooth); the gauge turns red at 15% or less on the phone only; no AIO Bridge download
link (there's no public one yet).
