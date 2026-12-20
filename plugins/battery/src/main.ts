import {
  CreateStartUpPageContainer,
  ImageContainerProperty,
  ImageRawDataUpdate,
  OsEventTypeList,
  TextContainerProperty,
  TextContainerUpgrade,
  waitForEvenAppBridge,
  type DeviceStatus,
  type EvenAppBridge,
  type EvenHubEvent,
} from "@evenrealities/even_hub_sdk";
import {
  AioClient,
  AioRpcError,
  BRIDGE_DOWN,
  NOT_AUTHORISED,
} from "../../aio-client/aio-client";
import { board, H, W } from "./draw";
import { gauges, type Gadget, type Level } from "./gauges";
import { phoneHtml } from "./phone";

let bridge: EvenAppBridge;
let aio: AioClient;
const state: {
  phoneName?: string;
  glassesName?: string;
  phone?: Level;
  glasses?: Level;
  ring?: Level;
  devices: Gadget[];
} = { devices: [] };
// The line under the gauges: what to do. Never blank: the glasses ignore an empty text update, so the old note would stay.
const IDLE = "Double tap to exit";
let note = "";
let denied = false;

// 576x288: the 400x200 board of gauges as four 200x100 tiles (the most the glasses show), one line of help below.
const X = (576 - 2 * W) / 2;
const Y = 24;
const tileAt = (id: number, col: number, row: number) => ({
  containerID: id,
  xPosition: X + col * W,
  yPosition: Y + row * H,
  width: W,
  height: H,
});
const IMAGES = {
  tl: tileAt(3, 0, 0),
  tr: tileAt(4, 1, 0),
  bl: tileAt(5, 0, 1),
  br: tileAt(6, 1, 1),
};

const TEXTS = {
  capture: {
    containerID: 1,
    xPosition: 0,
    yPosition: 0,
    width: 0,
    height: 0,
    isEventCapture: 1,
    content: ".",
  },
  note: {
    containerID: 2,
    xPosition: 48,
    yPosition: 236,
    width: 480,
    height: 40,
    isEventCapture: 0,
    content: IDLE,
  },
};

const page = () =>
  new CreateStartUpPageContainer({
    containerTotalNum: 6,
    textObject: Object.entries(TEXTS).map(
      ([name, p]) => new TextContainerProperty({ ...p, containerName: name }),
    ),
    imageObject: Object.entries(IMAGES).map(
      ([name, p]) => new ImageContainerProperty({ ...p, containerName: name }),
    ),
  });

let drawn = "";
let drawing = false;
/** Sends only what changed; one redraw at a time, the latest state wins. */
async function draw() {
  showPhone();
  const list = gauges(state);
  const key = JSON.stringify(list);
  if (key === drawn || drawing) return;
  drawing = true;
  drawn = key;
  const tiles = await board(list);
  for (const [k, name] of (["tl", "tr", "bl", "br"] as const).entries()) {
    const imageData = tiles[k];
    await bridge.updateImageRawData(
      new ImageRawDataUpdate({
        containerID: IMAGES[name].containerID,
        containerName: name,
        imageData,
      }),
    );
  }
  drawing = false;
  if (JSON.stringify(gauges(state)) !== drawn) void draw();
}

/** The page the Even app shows on the phone; redrawn with the glasses, from the same state. */
let shownPage = "";
function showPhone() {
  const html = phoneHtml(state, note || IDLE, IDLE);
  if (html === shownPage) return;
  shownPage = html;
  document.getElementById("app")!.innerHTML = html;
}

let shownNote = IDLE;
function setNote(text: string) {
  note = text;
  showPhone();
  if (note === shownNote) return;
  shownNote = note;
  void bridge.textContainerUpgrade(
    new TextContainerUpgrade({
      containerID: 2,
      containerName: "note",
      content: note,
    }),
  );
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
const code = (e: unknown) => (e instanceof AioRpcError ? e.code : BRIDGE_DOWN);

/** Phone level and Bluetooth devices from the battery module, then its events until something breaks. */
let resend = () => {};

async function follow() {
  resend();
  // Bluetooth broadcasts can be missed (Samsung sends some only to its own apps): look again each minute too.
  setInterval(() => void devices().then(draw, () => {}), 60_000);
  for (;;) {
    try {
      const r = await aio.call<Level & { name?: string }>("battery.level");
      state.phone = r;
      state.phoneName = r.name;
      await devices();
      void draw();
      setNote(note.startsWith("Allow") ? note : IDLE);
      await aio.events(
        ["battery.changed", "battery.devices_changed"],
        (topic, p) => {
          if (topic === "battery.changed") state.phone = p as Level;
          else state.devices = (p as { devices: Gadget[] }).devices;
          void draw();
        },
        new AbortController().signal, // never stopped: the plugin lives as long as its page
      );
    } catch (e) {
      if (code(e) === NOT_AUTHORISED) return pair();
      setNote(
        code(e) === BRIDGE_DOWN
          ? "Open AIO Bridge on your phone"
          : "Turn on Battery Status in AIO Bridge",
      );
      await sleep(3000);
    }
  }
}

async function devices() {
  try {
    state.devices = (
      await aio.call<{ devices: Gadget[] }>("battery.devices")
    ).devices;
  } catch (e) {
    if (code(e) !== 2) throw e;
    setNote("Allow Nearby devices in AIO Bridge to see earbuds"); // module error 2: permission not granted
  }
}

async function pair() {
  try {
    await aio.pair(() => setNote("Tap Allow on your phone"));
    setNote(IDLE);
    void follow();
  } catch (e) {
    if (code(e) === BRIDGE_DOWN) {
      setNote("Open AIO Bridge on your phone");
      await sleep(2000);
      return pair();
    }
    denied = true;
    setNote("Not allowed. Tap to ask again");
  }
}

/** Glasses and ring come from the Even SDK; they also go to the phone app (hub.device), which can't read them. */
async function wearables() {
  const level = (st: DeviceStatus): Level | undefined =>
    st.batteryLevel !== undefined &&
    st.batteryLevel >= 0 &&
    st.batteryLevel <= 100
      ? { percent: st.batteryLevel, charging: st.isCharging ?? false }
      : undefined;
  const report = (model: string, l?: Level) =>
    l &&
    void aio
      .call("hub.device", { model, battery: l.percent, charging: l.charging })
      .catch(() => {});
  const info = await bridge.getDeviceInfo().catch(() => null);
  const glassesSn = info?.isGlasses() ? info.sn : null;
  if (info) state.glasses = level(info.status);
  if (info?.isGlasses())
    state.glassesName = `Even ${String(info.model).toUpperCase()}`;
  report("g2", state.glasses);
  // AIO Bridge forgets a level after 10 minutes and on restart; levels change slowly, so resend them.
  resend = () => {
    report("g2", state.glasses);
  };
  setInterval(resend, 5 * 60_000);
  bridge.onDeviceStatusChanged((st) => {
    const l = level(st);
    if (!l) return;
    // Other serials are the glasses' own parts (seen: two at 48/49%), not the ring: the SDK doesn't share the ring's battery.
    if (st.sn !== glassesSn) return;
    state.glasses = l;
    report("g2", l);
    void draw();
  });
  void draw();
}

function onEvent(e: EvenHubEvent) {
  const ev = e.textEvent ?? e.sysEvent;
  if (!ev) return;
  const t = ev.eventType ?? OsEventTypeList.CLICK_EVENT; // CLICK_EVENT is 0, which protobuf JSON may omit
  if (t === OsEventTypeList.DOUBLE_CLICK_EVENT)
    return void bridge.shutDownPageContainer(1); // the glasses' exit dialog
  if (t === OsEventTypeList.CLICK_EVENT && denied) {
    denied = false;
    void pair();
  }
}

async function main() {
  bridge = await waitForEvenAppBridge();
  await bridge.createStartUpPageContainer(page());
  bridge.onEvenHubEvent(onEvent);
  aio = new AioClient({
    name: "Battery Status",
    modules: ["battery"],
    store: {
      get: async (k) => (await bridge.getLocalStorage(k)) || null,
      set: async (k, v) => void (await bridge.setLocalStorage(k, v)),
    },
  });
  void draw();
  void wearables();
  if (await aio.paired()) void follow();
  else void pair();
}

main();
