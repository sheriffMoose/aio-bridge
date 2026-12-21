import {
  CreateStartUpPageContainer,
  OsEventTypeList,
  RebuildPageContainer,
  TextContainerProperty,
  TextContainerUpgrade,
  waitForEvenAppBridge,
  type EvenAppBridge,
  type EvenHubEvent,
} from "@evenrealities/even_hub_sdk";
import {
  AioClient,
  AioRpcError,
  BRIDGE_DOWN,
  NOT_AUTHORISED,
} from "../../aio-client/aio-client";
import {
  GRID,
  favorites,
  move,
  pageOf,
  parseFavorites,
  perPage,
  step,
  tileRect,
  tileText,
  toggleFavorite,
  type Device,
  type Pending,
} from "./devices";
import { phoneHtml } from "./phone";

const POLL_MS = 5000;
// 3 s over the hub's own limits (smartthings_module.json: 40000 / 25000), so the hub answers first.
const DEVICES_MS = 43_000;
const SWITCH_MS = 28_000;
const FAILED_MS = 3000;

let bridge: EvenAppBridge;
let aio: AioClient;
let all: Device[] = [];
let ids: string[] = [];
const layout = GRID;
let selected = 0;
const pending = new Map<string, Pending>();
let message: string | null = "Connecting…"; // null: showing tiles
let denied = false;

const shownTiles = () => favorites(all, ids);

/** Page "m" (one message) or the grid page of the selected tile: one bordered text box per device, the selected one bright. */
function page(key: string) {
  if (key === "m")
    return {
      containerTotalNum: 2,
      textObject: [
        new TextContainerProperty({
          containerID: 1,
          containerName: "capture",
          xPosition: 0,
          yPosition: 0,
          width: 0,
          height: 0,
          isEventCapture: 1,
          content: ".",
        }),
        new TextContainerProperty({
          containerID: 2,
          containerName: "msg",
          xPosition: 48,
          yPosition: 124,
          width: 480,
          height: 40,
          content: message ?? " ",
        }),
      ],
    };
  const tiles = shownTiles();
  const first = pageOf(selected, layout) * perPage(layout);
  const textObject = tiles.slice(first, first + perPage(layout)).map((d, k) => {
    const r = tileRect(k, layout);
    const on = first + k === selected;
    return new TextContainerProperty({
      containerID: 1 + k,
      containerName: `t${k}`,
      xPosition: r.x,
      yPosition: r.y,
      width: r.w,
      height: r.h,
      borderWidth: on ? 3 : 1,
      borderColor: on ? 15 : 5,
      borderRadius: 6,
      paddingLength: 6,
      isEventCapture: k === 0 ? 1 : 0, // one box takes the gestures; the selection is ours
      content: tileText(d, pending.get(d.id)),
    });
  });
  return { containerTotalNum: textObject.length, textObject };
}

/** A new key means rebuild (layout or selection changed); same key means only changed texts are sent. */
const pageKey = () => {
  if (message !== null) return "m";
  const n = shownTiles().length;
  return `g:${selected}:${Math.min(perPage(layout), n - pageOf(selected, layout) * perPage(layout))}`;
};

let shown = "";
let sentMsg = "";
let sentTiles: string[] = [];

async function renderOnce() {
  const key = pageKey();
  if (key !== shown) {
    // What this page carries, taken before the await: state may change while it is sent.
    const built = page(key);
    const msg = message ?? "";
    const first = pageOf(selected, layout) * perPage(layout);
    const tiles = shownTiles()
      .slice(first, first + perPage(layout))
      .map((d) => tileText(d, pending.get(d.id)));
    const ok = await bridge.rebuildPageContainer(
      new RebuildPageContainer(built),
    );
    if (!ok)
      return void console.error(`SmartThings: page "${key}" was refused`); // the next render retries
    shown = key;
    sentMsg = msg;
    sentTiles = tiles;
    again = true; // send anything that changed during the rebuild
    return;
  }
  if (message !== null) {
    if (message === sentMsg) return;
    const sent = message;
    if (
      await bridge.textContainerUpgrade(
        new TextContainerUpgrade({
          containerID: 2,
          containerName: "msg",
          content: sent,
        }),
      )
    )
      sentMsg = sent;
    return;
  }
  const first = pageOf(selected, layout) * perPage(layout);
  for (const [k, d] of shownTiles()
    .slice(first, first + perPage(layout))
    .entries()) {
    const content = tileText(d, pending.get(d.id));
    if (content === sentTiles[k]) continue;
    if (
      await bridge.textContainerUpgrade(
        new TextContainerUpgrade({
          containerID: 1 + k,
          containerName: `t${k}`,
          content,
        }),
      )
    )
      sentTiles[k] = content;
  }
}

let busy = false;
let again = false;
/** One send at a time; a request while busy redraws once afterwards with the latest state. */
async function render() {
  showPhone();
  if (busy) return void (again = true);
  busy = true;
  try {
    do {
      again = false;
      await renderOnce();
    } while (again);
  } catch (e) {
    console.error("SmartThings: render failed", e);
  } finally {
    busy = false;
  }
}

let shownPhone = "";
function showPhone() {
  const status =
    message ??
    (shownTiles().length ? "Live on your glasses" : "Pick devices below");
  const html = phoneHtml(all, ids, status);
  if (html === shownPhone) return;
  shownPhone = html;
  document.getElementById("app")!.innerHTML = html;
}

/** What the glasses show when there's no device list to show. */
function update(text: string | null) {
  message = text ?? (shownTiles().length ? null : "Pick devices on your phone");
  selected = Math.max(0, Math.min(selected, shownTiles().length - 1)); // picks or devices went away
  void render();
}

const code = (e: unknown) => (e instanceof AioRpcError ? e.code : BRIDGE_DOWN);

function fail(e: unknown) {
  const c = code(e);
  if (c === NOT_AUTHORISED) return void pair();
  if (c === BRIDGE_DOWN) update("Open AIO Bridge on your phone");
  else if (c === 1) update("Sign in to SmartThings in AIO Bridge");
  else update("SmartThings offline");
}

let wake = () => {};
const nap = (ms: number) =>
  new Promise<void>((r) => {
    wake = r;
    setTimeout(r, ms);
  });

async function refresh() {
  try {
    all = (
      await aio.call<{ devices: Device[] }>(
        "smartthings.devices",
        {},
        DEVICES_MS,
      )
    ).devices;
    update(null);
  } catch (e) {
    fail(e);
  }
}

let polling = false;
/** The one poll loop; it idles while pairing or after a refusal. */
async function poll() {
  if (polling) return;
  polling = true;
  for (;;) {
    if (pairing) await pairing;
    if (!denied) await refresh();
    await nap(POLL_MS);
  }
}

async function toggle() {
  const d = shownTiles()[selected];
  if (!d || pending.get(d.id) === "busy") return;
  pending.set(d.id, "busy");
  void render();
  try {
    const r = await aio.call<{ on: boolean }>(
      "smartthings.switch",
      { id: d.id, on: d.on !== true },
      SWITCH_MS,
    );
    pending.delete(d.id);
    const now = all.find((x) => x.id === d.id); // a poll may have replaced the list meanwhile
    if (now) now.on = r.on;
  } catch (e) {
    pending.set(d.id, "failed");
    if (code(e) === 1 || code(e) === BRIDGE_DOWN || code(e) === NOT_AUTHORISED)
      fail(e);
    setTimeout(() => {
      if (pending.get(d.id) === "failed") pending.delete(d.id);
      void render();
    }, FAILED_MS);
  }
  void render();
}

let pairing: Promise<void> | null = null;
/** At most one pairing at a time, however many calls come back NOT_AUTHORISED. */
function pair() {
  pairing ??= (async () => {
    for (;;) {
      try {
        await aio.pair(() => update("Tap Allow on your phone"));
        update("Connecting…");
        return;
      } catch (e) {
        if (code(e) !== BRIDGE_DOWN) {
          denied = true;
          update("Not allowed. Tap to ask again");
          return;
        }
        update("Open AIO Bridge on your phone");
        await new Promise((r) => setTimeout(r, 2000));
      }
    }
  })().finally(() => {
    pairing = null;
    wake(); // poll right away
  });
  return pairing;
}

function onEvent(e: EvenHubEvent) {
  const ev = e.textEvent ?? e.sysEvent;
  if (!ev) return;
  const t = ev.eventType ?? OsEventTypeList.CLICK_EVENT; // CLICK_EVENT is 0, which protobuf JSON may omit
  if (t === OsEventTypeList.DOUBLE_CLICK_EVENT)
    return void bridge.shutDownPageContainer(1); // the glasses' exit dialog
  if (t === OsEventTypeList.FOREGROUND_ENTER_EVENT) return wake(); // back on screen: fresh states now
  if (message !== null) {
    if (t === OsEventTypeList.CLICK_EVENT && denied) {
      denied = false;
      void pair();
    }
    return;
  }
  const n = shownTiles().length;
  if (t === OsEventTypeList.SCROLL_BOTTOM_EVENT)
    selected = step(selected, n, 1);
  else if (t === OsEventTypeList.SCROLL_TOP_EVENT)
    selected = step(selected, n, -1);
  else if (t === OsEventTypeList.CLICK_EVENT) return void toggle();
  else return;
  void render();
}

function savePicks(next: string[]) {
  ids = next;
  void bridge.setLocalStorage("favorites", JSON.stringify(ids));
  update(
    message !== null && message !== "Pick devices on your phone"
      ? message
      : null,
  );
}

async function main() {
  bridge = await waitForEvenAppBridge();
  ids = parseFavorites(await bridge.getLocalStorage("favorites"));
  // Dev only (stripped from builds): ?seed=id1,id2 pre-picks devices, since the simulator can't tap the phone page.
  if (import.meta.env.DEV)
    ids = new URLSearchParams(location.search).get("seed")?.split(",") ?? ids;
  const app = document.getElementById("app")!;
  app.addEventListener("click", (e) => {
    const b = (e.target as HTMLElement).closest("button");
    if (!b) return;
    if (b.dataset.star) savePicks(toggleFavorite(ids, b.dataset.star));
    else if (b.dataset.up) savePicks(move(ids, b.dataset.up, -1));
    else if (b.dataset.down) savePicks(move(ids, b.dataset.down, 1));
  });
  showPhone();
  const r = await bridge.createStartUpPageContainer(
    new CreateStartUpPageContainer(page("m")),
  );
  if (r !== 0) console.error(`SmartThings: start-up page refused: ${r}`);
  shown = "m";
  sentMsg = message ?? "";
  bridge.onEvenHubEvent(onEvent);
  aio = new AioClient({
    name: "SmartThings",
    modules: ["smartthings"],
    store: {
      get: async (k) => (await bridge.getLocalStorage(k)) || null,
      set: async (k, v) => void (await bridge.setLocalStorage(k, v)),
    },
  });
  if (!(await aio.paired())) void pair();
  void poll();
}

main();
