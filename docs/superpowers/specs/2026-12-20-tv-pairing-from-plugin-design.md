# Pair the TV from TV Remote's phone page (short design)

**Why:** a new user should get TV Remote working without leaving the Even app: open it, pick the TV, type the code.

**What (approved by Mostafa, "yes, run with it"):**
- AIO Bridge's `tv` module gains `find` (TVs on the Wi-Fi), `pair` (start pairing: the TV shows a code), `code`
  (send the code) and `forget`. Only plugins already allowed the `tv` module can call them.
- TV Remote's phone page, with no TV paired: a "Pair your TV" section listing found TVs (and an IP box); tap a TV,
  type the code from the TV, press Pair; errors (wrong code, TV unreachable) show in place. Paired: "Connected to
  <TV>" and a Forget button.
- Needs AIO Bridge 1.0.1 (GitHub release) and TV Remote 1.0.1 (Even Hub). On the old AIO Bridge the page keeps the
  "pair in AIO Bridge" instructions.

**Approaches:** (a) new `tv` module methods over the existing `TvController` pairing and discovery: picked, reuses
everything; (b) a separate `pairing` module: a second permission for one feature; (c) deep-link into AIO Bridge's
screen: leaves the Even app, which is what this is meant to avoid.

**Builder's calls:** errors `pair_failed` (3) and `wrong_code` (4); a wrong code keeps the pending pairing so the
user can retype; `find` listens 3 s; Bluetooth devices stay out of scope (Android pairs them only in its own dialog).
