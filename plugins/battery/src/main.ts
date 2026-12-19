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
import { gaugeRow, H, nameRow, NAMES_H, W } from "./draw";
import { gauges, type Gadget, type Level } from "./gauges";

let bridge: EvenAppBridge;
let aio: AioClient;
const state: {
  phone?: Level;
  glasses?: Level;
  ring?: Level;
  devices: Gadget[];
} = { devices: [] };
// The line under the gauges: what to do. Never blank: the glasses ignore an empty text update, so the old note would stay.
const IDLE = "Double tap to exit";
let note = "";
let denied = false;

// 576x288: four gauges across the middle (two 200 px halves), names under them, one line of help at the bottom.
const X = (576 - 2 * W) / 2;
const GY = 70;
const IMAGES = {
  gaugesL: { containerID: 3, xPosition: X, yPosition: GY, width: W, height: H },
  gaugesR: {
    containerID: 4,
    xPosition: X + W,
    yPosition: GY,
    width: W,
    height: H,
  },
  namesL: {
    containerID: 5,
    xPosition: X,
    yPosition: GY + H + 4,
    width: W,
    height: NAMES_H,
  },
  namesR: {
    containerID: 6,
    xPosition: X + W,
    yPosition: GY + H + 4,
    width: W,
    height: NAMES_H,
  },
};
// Gestures go to a box holding one dot (a blank capture box is dropped); the note sits at the bottom.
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
  const list = gauges(state);
  const key = JSON.stringify(list);
  if (key === drawn || drawing) return;
  drawing = true;
  drawn = key;
  const [gl, gr] = await gaugeRow(list);
  const [nl, nr] = await nameRow(list);
  for (const [name, imageData] of [
    ["gaugesL", gl],
    ["gaugesR", gr],
    ["namesL", nl],
    ["namesR", nr],
  ] as const)
    await bridge.updateImageRawData(
      new ImageRawDataUpdate({
        containerID: IMAGES[name].containerID,
        containerName: name,
        imageData,
      }),
    );
  drawing = false;
  if (JSON.stringify(gauges(state)) !== drawn) void draw();
}

let shownNote = IDLE;
function setNote(text: string) {
  note = text;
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
  for (;;) {
    try {
      state.phone = await aio.call<Level>("battery.level");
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
    setNote("Allow Nearby devices in AIO Battery to see earbuds"); // module error 2: permission not granted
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
  report("g2", state.glasses);
  // AIO Bridge forgets a level after 10 minutes and on restart; levels change slowly, so resend them.
  resend = () => {
    report("g2", state.glasses);
    report("ring1", state.ring);
  };
  setInterval(resend, 5 * 60_000);
  bridge.onDeviceStatusChanged((st) => {
    const l = level(st);
    if (!l) return;
    // shortcut: the Even app pairs only glasses and ring, so another serial is taken as the ring; check the model if the SDK adds it to status.
    if (st.sn === glassesSn) state.glasses = l;
    else state.ring = l;
    report(st.sn === glassesSn ? "g2" : "ring1", l);
    void draw();
  });
  void draw();
}

// shortcut: one-off check for any ring data the Even app passes to plugins; delete once answered.
async function probe() {
  const lines: string[] = [];
  const seen = new Set<string>();
  bridge.onDeviceStatusChanged((st) =>
    seen.add(`${st.sn.slice(-4)}=${st.batteryLevel}`),
  );
  for (const [m, p] of [
    ["getDeviceInfo", { model: "ring1" }],
    ["getRingInfo", undefined],
    ["getDevicesInfo", undefined],
    ["getGlassesInfo", undefined],
  ] as const) {
    const r = await bridge.callEvenApp(m, p).then(
      (v) => JSON.stringify(v)?.slice(0, 40) ?? "undefined",
      (e) => `err ${String(e).slice(0, 25)}`,
    );
    lines.push(`${m}: ${r}`);
  }
  // The note holds one line: show each result in turn.
  for (let i = 0; ; i++) {
    const all = [...lines, `status: ${[...seen].join(" ") || "none yet"}`];
    setNote(`${(i % all.length) + 1}/${all.length} ${all[i % all.length]}`);
    await new Promise((r) => setTimeout(r, 4000));
  }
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
  if (location.hash === "#probe") return void probe();
  if (await aio.paired()) void follow();
  else void pair();
}

main();
