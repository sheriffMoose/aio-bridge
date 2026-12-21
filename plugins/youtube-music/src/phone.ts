import {
  fmt,
  currentIndex,
  positionNow,
  volPct,
  type Line,
  type State,
} from "./view";

export type Phone = {
  status: string;
  problem: boolean; // red status (the words say it too)
  state: State;
  lines: Line[] | null; // null: still looking
  source: "ytmusic" | "lrclib" | null;
  cover: string | null; // data: URL of the cover PNG
  now: number;
};

// Material Symbols (filled, 24px), Apache-2.0, inlined as in SmartThings: the plugin may only reach 127.0.0.1.
const PATHS = {
  prev: "M220-240v-480h80v480h-80Zm520 0L380-480l360-240v480Z",
  next: "M660-240v-480h80v480h-80Zm-440 0v-480l360 240-360 240Z",
  play: "M320-200v-560l440 280-440 280Z",
  pause: "M520-200v-560h240v560H520Zm-320 0v-560h240v560H200Z",
  volDown: "M200-440v-80h560v80H200Z",
  volUp: "M440-440H200v-80h240v-240h80v240h240v80H520v240h-80v-240Z",
};

const esc = (s: string) =>
  s.replace(
    /[&<>"']/g,
    (c) =>
      ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[
        c
      ]!,
  );

const button = (action: string, icon: keyof typeof PATHS, label: string) =>
  `<button class="icon" data-action="${action}" aria-label="${label}"><svg class="sym" viewBox="0 -960 960 960" aria-hidden="true"><path d="${PATHS[icon]}"/></svg></button>`;

/** The phone page: status, then (while something plays) what's playing with controls, and its lyrics. */
export function phoneHtml(p: Phone): string {
  const status = `<p class="status${p.problem ? " off" : ""}">${esc(p.status)}</p>`;
  const s = p.state;
  if (p.problem || !s.available) return status;
  const pos = positionNow(s, p.now);
  const dur = s.durationMs ?? 0;
  const pct = dur > 0 ? Math.min(100, (pos / dur) * 100) : 0;
  const time = dur > 0 ? `${fmt(pos)} / ${fmt(dur)}` : fmt(pos);
  const cover = p.cover
    ? `<img class="cover" src="${p.cover}" alt="">`
    : `<span class="cover"></span>`;
  const playing = `<section><div class="card player">
<div class="now">${cover}<span class="text"><span class="title" dir="auto">${esc(s.title ?? "")}</span><span class="sub" dir="auto">${esc(s.artist ?? "")}</span>${s.app ? `<span class="sub">${esc(s.app)}</span>` : ""}</span></div>
<input class="seek" type="range" min="0" max="${dur}" step="1000" value="${Math.round(Math.min(pos, dur))}" aria-label="Position" style="--pct:${pct.toFixed(1)}%"${dur > 0 ? "" : " disabled"}>
<p class="time">${time}</p>
<div class="controls">${button("prev", "prev", "Previous")}${s.playing ? button("toggle", "pause", "Pause") : button("toggle", "play", "Play")}${button("next", "next", "Next")}<span class="gap"></span>${button("volDown", "volDown", "Volume down")}<span class="vol">${volPct(s)}%</span>${button("volUp", "volUp", "Volume up")}</div>
</div></section>`;
  return status + playing + lyricsHtml(p, pos);
}

function lyricsHtml(p: Phone, pos: number): string {
  const from =
    p.source === "ytmusic"
      ? " from YouTube Music"
      : p.source === "lrclib"
        ? " from LRCLIB"
        : "";
  const head = `<h2>Lyrics<span class="count">${from}</span></h2>`;
  if (p.lines === null)
    return `<section>${head}<p class="card empty">Looking for lyrics…</p></section>`;
  if (!p.lines.length)
    return `<section>${head}<p class="card empty">No lyrics for this song</p></section>`;
  const now = currentIndex(p.lines, pos);
  return `<section>${head}<ol class="card lyrics" dir="auto">${p.lines
    .map(
      (l, i) =>
        `<li${i === now ? ' aria-current="true"' : ""} dir="auto">${esc(l.text)}</li>`,
    )
    .join("")}</ol></section>`;
}
