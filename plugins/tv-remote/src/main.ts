import {
  CreateStartUpPageContainer,
  ImageContainerProperty,
  ImageRawDataUpdate,
  ImageRawDataUpdateResult,
  ListContainerProperty,
  ListItemContainerProperty,
  OsEventTypeList,
  RebuildPageContainer,
  TextContainerProperty,
  TextContainerUpgrade,
  waitForEvenAppBridge,
  type EvenAppBridge,
  type EvenHubEvent,
} from "@evenrealities/even_hub_sdk";
import { buttons, dpad, H, W } from "./art";
import { disconnect, tvStatus } from "./bridge";
import { KeyClient } from "./client";
import { act, MENU, type Gesture, type Mode } from "./keymap";
import { ERRORS, hints, render, type ScreenState } from "./screen";

const client = new KeyClient();
const s: ScreenState = { tvName: null, last: null, error: null };
let bridge: EvenAppBridge;
let inMenu = false;
let poll: ReturnType<typeof setInterval> | undefined;
let lit: string | null = null;
let mode: Mode = "vertical";
let sel = 0; // the selected button in buttons mode
let pendingTap: ReturnType<typeof setTimeout> | undefined; // a tap waits to see if a hold follows (tap+hold)
let pendingBack: ReturnType<typeof setTimeout> | undefined; // a double tap waits to see if a second one opens the menu
let imageError = ""; // shown on the status line if the glasses reject an image

// Layout, 576x288: the D-pad on the left (two 200x100 strips), the TV pill, hints, buttons and status on the right.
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
  hints: {
    containerID: 2,
    xPosition: 248,
    yPosition: 54,
    width: 312,
    height: 64,
    textColor: 3,
    isEventCapture: 1,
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
  padTop: { containerID: 4, xPosition: 24, yPosition: 44, width: W, height: H },
  padBottom: { containerID: 5, xPosition: 24, yPosition: 44 + H, width: W, height: H },
  buttons: { containerID: 6, xPosition: 304, yPosition: 126, width: W, height: H },
};

function texts() {
  const r = render(s);
  return { header: r.header, hints: hints(mode), status: r.status + imageError };
}

function remotePage() {
  const t = texts();
  return {
    containerTotalNum: 6,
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

function show() {
  if (inMenu) return;
  const t = texts();
  for (const name of ["header", "hints", "status"] as const) {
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
const dirty = new Set<"pad" | "buttons">();
let drawing = false;
function redraw(...parts: ("pad" | "buttons")[]) {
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
    while (dirty.size && !inMenu) {
      const part = [...dirty][0];
      dirty.delete(part);
      if (part === "pad") {
        const [top, bottom] = await dpad(lit, mode);
        await send("padTop", top);
        await send("padBottom", bottom);
      } else await send("buttons", await buttons(lit, mode, sel));
    }
  } finally {
    drawing = false;
  }
}

function light(key: string | null) {
  const onPad = (k: string | null) =>
    k === "up" || k === "down" || k === "left" || k === "right" || k === "ok";
  const parts = new Set<"pad" | "buttons">();
  for (const k of [lit, key]) {
    if (k && onPad(k)) parts.add("pad");
    if (k && (!onPad(k) || k === "ok")) parts.add("buttons"); // OK is on both the D-pad and the volume row
  }
  lit = key;
  redraw(...parts);
}

function openMenu() {
  inMenu = true;
  return bridge.rebuildPageContainer(
    new RebuildPageContainer({
      containerTotalNum: 1,
      listObject: [
        new ListContainerProperty({
          xPosition: 0,
          yPosition: 0,
          width: 576,
          height: 288,
          containerID: 7,
          containerName: "menu",
          isEventCapture: 1,
          itemContainer: new ListItemContainerProperty({
            itemCount: MENU.length,
            itemWidth: 560,
            isItemSelectBorderEn: 1,
            itemName: [...MENU],
          }),
        }),
      ],
    }),
  );
}

async function closeMenu() {
  inMenu = false;
  await bridge.rebuildPageContainer(new RebuildPageContainer(remotePage()));
  redraw("pad", "buttons");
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
  light(key);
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

async function onMenu(e: EvenHubEvent) {
  const g = gesture((e.listEvent ?? e.sysEvent)?.eventType);
  if (g === "double") return closeMenu();
  if (g !== "tap") return; // swipes move the list highlight natively
  const item = MENU[e.listEvent?.currentSelectItemIndex ?? 0];
  if (item === "Exit") return bridge.shutDownPageContainer(0);
  await closeMenu();
  const ok = await disconnect();
  status(ok ? "Disconnected – any key reconnects" : ERRORS.bridge_down);
}

function onRemote(e: EvenHubEvent) {
  const ev = e.textEvent ?? e.sysEvent;
  if (!ev) return;
  const g = gesture(ev.eventType);
  if (!g) return;
  if (g === "double" || (g === "tap" && pendingBack)) {
    pendingTap = void clearTimeout(pendingTap);
    return doubleTap(); // 3 quick taps arrive as double+tap or double+double
  }
  if (g === "tap") {
    pendingTap = setTimeout(() => {
      pendingTap = undefined;
      run("tap");
    }, 400);
    return;
  }
  if (g === "long" && pendingTap) {
    pendingTap = void clearTimeout(pendingTap);
    return run("taphold");
  }
  return run(g);
}

function run(g: Gesture) {
  const a = act(g, mode, sel);
  if (!a) return;
  if ("key" in a) return press(a.key);
  if ("mode" in a) {
    mode = a.mode;
    show();
    return redraw("pad", "buttons");
  }
  sel = a.select;
  redraw("buttons");
}

/** Double tap = Back, unless more taps follow within 500 ms: three quick taps open the menu. */
function doubleTap() {
  if (!pendingBack) {
    pendingBack = setTimeout(() => {
      pendingBack = undefined;
      void press("back");
    }, 500);
    return;
  }
  clearTimeout(pendingBack);
  pendingBack = undefined;
  status("Opening menu…");
  return openMenu().then((ok) => {
    if (ok) return;
    inMenu = false; // the glasses refused the menu page: stay on the remote and say so
    status("Menu failed");
  });
}

async function main() {
  bridge = await waitForEvenAppBridge();
  await bridge.createStartUpPageContainer(new CreateStartUpPageContainer(remotePage()));
  redraw("pad", "buttons");
  bridge.onEvenHubEvent((e) => (inMenu ? onMenu(e) : onRemote(e)));
  await refresh();
}

main();
