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

/** Pairing from the page: needs an AIO Bridge with `tv.find` (1.0.1+); [supported] is false on older ones. */
export type PairView = {
  supported: boolean;
  tvs: { name: string; host: string }[] | null; // null while searching
  pending: { host: string; name: string } | null; // the TV is showing a code
  busy: string | null;
  error: string | null;
};

/** The Even app's phone page: the TV connection (or what to do), pairing, the last key, and the gesture guide. */
export function phoneHtml(s: ScreenState, pair?: PairView): string {
  const name = esc(s.tvName ?? "your TV");
  const pairHere = !!pair?.supported && s.error === ERRORS.not_paired;
  const todo = pairHere
    ? "Pick your TV below, then type the code it shows."
    : (TODO[s.error ?? ""] ?? s.error);
  const top = s.error
    ? `<section class="todo">${symbol("info")}<p>${esc(todo ?? "")}</p></section>${pairHere ? pairSection(pair!) : ""}`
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
</ul>${pair?.supported && s.tvName ? `<button class="link" data-act="forget">Forget ${name}</button>` : ""}</section>`;
}

function pairSection(p: PairView): string {
  const status = p.busy ? `<p class="note">${esc(p.busy)}</p>` : "";
  const error = p.error ? `<p class="error">${esc(p.error)}</p>` : "";
  if (p.pending)
    return `<section class="pair"><h2>Pair your TV</h2>
<p>Type the code ${esc(p.pending.name)} shows.</p>
<form data-act="code"><input id="code" autocomplete="off" autocapitalize="characters" maxlength="6" placeholder="Code" />
<button>Pair</button></form>
<button class="link" data-act="cancel">Pick another TV</button>${status}${error}</section>`;
  const list =
    p.tvs === null
      ? `<p class="note">Looking for TVs on your Wi-Fi…</p>`
      : p.tvs.length === 0
        ? `<p class="note">No TVs found. Check the TV is on and on the same Wi-Fi as this phone.</p>`
        : p.tvs
            .map(
              (t) =>
                `<button class="tv" data-act="pick" data-host="${esc(t.host)}" data-name="${esc(t.name)}">${symbol("tv")}<span>${esc(t.name)}<small>${esc(t.host)}</small></span></button>`,
            )
            .join("");
  return `<section class="pair"><h2>Pair your TV</h2>${list}
<button class="link" data-act="find">Search again</button>
<form data-act="ip"><input id="ip" inputmode="decimal" autocomplete="off" placeholder="Or type the TV's IP address" />
<button>Pair</button></form>${status}${error}</section>`;
}

const esc = (t: string) => t.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
