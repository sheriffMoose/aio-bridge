import { MAX_FAVORITES, favorites, type Device } from "./devices";

const esc = (s: string) =>
  s.replace(
    /[&<>"']/g,
    (c) =>
      ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[
        c
      ]!,
  );

const state = (d: Device) =>
  !d.online ? "offline" : d.on === null ? "" : d.on ? "on" : "off";

const star = (d: Device, picked: boolean) =>
  `<button class="star" data-star="${esc(d.id)}" aria-pressed="${picked}" aria-label="${picked ? "Remove from" : "Show on"} glasses">${picked ? "★" : "☆"}</button>`;

/** The phone page: the devices on the glasses (in order, with move buttons), then every device by room. */
export function phoneHtml(
  all: Device[],
  ids: string[],
  status: string,
): string {
  const picked = favorites(all, ids);
  const pickedHtml = picked.length
    ? `<ol class="picked">${picked
        .map(
          (d) =>
            `<li><span class="name">${esc(d.label)}</span><span class="state">${state(d)}</span>` +
            `<button data-up="${esc(d.id)}" aria-label="Move up">↑</button>` +
            `<button data-down="${esc(d.id)}" aria-label="Move down">↓</button>${star(d, true)}</li>`,
        )
        .join("")}</ol>`
    : `<ol class="picked"></ol><p class="note">Nothing on your glasses yet. Tap ☆ next to a device below.</p>`;
  const rooms = new Map<string, Device[]>();
  for (const d of all) rooms.set(d.room, [...(rooms.get(d.room) ?? []), d]);
  const roomsHtml = [...rooms.keys()]
    .sort((a, b) => a.localeCompare(b))
    .map(
      (r) =>
        `<h3>${esc(r)}</h3><ul class="card">${rooms
          .get(r)!
          .map(
            (d) =>
              `<li><span class="name">${esc(d.label)}</span><span class="state">${state(d)}</span>${star(d, ids.includes(d.id))}</li>`,
          )
          .join("")}</ul>`,
    )
    .join("");
  return (
    `<p class="status">${esc(status)}</p>` +
    `<h2>On your glasses (${picked.length}/${MAX_FAVORITES})</h2>${pickedHtml}` +
    `<h2>Your devices</h2><p class="note">Pick up to ${MAX_FAVORITES}. Swipe on the glasses to move, tap to switch.</p>${roomsHtml}`
  );
}
