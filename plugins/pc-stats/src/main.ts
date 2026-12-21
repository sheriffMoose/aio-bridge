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
import { drawGrid } from "./draw";
import { cellRect, parseLayout, type Layout } from "./layout";
import { METRICS } from "./metrics";
import {
  cleanHost,
  DEFAULT_PING,
  phoneHtml,
  readEditor,
  readPing,
  readRefresh,
  REFRESHES,
  seconds,
} from "./phone";
import { textGrid, type Snapshot } from "./text";

let bridge: EvenAppBridge;
let aio: AioClient;
let layout: Layout;
let snap: Snapshot | null = null;
let lastOk = 0;
let message: string | null = "Connecting…"; // null: showing data
let view: "grid" | "text" = "grid";
let gridBroken = false; // the glasses refused the image page: text only
let denied = false;
let ping = DEFAULT_PING; // the host aio-server pings
let pingCustom = false; // "Custom…" picked on the phone page
let pingError = false;
let pingTyped = ""; // the custom input's text, kept when invalid
let refresh = 1; // seconds between pc.metrics polls
let off = false; // swipe down (or tap then long press) blanks the glasses and pauses polling; a tap wakes them

const capture = () =>
  new TextContainerProperty({
    containerID: 1,
    containerName: "capture",
    xPosition: 0,
    yPosition: 0,
    width: 0,
    height: 0,
    isEventCapture: 1,
    content: ".",
  });

const QUADS = ["tl", "tr", "bl", "br"] as const;

/** Page for key "m" (one message), "grid" (four 288x144 images) or "t<cols>" (one text per column). */
function page(key: string) {
  if (key === "off")
    // one full-screen space: nothing lit (a lone 0x0 container may be refused)
    return {
      containerTotalNum: 1,
      textObject: [
        new TextContainerProperty({
          containerID: 1,
          containerName: "capture",
          xPosition: 0,
          yPosition: 0,
          width: 576,
          height: 288,
          isEventCapture: 1,
          content: " ",
        }),
      ],
    };
  const textObject = [capture()];
  const imageObject: ImageContainerProperty[] = [];
  if (key === "m")
    textObject.push(
      new TextContainerProperty({
        containerID: 2,
        containerName: "msg",
        xPosition: 48,
        yPosition: 124,
        width: 480,
        height: 40,
        content: message ?? " ",
      }),
    );
  else if (key === "grid")
    QUADS.forEach((name, i) =>
      imageObject.push(
        new ImageContainerProperty({
          containerID: 2 + i,
          containerName: name,
          xPosition: (i % 2) * 288,
          yPosition: Math.floor(i / 2) * 144,
          width: 288,
          height: 144,
        }),
      ),
    );
  else
    for (let c = 0; c < layout.cols; c++) {
      const r = cellRect(layout, c);
      textObject.push(
        new TextContainerProperty({
          containerID: 2 + c,
          containerName: `c${c}`,
          xPosition: r.x,
          yPosition: 0,
          width: r.w,
          height: 288,
          content: " ",
        }),
      );
    }
  return {
    containerTotalNum: textObject.length + imageObject.length,
    textObject,
    ...(imageObject.length ? { imageObject } : {}),
  };
}

const pageKey = () =>
  off
    ? "off"
    : message !== null
      ? "m"
      : view === "grid" && !gridBroken
        ? "grid"
        : `t${layout.cols}`;

let shown = "";
let sentMsg = "";
let sentQuads: string[] = [];
let sentCols: string[] = [];

async function renderOnce() {
  const key = pageKey();
  if (key !== shown) {
    const ok = await bridge.rebuildPageContainer(
      new RebuildPageContainer(page(key)),
    );
    if (!ok) console.error(`PC Stats: page "${key}" was refused`);
    if (!ok && key === "grid") {
      gridBroken = true;
      return renderOnce();
    }
    if (!ok) return; // the next render retries
    shown = key;
    sentMsg = message ?? "";
    sentQuads = [];
    sentCols = [];
  }
  if (key === "off") return;
  if (message !== null) {
    if (message === sentMsg) return;
    const sent = message;
    const ok = await bridge.textContainerUpgrade(
      new TextContainerUpgrade({
        containerID: 2,
        containerName: "msg",
        content: sent,
      }),
    );
    if (ok) sentMsg = sent;
  } else if (!snap) return;
  else if (key === "grid") {
    const quads = await drawGrid(layout, snap);
    for (const [i, imageData] of quads.entries()) {
      const bytes = String(imageData);
      if (bytes === sentQuads[i]) continue;
      const r = await bridge.updateImageRawData(
        new ImageRawDataUpdate({
          containerID: 2 + i,
          containerName: QUADS[i],
          imageData,
        }),
      );
      if (r === ImageRawDataUpdateResult.success) {
        sentQuads[i] = bytes;
        continue;
      }
      console.error(`PC Stats: image ${QUADS[i]} refused: ${r}`);
      if (r === ImageRawDataUpdateResult.imageSizeInvalid) gridBroken = true;
    }
  } else {
    for (const [c, s] of textGrid(layout, snap).entries()) {
      const content = s || " "; // the glasses ignore an empty update
      if (content === sentCols[c]) continue;
      const ok = await bridge.textContainerUpgrade(
        new TextContainerUpgrade({
          containerID: 2 + c,
          containerName: `c${c}`,
          content,
        }),
      );
      if (ok) sentCols[c] = content;
    }
  }
}

let busy = false;
let again = false;
/** One send at a time; a request while busy redraws once afterwards with the latest state (frames dropped, never queued). */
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
    console.error("PC Stats: render failed", e);
  } finally {
    busy = false;
  }
}

let shownPhone = "";
/** Rebuilds the form only when it changed; a status flip touches only the status line, so typing isn't lost. */
function showPhone() {
  const app = document.getElementById("app")!;
  const html = phoneHtml(
    layout,
    "",
    ping,
    pingCustom,
    pingError,
    pingTyped,
    refresh,
  );
  if (html !== shownPhone) {
    shownPhone = html;
    app.innerHTML = html;
  }
  app.querySelector(".status")!.textContent = message ?? "Live on your glasses";
}

function say(text: string | null) {
  message = text;
  void render();
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
let wake = () => {};
/** The poll's wait; a new glasses refresh rate ends it early. */
const nap = (ms: number) =>
  new Promise<void>((r) => {
    wake = r;
    setTimeout(r, ms);
  });
const code = (e: unknown) => (e instanceof AioRpcError ? e.code : BRIDGE_DOWN);

// An omitted key must read as null ("--"), not undefined ("NaN").
const normalise = (s: Snapshot): Snapshot => ({
  ts: s.ts,
  values: Object.fromEntries(
    METRICS.map((m) => [m.key, s.values?.[m.key] ?? null]),
  ) as Snapshot["values"],
  history: s.history ?? {},
});

async function poll() {
  for (;;) {
    if (off) {
      await nap(60_000); // a tap ends it
      continue;
    }
    const t0 = Date.now();
    try {
      snap = normalise(await aio.call<Snapshot>("pc.metrics", { ping }, 4500));
      lastOk = Date.now();
      say(null);
    } catch (e) {
      const c = code(e);
      if (c === NOT_AUTHORISED) return pair();
      if (c === BRIDGE_DOWN) say("Open AIO Bridge on your phone");
      else if (c === 1) say("Set up the PC in AIO Bridge");
      else if (c === -32602)
        say("Update AIO Bridge on your phone"); // an older hub rejects params it doesn't know
      else if (c === 2 || Date.now() - lastOk > refresh * 1000 + 2000)
        say("PC offline");
    }
    await nap(Math.max(0, refresh * 1000 - (Date.now() - t0)));
  }
}

async function pair() {
  try {
    await aio.pair(() => say("Tap Allow on your phone"));
    say("Connecting…");
    void poll();
  } catch (e) {
    if (code(e) === BRIDGE_DOWN) {
      say("Open AIO Bridge on your phone");
      await sleep(2000);
      return pair();
    }
    denied = true;
    say("Not allowed. Tap to ask again");
  }
}

function onEvent(e: EvenHubEvent) {
  const ev = e.textEvent ?? e.sysEvent;
  if (!ev) return;
  const t = ev.eventType ?? OsEventTypeList.CLICK_EVENT; // CLICK_EVENT is 0, which protobuf JSON may omit
  if (t === OsEventTypeList.DOUBLE_CLICK_EVENT)
    return void bridge.shutDownPageContainer(1); // the glasses' exit dialog
  const sleepGesture =
    t === OsEventTypeList.SCROLL_BOTTOM_EVENT || // swipe down
    t === OsEventTypeList.LONG_PRESS_EVENT; // tap then long press (the OS may keep it for its menu)
  if (sleepGesture && !denied && !off) {
    off = true;
    return void render();
  }
  if (t !== OsEventTypeList.CLICK_EVENT) return;
  if (off) {
    off = false;
    lastOk = Date.now(); // the pause isn't an outage
    wake(); // poll now
    return void render();
  }
  if (denied) {
    denied = false;
    void pair();
  } else if (message === null) {
    view = view === "grid" ? "text" : "grid";
    void render();
  }
}

async function main() {
  bridge = await waitForEvenAppBridge();
  layout = parseLayout(await bridge.getLocalStorage("layout"));
  const app = document.getElementById("app")!;
  ping =
    cleanHost((await bridge.getLocalStorage("ping")) || "") ?? DEFAULT_PING;
  refresh = seconds(await bridge.getLocalStorage("refresh"), REFRESHES, 1);
  app.addEventListener("change", (e) => {
    const id = (e.target as HTMLElement).id;
    if (id === "refresh") {
      refresh = readRefresh(app);
      void bridge.setLocalStorage("refresh", String(refresh));
      wake(); // poll now at the new rate
      return showPhone();
    }
    if ((e.target as HTMLElement).id.startsWith("ping")) {
      const r = readPing(app);
      pingCustom = r.custom;
      pingError = r.error;
      pingTyped = r.typed;
      if (r.host) {
        ping = r.host; // sent on the next poll
        void bridge.setLocalStorage("ping", ping);
      }
      return showPhone();
    }
    layout = readEditor(app);
    void bridge.setLocalStorage("layout", JSON.stringify(layout));
    void render();
  });
  showPhone();
  const r = await bridge.createStartUpPageContainer(
    new CreateStartUpPageContainer(page("m")),
  );
  if (r !== 0) console.error(`PC Stats: start-up page refused: ${r}`);
  shown = "m";
  sentMsg = message ?? "";
  bridge.onEvenHubEvent(onEvent);
  aio = new AioClient({
    name: "PC Stats",
    modules: ["pc"],
    store: {
      get: async (k) => (await bridge.getLocalStorage(k)) || null,
      set: async (k, v) => void (await bridge.setLocalStorage(k, v)),
    },
  });
  if (await aio.paired()) void poll();
  else void pair();
}

main();
