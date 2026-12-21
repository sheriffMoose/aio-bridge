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

// Material Symbols (Apache 2.0): touch-app, touch-long, touch-double
const ICONS = {
  tap: "M10.475 22q-.7 0-1.312-.3t-1.038-.85l-5.45-6.925l.475-.5q.5-.525 1.2-.625t1.3.275L7.5 14.2V6q0-.425.288-.712T8.5 5t.725.288t.3.712v5H17q1.25 0 2.125.875T20 14v4q0 1.65-1.175 2.825T16 22zm-6.3-13.5q-.325-.55-.5-1.187T3.5 6q0-2.075 1.463-3.537T8.5 1t3.538 1.463T13.5 6q0 .675-.175 1.313t-.5 1.187l-1.725-1q.2-.35.3-.712T11.5 6q0-1.25-.875-2.125T8.5 3t-2.125.875T5.5 6q0 .425.1.788t.3.712z",
  long: "M8.475 0q2.5 0 4.25 1.75T14.475 6q0 .825-.213 1.588t-.612 1.437l-1.3-.75q.3-.5.463-1.075t.162-1.2q0-1.875-1.312-3.187T8.474 1.5T5.288 2.813T3.975 6q0 .625.15 1.2t.45 1.075L3.275 9q-.4-.65-.6-1.412T2.475 6q0-2.5 1.75-4.25T8.475 0m0 2.5q1.45 0 2.475 1.025T11.975 6q0 .5-.125.938t-.375.837l-1.3-.75q.125-.225.2-.488T10.45 6q0-.825-.587-1.412T8.45 4q-.85 0-1.425.588T6.45 6q0 .275.075.538t.2.487l-1.3.75q-.225-.4-.337-.838T4.975 6q0-1.45 1.013-2.475T8.475 2.5m2 19.5q-.7 0-1.312-.3t-1.038-.85l-5.45-6.925l.475-.5q.5-.525 1.2-.625t1.3.275L7.5 14.2V6q0-.425.288-.712T8.5 5t.725.288t.3.712v5H17q1.25 0 2.125.875T20 14v4q0 1.65-1.175 2.825T16 22z",
  double:
    "m13.975 3.4l1-1.75q1.175.65 1.85 1.825T17.5 6q0 .675-.175 1.313t-.5 1.187l-1.725-1q.2-.35.3-.712T15.5 6q0-.8-.413-1.5t-1.112-1.1m-3.5 18.6q-.7 0-1.312-.3t-1.038-.85l-5.45-6.925l.475-.5q.5-.525 1.2-.625t1.3.275L7.5 14.2V6q0-.425.288-.712T8.5 5t.725.288t.3.712v5H17q1.25 0 2.125.875T20 14v4q0 1.65-1.175 2.825T16 22zm-6.3-13.5q-.325-.55-.5-1.187T3.5 6q0-2.075 1.463-3.537T8.5 1t3.538 1.463T13.5 6q0 .675-.175 1.313t-.5 1.187l-1.725-1q.2-.35.3-.712T11.5 6q0-1.25-.875-2.125T8.5 3t-2.125.875T5.5 6q0 .425.1.788t.3.712z",
};
const icon = (k: keyof typeof ICONS) =>
  `<svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="${ICONS[k]}"/></svg>`;

/** Pairing from the page: needs an AIO Bridge with `tv.find` (1.0.1+); [supported] is false on older ones. */
export type PairView = {
  supported: boolean;
  tvs: { name: string; host: string }[] | null; // null while searching
  pending: { host: string; name: string } | null; // the TV is showing a code
  busy: string | null;
  error: string | null;
  paired?: PairedTv[] | null; // every paired TV, from an AIO Bridge that can switch TVs (1.0.4+); null on older ones
};

export type PairedTv = { name: string; host: string; active: boolean };

/** The Even app's phone page: the TV connection (or what to do), pairing, the last key, and the gesture guide. */
export function phoneHtml(s: ScreenState, pair?: PairView): string {
  const name = esc(s.tvName ?? "your TV");
  const multi = !!pair?.supported && !!pair.paired; // the TVs list is always shown
  const pairHere = !!pair?.supported && s.error === ERRORS.not_paired;
  const todo = pairHere
    ? multi && pair!.paired!.length
      ? "Connect one of your TVs below, or pair another."
      : "Pick your TV below, then type the code it shows."
    : (TODO[s.error ?? ""] ?? s.error);
  const top = s.error
    ? `<section class="todo">${symbol("info")}<p>${esc(todo ?? "")}</p></section>${pairHere && !multi ? pairSection(pair!) : ""}`
    : s.disconnected
      ? `<p class="state off">${symbol("tv_off")}Disconnected from ${name}. Press any key on the glasses to reconnect.</p>`
      : s.tvName
        ? multi
          ? "" // the TVs list marks the connected one
          : `<p class="state on">${symbol("tv")}Connected to ${name}</p>`
        : `<p class="state off">${symbol("search")}Looking for your TV…</p>`;
  const last = s.last
    ? `<p class="last">Last key: ${esc(LABELS[s.last.key] ?? s.last.key)} ${s.last.ok ? symbol("check") : `${symbol("close")}not sent`}</p>`
    : "";
  return `${top}${last}${multi ? tvsSection(pair!) : ""}
<section class="guide"><h2>Gestures on the glasses</h2>
<ul class="gestures"><li>${icon("long")}<span>Hold to move to the next mode.</span></li><li>${icon("double")}<span>Double tap to exit.</span></li></ul>
${MODES.map(([icon, m, d]) => `<div class="mode">${symbol(icon)}<div><b>${m}</b><br>${d}</div></div>`).join("")}
</section>
<section class="help"><h2>Set up once</h2><ul>
<li>Install AIO Bridge on this phone and open it once.</li>
<li>Phone and TV on the same Wi-Fi; pair the TV in AIO Bridge with the code it shows.</li>
<li>The first time you open TV Remote, tap Allow on your phone.</li>
</ul>${pair?.supported && s.tvName && !multi ? `<button class="link" data-act="forget">Forget ${name}</button>` : ""}</section>`;
}

const notes = (p: PairView) =>
  (p.busy ? `<p class="note">${esc(p.busy)}</p>` : "") +
  (p.error ? `<p class="error">${esc(p.error)}</p>` : "");

const codeForm = (p: PairView, title: string) => `<section class="pair"><h2>${title}</h2>
<p>Type the code ${esc(p.pending!.name)} shows.</p>
<form data-act="code"><input id="code" autocomplete="off" autocapitalize="characters" maxlength="6" placeholder="Code" />
<button class="pairbtn">Pair</button></form>
<button class="link" data-act="cancel">Pick another TV</button>${notes(p)}</section>`;

const ipForm = `<form data-act="ip"><input id="ip" inputmode="decimal" autocomplete="off" placeholder="Or type the TV's IP address" />
<button class="pairbtn">Pair</button></form>`;

const tvRow = (name: string, host: string, action: string) =>
  `<div class="tv row">${symbol("tv")}<span class="name">${esc(name)}<small>${esc(host)}</small></span>${action}</div>`;

/** Every paired TV (Connect switches, no code) and every other TV found on the Wi-Fi (Pair), plus the IP box. */
function tvsSection(p: PairView): string {
  if (p.pending) return codeForm(p, "Pair a TV");
  const paired = p.paired!;
  const rows = paired.map((t) =>
    tvRow(
      t.name,
      t.host,
      `${t.active ? `<b class="on">Connected</b>` : `<button class="act" data-act="use" data-host="${esc(t.host)}" data-name="${esc(t.name)}">Connect</button>`}<button class="link" data-act="forget" data-host="${esc(t.host)}">Forget</button>`,
    ),
  );
  for (const t of p.tvs ?? [])
    if (!paired.some((x) => x.host === t.host))
      rows.push(
        tvRow(
          t.name,
          t.host,
          `<span class="slot"></span><button class="pairbtn" data-act="pick" data-host="${esc(t.host)}" data-name="${esc(t.name)}">Pair</button>`,
        ),
      );
  const search =
    p.tvs === null
      ? `<p class="note">Looking for TVs on your Wi-Fi…</p>`
      : rows.length === 0
        ? `<p class="note">No TVs found. Check the TV is on and on the same Wi-Fi as this phone.</p>`
        : "";
  return `<section class="pair"><h2>TVs</h2>${rows.join("")}${search}
<button class="link" data-act="find">Search again</button>
${ipForm}${notes(p)}</section>`;
}

function pairSection(p: PairView): string {
  if (p.pending) return codeForm(p, "Pair your TV");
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
${ipForm}${notes(p)}</section>`;
}

const esc = (t: string) => t.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
