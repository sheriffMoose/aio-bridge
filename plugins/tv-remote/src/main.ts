import {
  CreateStartUpPageContainer,
  ImageContainerProperty,
  ImageRawDataUpdate,
  ImageRawDataUpdateResult,
  OsEventTypeList,
  TextContainerProperty,
  TextContainerUpgrade,
  waitForEvenAppBridge,
  type EvenAppBridge,
  type EvenHubEvent,
} from "@evenrealities/even_hub_sdk";
import { buttons, dpad, H, hintsImage, HINTS_H, W } from "./art";
import { disconnect, tvStatus } from "./bridge";
import { KeyClient } from "./client";
import { act, type Gesture, type Mode } from "./keymap";
import { ERRORS, hints, render, type ScreenState } from "./screen";

const client = new KeyClient();
const s: ScreenState = { tvName: null, last: null, error: null };
let bridge: EvenAppBridge;
let poll: ReturnType<typeof setInterval> | undefined;
let mode: Mode = "horizontal";
let sel = 0; // the selected button in buttons mode
let imageError = ""; // shown on the status line if the glasses reject an image

// Layout, 576x288: the D-pad on the left (two 200x100 strips), the TV pill, hints, buttons and status on the right.
const TEXTS = {
  // Gestures go to a box holding one black dot: a capture box with real text scrolls it; a blank one is dropped. IDs stay 1–8 (higher ones were ignored).
  capture: {
    containerID: 7,
    xPosition: 0,
    yPosition: 0,
    width: 0,
    height: 0,
    textColor: 0,
    isEventCapture: 1,
  },
  // App on screen and volume, top left, level with the header.
  info: {
    containerID: 8,
    xPosition: 24,
    yPosition: 8,
    width: 200,
    height: 40,
    borderWidth: 1,
    borderColor: 6,
    borderRadius: 20,
    paddingLength: 6,
  },
  header: {
    containerID: 1,
    xPosition: 248,
    yPosition: 8,
    width: 312,
    height: 40,
    borderWidth: 1,
    borderColor: 10,
    borderRadius: 20,
    paddingLength: 6,
  },
  status: {
    containerID: 3,
    xPosition: 248,
    yPosition: 236,
    width: 312,
    height: 44,
    borderWidth: 1,
    borderColor: 6,
    borderRadius: 10,
    paddingLength: 6,
  },
};
const IMAGES = {
  padTop: {
    containerID: 4,
    xPosition: 24,
    yPosition: 80, // bottom lines up with the status card (280)
    width: W,
    height: H,
  },
  padBottom: { containerID: 5, xPosition: 24, yPosition: 80 + H, width: W, height: H },
  hints: { containerID: 2, xPosition: 304, yPosition: 54, width: W, height: HINTS_H },
  buttons: { containerID: 6, xPosition: 304, yPosition: 126, width: W, height: H },
};

function texts() {
  const r = render(s);
  return {
    capture: ".",
    header: r.header,
    status: r.status + imageError,
    info: r.info,
  };
}

function remotePage() {
  const t = texts();
  return {
    containerTotalNum: 8,
    textObject: Object.entries(TEXTS).map(
      ([name, p]) =>
        new TextContainerProperty({
          isEventCapture: 0,
          ...p,
          containerName: name,
          content: t[name as keyof typeof t],
        }),
    ),
    imageObject: Object.entries(IMAGES).map(
      ([name, p]) => new ImageContainerProperty({ ...p, containerName: name }),
    ),
  };
}

const sent: Record<string, string> = {};
function show() {
  const t = texts();
  for (const name of ["header", "status", "info"] as const) {
    if (sent[name] === t[name]) continue; // only text that changed goes over Bluetooth
    sent[name] = t[name];
    bridge.textContainerUpgrade(
      new TextContainerUpgrade({
        containerID: TEXTS[name].containerID,
        containerName: name,
        content: t[name],
      }),
    );
  }
}

// One image send at a time (parallel sends lock the bridge); only redraw the parts that changed.
const dirty = new Set<"pad" | "buttons" | "hints">();
let drawing = false;
function redraw(...parts: ("pad" | "buttons" | "hints")[]) {
  parts.forEach((p) => dirty.add(p));
  if (!drawing) void drain();
}

async function send(name: keyof typeof IMAGES, imageData: number[]) {
  const res = await bridge.updateImageRawData(
    new ImageRawDataUpdate({ containerID: IMAGES[name].containerID, containerName: name, imageData }),
  );
  const err = ImageRawDataUpdateResult.isSuccess(res) ? "" : `  · img ${res}`;
  if (err !== imageError) {
    imageError = err;
    show();
  }
}

// The glasses keep the last picture sent, so a container is only re-sent when its picture changes.
const shown: Record<string, string> = {};
const pngs = new Map<string, Promise<number[] | [number[], number[]]>>();
const cached = <T extends number[] | [number[], number[]]>(id: string, draw: () => Promise<T>) => {
  if (!pngs.has(id)) pngs.set(id, draw());
  return pngs.get(id) as Promise<T>;
};
async function sendIfChanged(name: keyof typeof IMAGES, id: string, data: () => Promise<number[]>) {
  if (shown[name] === id) return;
  await send(name, await data());
  shown[name] = id;
}

async function drain() {
  drawing = true;
  await new Promise((r) => setTimeout(r, 100)); // the containers must be registered first
  try {
    while (dirty.size) {
      const part = [...dirty][0];
      dirty.delete(part);
      if (part === "pad") {
        const m = mode === "vertical" || mode === "horizontal" ? mode : "volume"; // volume and buttons draw the same pad
        const strips = () => cached(`pad-${m}`, () => dpad(null, m));
        await sendIfChanged("padTop", `pad-${m}`, async () => (await strips())[0]);
        await sendIfChanged("padBottom", `pad-${m}`, async () => (await strips())[1]);
      } else if (part === "hints") {
        await sendIfChanged("hints", mode, () => cached(`hints-${mode}`, () => hintsImage(hints(mode))));
      } else {
        const id = mode === "buttons" ? `buttons-${sel}` : mode === "volume" ? "volume" : "nav";
        await sendIfChanged("buttons", id, () => cached(id, () => buttons(null, mode, sel)));
      }
    }
  } finally {
    drawing = false;
  }
}

/** Writes a one-off message on the status line. */
function status(content: string) {
  sent.status = content; // keep the cache in step so the next real status is sent
  bridge.textContainerUpgrade(
    new TextContainerUpgrade({ containerID: TEXTS.status.containerID, containerName: "status", content }),
  );
}

/** Sets or clears the error. */
function setError(error: string | null) {
  s.error = error;
  show();
}

async function refresh() {
  const st = await tvStatus();
  if (st) Object.assign(s, { tvName: st.name, app: st.app, volume: st.volume, muted: st.muted });
  setError(
    !st ? ERRORS.bridge_down : !st.paired ? ERRORS.not_paired : !st.connected ? ERRORS.tv_unreachable : null,
  );
}

async function press(key: string) {
  const r = await client.send(key);
  s.last = { key, ok: r === "ok" };
  if (r === "ok") setError(null);
  else if (r === "unknown_key") show();
  else setError(ERRORS[r]);
}

function gesture(type: OsEventTypeList | undefined): Gesture | null {
  // CLICK_EVENT is 0, which protobuf JSON may omit
  switch (type ?? OsEventTypeList.CLICK_EVENT) {
    case OsEventTypeList.CLICK_EVENT:
      return "tap";
    case OsEventTypeList.DOUBLE_CLICK_EVENT:
      return "double";
    case OsEventTypeList.SCROLL_TOP_EVENT:
      return "up";
    case OsEventTypeList.SCROLL_BOTTOM_EVENT:
      return "down";
    case OsEventTypeList.LONG_PRESS_EVENT:
      return "long";
    default:
      return null;
  }
}

function onRemote(e: EvenHubEvent) {
  const ev = e.textEvent ?? e.sysEvent;
  if (!ev) return;
  const g = gesture(ev.eventType);
  if (!g) return;
  return run(g);
}

function run(g: Gesture) {
  const a = act(g, mode, sel);
  if (!a) return;
  if ("key" in a) {
    if (a.key === "disconnect")
      void disconnect().then((ok) => status(ok ? "Disconnected – any key reconnects" : ERRORS.bridge_down));
    else void press(a.key);
  }
  if ("mode" in a && a.mode) {
    mode = a.mode;
    show();
    return redraw("pad", "buttons", "hints");
  }
  if ("select" in a) {
    sel = a.select;
    redraw("buttons");
  }
}

async function main() {
  bridge = await waitForEvenAppBridge();
  await bridge.createStartUpPageContainer(new CreateStartUpPageContainer(remotePage()));
  redraw("pad", "buttons", "hints");
  bridge.onEvenHubEvent(onRemote);
  await refresh();
  // The TV reports volume and the app on screen; poll the bridge (local, cheap) to keep the header current.
  poll = setInterval(refresh, 2000);
}

main();
