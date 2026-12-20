import { ERRORS, LABELS, type ScreenState } from "./screen";
import { symbol } from "./symbols";

// The glasses' short errors, as full instructions for the phone.
const TODO: Record<string, string> = {
  [ERRORS.bridge_down]: "Open AIO Bridge on your phone.",
  [ERRORS.not_paired]:
    "Pair your TV in AIO Bridge: tap your TV in the list (or type its IP address), then type the code your TV shows.",
  [ERRORS.tv_unreachable]:
    "Your TV is offline. Turn it on and make sure it's on the same Wi-Fi as this phone.",
  [ERRORS.allow]: "Tap Allow on your phone to let TV Remote use your TV.",
  [ERRORS.denied]: "Not allowed. Tap on the glasses to ask again, then tap Allow on your phone.",
};

const MODES = [
  ["swap_horiz", "Left / right", "Swipe to move left or right, tap for OK."],
  ["swap_vert", "Up / down", "Swipe to move up or down, tap for OK."],
  ["volume_up", "Volume", "Swipe to turn the volume up or down, tap to mute."],
  ["touch_app", "Buttons", "Swipe to pick Power, Connect, Disconnect, Back, Home or Mute, tap to press."],
] as const;

/** The Even app's phone page: the TV connection (or what to do), the last key, and the gesture guide. */
export function phoneHtml(s: ScreenState): string {
  const name = esc(s.tvName ?? "your TV");
  const top = s.error
    ? `<section class="todo">${symbol("info")}<p>${esc(TODO[s.error] ?? s.error)}</p></section>`
    : s.disconnected
      ? `<p class="state off">${symbol("tv_off")}Disconnected from ${name}. Press any key on the glasses to reconnect.</p>`
      : s.tvName
        ? `<p class="state on">${symbol("tv")}Connected to ${name}</p>`
        : `<p class="state off">${symbol("search")}Looking for your TV…</p>`;
  const last = s.last
    ? `<p class="last">Last key: ${esc(LABELS[s.last.key] ?? s.last.key)} ${s.last.ok ? symbol("check") : `${symbol("close")}not sent`}</p>`
    : "";
  return `${top}${last}
<section class="guide"><h2>Gestures on the glasses</h2>
<p>Hold to move to the next mode. Double tap to exit.</p>
${MODES.map(([icon, m, d]) => `<div class="mode">${symbol(icon)}<div><b>${m}</b><br>${d}</div></div>`).join("")}
</section>
<section class="help"><h2>Set up once</h2><ul>
<li>Install AIO Bridge on this phone and open it once.</li>
<li>Phone and TV on the same Wi-Fi; pair the TV in AIO Bridge with the code it shows.</li>
<li>The first time you open TV Remote, tap Allow on your phone.</li>
</ul></section>`;
}

const esc = (t: string) => t.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
