import {
  LAYOUTS,
  MAX_FAVORITES,
  favorites,
  layoutName,
  type Device,
  type Layout,
} from "./devices";
import { symbol } from "./symbols";

const esc = (s: string) =>
  s.replace(
    /[&<>"']/g,
    (c) =>
      ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[
        c
      ]!,
  );

/** Leading icon and subtitle: the light's state, or offline (red text plus a crossed cloud, never colour alone). */
function stateBits(d: Device, room: boolean) {
  const where = room ? ` · ${esc(d.room)}` : "";
  if (!d.online)
    return {
      icon: symbol("cloud_off"),
      sub: `<span class="sub off">Offline${where}</span>`,
    };
  const text = d.on === null ? "Unknown" : d.on ? "On" : "Off";
  return {
    icon: symbol(d.on ? "lightbulb_fill" : "lightbulb"),
    sub: `<span class="sub">${text}${where}</span>`,
  };
}

const iconButton = (
  data: string,
  id: string,
  label: string,
  icon: string,
  extra = "",
) =>
  `<button class="icon" ${data}="${esc(id)}" aria-label="${label}"${extra}>${icon}</button>`;

const star = (d: Device, picked: boolean) =>
  iconButton(
    "data-star",
    d.id,
    picked
      ? `Remove ${esc(d.label)} from glasses`
      : `Show ${esc(d.label)} on glasses`,
    symbol(picked ? "star_fill" : "star"),
    ` aria-pressed="${picked}"`,
  );

function row(d: Device, trailing: string, room: boolean) {
  const { icon, sub } = stateBits(d, room);
  return `<li class="row"><span class="lead">${icon}</span><span class="text"><span class="title">${esc(d.label)}</span>${sub}</span>${trailing}</li>`;
}

/** The phone page: the devices on the glasses (in order, with move buttons), then every device by room. */
export function phoneHtml(
  all: Device[],
  ids: string[],
  status: string,
  layout: Layout,
): string {
  const picked = favorites(all, ids);
  const pickedHtml = picked.length
    ? `<ol class="card picked">${picked
        .map((d, i) =>
          row(
            d,
            iconButton(
              "data-up",
              d.id,
              `Move ${esc(d.label)} up`,
              symbol("arrow_upward"),
              i === 0 ? " disabled" : "",
            ) +
              iconButton(
                "data-down",
                d.id,
                `Move ${esc(d.label)} down`,
                symbol("arrow_downward"),
                i === picked.length - 1 ? " disabled" : "",
              ) +
              star(d, true),
            true,
          ),
        )
        .join("")}</ol>`
    : `<ol class="card picked"></ol><p class="card empty">Nothing on your glasses yet. Tap the star next to a device below.</p>`;
  const rooms = new Map<string, Device[]>();
  for (const d of all) rooms.set(d.room, [...(rooms.get(d.room) ?? []), d]);
  const roomsHtml = [...rooms.keys()]
    .sort((a, b) => a.localeCompare(b))
    .map(
      (r) =>
        `<h3>${esc(r)}</h3><ul class="card">${rooms
          .get(r)!
          .map((d) => row(d, star(d, ids.includes(d.id)), false))
          .join("")}</ul>`,
    )
    .join("");
  const layoutsHtml = LAYOUTS.map(
    (l) =>
      `<button data-layout="${layoutName(l)}" aria-pressed="${layoutName(l) === layoutName(layout)}" aria-label="${l.cols} columns, ${l.rows} ${l.rows === 1 ? "row" : "rows"}">${l.cols} × ${l.rows}</button>`,
  ).join("");
  return (
    `<p class="status">${esc(status)}</p>` +
    `<section><h2>Tile layout</h2><div class="card layouts">${layoutsHtml}</div></section>` +
    `<section><h2>On your glasses <span class="count">${picked.length}/${MAX_FAVORITES}</span></h2>${pickedHtml}</section>` +
    `<section><h2>Your devices</h2><p class="note">Pick up to ${MAX_FAVORITES}. On the glasses, swipe to move and tap to switch.</p>${roomsHtml}</section>`
  );
}
