import {
  CreateStartUpPageContainer,
  ImageContainerProperty,
  ImageRawDataUpdate,
  ImageRawDataUpdateResult,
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
  INSET,
  centre,
  favorites,
  iconOf,
  layoutName,
  linesOf,
  move,
  pageOf,
  parseFavorites,
  parseLayout,
  perPage,
  step,
  tileRect,
  tileText,
  toggleFavorite,
  type Device,
  type Pending,
} from "./devices";
import { drawIcons, imageRects } from "./draw";
import { phoneHtml } from "./phone";

// SmartThings allows about 12 requests a minute per device; every 5 s brought HTTP 429s.
const POLL_MS = 15_000;
const TILE_ID = 2; // tiles are 2–7, after the capture box
const BAR_ID = 8;
const IMAGE_ID = 9; // the four icon images are 9–12
const imageName = (i: number) => `img${i}`; // see imageRects
const BAR_TEXT_W = 568 - 2 * 4; // the bar's width minus padding
// 3 s over the hub's own limits (smartthings_module.json: 40000 / 25000), so the hub answers first.
const DEVICES_MS = 43_000;
const SWITCH_MS = 28_000;
const FAILED_MS = 3000;

let bridge: EvenAppBridge;
let aio: AioClient;
let all: Device[] = [];
let ids: string[] = [];
let layout = parseLayout(null);
let selected = 0;
const pending = new Map<string, Pending>();
let message: string | null = "Connecting…"; // null: showing tiles
let notice: string | null = null; // an error shown in a bar over the tiles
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
  const tiles = onPage();
  // zOrderIndex is all-or-nothing per page and unique: images at the back (1–4), then capture, tiles, bar.
  const imageObject = imageRects(layout).map(
    (r, i) =>
      new ImageContainerProperty({
        containerID: IMAGE_ID + i,
        containerName: imageName(i),
        xPosition: r.x,
        yPosition: r.y,
        width: r.w,
        height: r.h,
        zOrderIndex: 1 + i,
      }),
  );
  const textObject = [
    // Gestures go to an invisible box holding one dot (as in TV Remote): a capture box with real text scrolls it.
    new TextContainerProperty({
      containerID: 1,
      containerName: "capture",
      xPosition: 0,
      yPosition: 0,
      width: 0,
      height: 0,
      isEventCapture: 1,
      zOrderIndex: 5,
      content: ".",
    }),
    ...tiles.map((d, k) => {
      const r = tileRect(k, layout);
      // Same thin border on every tile: the selection is the 【 】 and underline in the text, so a swipe needs no rebuild.
      return new TextContainerProperty({
        containerID: TILE_ID + k,
        containerName: `t${k}`,
        xPosition: r.x,
        yPosition: r.y,
        width: r.w,
        height: r.h,
        borderWidth: 1,
        borderColor: 5,
        borderRadius: 6,
        paddingLength: INSET - 1,
        isEventCapture: 0,
        zOrderIndex: 6 + k,
        content: text(d, k),
      });
    }),
    // Always on the page (empty when there's no error), so it comes and goes without a rebuild. Under the tiles, not
    // over them, as in the agent plugin: text boxes have no fill, so text beneath would show through.
    new TextContainerProperty({
      containerID: BAR_ID,
      containerName: "bar",
      xPosition: 4,
      yPosition: 245,
      width: 568,
      height: 41,
      paddingLength: 4,
      isEventCapture: 0,
      zOrderIndex: 12,
      content: barText(),
    }),
  ];
  return {
    containerTotalNum: textObject.length + imageObject.length,
    textObject,
    imageObject,
  };
}

/** The devices on the selected tile's page. */
const onPage = () => {
  const first = pageOf(selected, layout) * perPage(layout);
  return shownTiles().slice(first, first + perPage(layout));
};
/** Tile k's text: the ▶ marks the selection, hidden while the error bar is up (swipes are paused then). */
const text = (d: Device, k: number) =>
  tileText(
    d,
    pending.get(d.id),
    tileRect(0, layout).w - 2 * INSET,
    notice === null &&
      pageOf(selected, layout) * perPage(layout) + k === selected,
    linesOf(layout),
  );
const barText = () => (notice === null ? " " : centre(notice, BAR_TEXT_W));
/** A new key means rebuild (and resend the images, which a rebuild empties): only a new page or tile count. */
const pageKey = () => {
  if (message !== null) return "m";
  const n = shownTiles().length;
  const p = pageOf(selected, layout);
  return `g:${layoutName(layout)}:${p}:${Math.min(perPage(layout), n - p * perPage(layout))}`;
};

let shown = "";
let sentMsg = "";
let sentTiles: string[] = [];
let sentBar = "";
let sentImages: string[] = [];

/** Sends a text box's new content; true when the glasses took it. */
const upgrade = (containerID: number, containerName: string, content: string) =>
  bridge.textContainerUpgrade(
    new TextContainerUpgrade({ containerID, containerName, content }),
  );

async function renderOnce() {
  const key = pageKey();
  if (key !== shown) {
    // What this page carries, taken before the await: state may change while it is sent.
    const built = page(key);
    const msg = message ?? "";
    const tiles = onPage().map(text);
    const bar = barText();
    const ok = await bridge.rebuildPageContainer(
      new RebuildPageContainer(built),
    );
    if (!ok)
      return void console.error(`SmartThings: page "${key}" was refused`); // the next render retries
    shown = key;
    sentMsg = msg;
    sentTiles = tiles;
    sentBar = bar;
    sentImages = []; // a rebuilt page's images are empty
    again = true; // send the images, and anything that changed during the rebuild
    return;
  }
  if (message !== null) {
    if (message !== sentMsg && (await upgrade(2, "msg", message)))
      sentMsg = message;
    return;
  }
  // Text first (instant), images after (about a second each over Bluetooth).
  const bar = barText();
  if (bar !== sentBar && (await upgrade(BAR_ID, "bar", bar))) sentBar = bar;
  const tiles = onPage();
  for (const [k, d] of tiles.entries()) {
    const content = text(d, k);
    if (
      content !== sentTiles[k] &&
      (await upgrade(TILE_ID + k, `t${k}`, content))
    )
      sentTiles[k] = content;
  }
  const images = await drawIcons(tiles.map(iconOf), layout);
  for (const [i, imageData] of images.entries()) {
    const bytes = String(imageData);
    if (bytes === sentImages[i]) continue;
    if (again) return; // newer state is waiting: draw that instead of finishing a stale picture
    const r = await bridge.updateImageRawData(
      new ImageRawDataUpdate({
        containerID: IMAGE_ID + i,
        containerName: imageName(i),
        imageData,
      }),
    );
    if (r === ImageRawDataUpdateResult.success) sentImages[i] = bytes;
    else console.error(`SmartThings: image ${imageName(i)} refused: ${r}`);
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
    notice ??
    (shownTiles().length ? "Live on your glasses" : "Pick devices below");
  const html = phoneHtml(all, ids, status, layout);
  if (html === shownPhone) return;
  shownPhone = html;
  document.getElementById("app")!.innerHTML = html;
}

/** What the glasses show when there's no device list to show. */
function update(text: string | null) {
  if (text === null) notice = null;
  message = text ?? (shownTiles().length ? null : "Pick devices on your phone");
  selected = Math.max(0, Math.min(selected, shownTiles().length - 1)); // picks or devices went away
  void render();
}

const code = (e: unknown) => (e instanceof AioRpcError ? e.code : BRIDGE_DOWN);

/** An error: a bar over the tiles when there are tiles (swipes paused), else the message page. */
function problem(text: string) {
  if (message !== null || !shownTiles().length) return update(text);
  notice = text;
  void render();
}

function fail(e: unknown) {
  const c = code(e);
  if (c === NOT_AUTHORISED) return void pair();
  if (c === BRIDGE_DOWN) problem("Open AIO Bridge on your phone");
  else if (c === 1) problem("Sign in to SmartThings in AIO Bridge");
  else problem("SmartThings offline. Retrying…");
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
  if (notice !== null) return; // the bar is up: tiles stay still until it clears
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
  layout = parseLayout(await bridge.getLocalStorage("layout"));
  // Dev only (stripped from builds): ?seed=id1,id2 pre-picks devices and ?layout=2x1 picks a layout, since the simulator can't tap the phone page.
  if (import.meta.env.DEV) {
    const q = new URLSearchParams(location.search);
    ids = q.get("seed")?.split(",") ?? ids;
    layout = q.has("layout") ? parseLayout(q.get("layout")) : layout;
  }
  const app = document.getElementById("app")!;
  app.addEventListener("click", (e) => {
    const b = (e.target as HTMLElement).closest("button");
    if (!b) return;
    if (b.dataset.star) savePicks(toggleFavorite(ids, b.dataset.star));
    else if (b.dataset.up) savePicks(move(ids, b.dataset.up, -1));
    else if (b.dataset.down) savePicks(move(ids, b.dataset.down, 1));
    else if (b.dataset.layout) {
      layout = parseLayout(b.dataset.layout);
      void bridge.setLocalStorage("layout", layoutName(layout));
      void render(); // a new layout is a new page key: one rebuild
    }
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
