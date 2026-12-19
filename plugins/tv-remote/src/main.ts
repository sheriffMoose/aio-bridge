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
let mode: Mode = "vertical";
let sel = 0; // the selected button in buttons mode
let imageError = ""; // shown on the status line if the glasses reject an image

// Layout, 576x288: the D-pad on the left (two 200x100 strips), the TV pill, hints, buttons and status on the right.
const PILL = { borderWidth: 1, borderColor: 10, borderRadius: 20, paddingLength: 6 };
const TEXTS = {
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
  // Gestures go to a tiny blank box: a capture box whose text overflows scrolls on every swipe.
  capture: { containerID: 8, xPosition: 556, yPosition: 268, width: 20, height: 20, isEventCapture: 1 },
  // Vol − / Vol + as text pills under the D-pad, level with the status card; they brighten in volume mode.
  voldown: { containerID: 9, xPosition: 24, yPosition: 236, width: 96, height: 44, ...PILL },
  volup: { containerID: 10, xPosition: 128, yPosition: 236, width: 96, height: 44, ...PILL },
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
  padTop: { containerID: 4, xPosition: 24, yPosition: 30, width: W, height: H },
  padBottom: { containerID: 5, xPosition: 24, yPosition: 30 + H, width: W, height: H },
  hints: { containerID: 2, xPosition: 304, yPosition: 54, width: W, height: HINTS_H },
  buttons: { containerID: 6, xPosition: 304, yPosition: 126, width: W, height: H },
};

function texts() {
  const r = render(s);
  return {
    header: r.header,
    status: r.status + imageError,
    capture: " ",
    voldown: "  Vol −",
    volup: "  Vol +",
  };
}

function remotePage() {
  const t = texts();
  return {
    containerTotalNum: 9,
    textObject: Object.entries(TEXTS).map(
      ([name, p]) =>
        new TextContainerProperty({
          isEventCapture: 0,
          ...p,
          ...(name.startsWith("vol") && { textColor: volColor() }),
          containerName: name,
          content: t[name as keyof typeof t],
        }),
    ),
    imageObject: Object.entries(IMAGES).map(
      ([name, p]) => new ImageContainerProperty({ ...p, containerName: name }),
    ),
  };
}

function show() {
  const t = texts();
  for (const name of ["header", "status"] as const) {
    bridge.textContainerUpgrade(
      new TextContainerUpgrade({
        containerID: TEXTS[name].containerID,
        containerName: name,
        content: t[name],
      }),
    );
  }
  for (const name of ["voldown", "volup"] as const)
    bridge.textContainerUpgrade(
      new TextContainerUpgrade({
        containerID: TEXTS[name].containerID,
        containerName: name,
        content: t[name],
        textColor: volColor(),
      }),
    );
}

const volColor = () => (mode === "volume" ? 4 : 1);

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

async function drain() {
  drawing = true;
  await new Promise((r) => setTimeout(r, 100)); // the containers must be registered first
  try {
    while (dirty.size) {
      const part = [...dirty][0];
      dirty.delete(part);
      if (part === "pad") {
        const [top, bottom] = await dpad(null, mode); // no per-press flash: image uploads over Bluetooth slowed every press
        await send("padTop", top);
        await send("padBottom", bottom);
      } else if (part === "hints") await send("hints", await hintsImage(hints(mode)));
      else await send("buttons", await buttons(null, mode, sel));
    }
  } finally {
    drawing = false;
  }
}

/** Writes a one-off message on the status line. */
function status(content: string) {
  bridge.textContainerUpgrade(
    new TextContainerUpgrade({ containerID: TEXTS.status.containerID, containerName: "status", content }),
  );
}

/** Sets or clears the error; polls the bridge while an error shows, so it clears on its own. */
function setError(error: string | null) {
  s.error = error;
  if (error && !poll) poll = setInterval(refresh, 3000);
  if (!error && poll) poll = void clearInterval(poll);
  show();
}

async function refresh() {
  const st = await tvStatus();
  if (st) s.tvName = st.name;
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
      return disconnect().then((ok) => status(ok ? "Disconnected – any key reconnects" : ERRORS.bridge_down));
    return press(a.key);
  }
  if ("mode" in a) {
    mode = a.mode;
    show();
    return redraw("pad", "buttons", "hints");
  }
  sel = a.select;
  redraw("buttons");
}

async function main() {
  bridge = await waitForEvenAppBridge();
  await bridge.createStartUpPageContainer(new CreateStartUpPageContainer(remotePage()));
  redraw("pad", "buttons", "hints");
  bridge.onEvenHubEvent(onRemote);
  await refresh();
}

main();
