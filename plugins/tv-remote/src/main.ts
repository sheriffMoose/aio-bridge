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
import { AioClient, AioRpcError } from "../../aio-client/aio-client";
import { buttons, dpad, H, top, W } from "./art";
import { deviceReport, problem, tvAction, type Problem, type TvStatus } from "./bridge";
import { KeyClient } from "./client";
import { imageCache } from "./sync";
import { act, type Gesture, type Mode } from "./keymap";
import { ERRORS, hints, render, type ScreenState } from "./screen";
import { phoneHtml, type PairView } from "./phone";

let aio: AioClient;
let client: KeyClient;
const s: ScreenState = { tvName: null, last: null, error: null };
let bridge: EvenAppBridge;
let mode: Mode = "horizontal";
let sel = 0; // the selected button in buttons mode
let imageError = ""; // shown on the status line if the glasses reject an image
let connection = ""; // the TV name and dot last drawn in the top image

// Layout, 576x288: the D-pad on the left (two 200x100 strips), the TV pill, hints, buttons and status on the right.
const TEXTS = {
  // Gestures go to a box holding one black dot: a capture box with real text scrolls it; a blank one is dropped. IDs stay 1–6 (ones above the count were ignored).
  capture: {
    containerID: 1,
    xPosition: 0,
    yPosition: 0,
    width: 0,
    height: 0,
    textColor: 0,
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
  padTop: {
    containerID: 4,
    xPosition: 24,
    yPosition: 44, // (288 − 200) / 2: centred vertically
    width: W,
    height: H,
  },
  padBottom: { containerID: 5, xPosition: 24, yPosition: 44 + H, width: W, height: H },
  top: { containerID: 2, xPosition: 304, yPosition: 4, width: W, height: H }, // Power · Connection · Disconnect + hints
  buttons: { containerID: 6, xPosition: 304, yPosition: 110, width: W, height: H },
};

function texts() {
  const r = render(s);
  return {
    capture: ".",
    status: r.status + imageError,
  };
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

/** The page the Even app shows on the phone; redrawn whenever the glasses' status changes. */
let shownPage = "";
function showPhone() {
  const html = phoneHtml(s, pairView);
  if (html === shownPage) return;
  shownPage = html;
  const app = document.getElementById("app")!;
  const typed = [...app.querySelectorAll("input")].map((i) => [i.id, i.value] as const); // a redraw keeps what was typed
  app.innerHTML = html;
  for (const [id, v] of typed) {
    const i = document.getElementById(id) as HTMLInputElement | null;
    if (i) i.value = v;
  }
}

// Pairing from the phone page (AIO Bridge 1.0.1+: tv.find, tv.pair, tv.code, tv.forget; 1.0.4+: switching paired TVs).
const pairView: PairView = { supported: true, tvs: null, pending: null, busy: null, error: null };
let searched = false;
const METHOD_NOT_FOUND = -32601;
const errCode = (e: unknown) => (e instanceof AioRpcError ? e.code : null);

async function pairCall<T>(busy: string, method: string, params: object, ms: number): Promise<T> {
  pairView.busy = busy;
  pairView.error = null;
  showPhone();
  try {
    return await aio.call<T>(method, params, ms);
  } finally {
    pairView.busy = null;
    showPhone();
  }
}

async function findTvs() {
  searched = true;
  pairView.tvs = null;
  pairView.pending = null;
  try {
    pairView.tvs = (await pairCall<{ tvs: { name: string; host: string }[] }>("", "tv.find", {}, 9000)).tvs;
  } catch (e) {
    if (errCode(e) === METHOD_NOT_FOUND)
      pairView.supported = false; // an older AIO Bridge: pair there instead
    else pairView.tvs = [];
  }
  showPhone();
}

async function pickTv(host: string, name: string) {
  try {
    await pairCall(`Asking ${name} for a code…`, "tv.pair", { host, name }, 20000);
    pairView.pending = { host, name };
  } catch {
    pairView.error = `Couldn't reach ${name}. Check it's on and on the same Wi-Fi, then try again.`;
  }
  showPhone();
}

async function sendCode(code: string) {
  if (!code.trim()) return;
  try {
    await pairCall("Pairing…", "tv.code", { code }, 20000);
    pairView.pending = null;
    apply(await aio.call<TvStatus>("tv.status"));
  } catch (e) {
    if (errCode(e) === 4) pairView.error = "That code doesn't match. Check the TV and type it again.";
    else {
      pairView.pending = null;
      pairView.error = "Pairing didn't finish. Pick the TV again to get a new code.";
    }
  }
  showPhone();
}

/** Switches the remote to another paired TV: no code, the TV already knows this phone. */
async function useTv(host: string, name: string) {
  try {
    await pairCall(`Connecting to ${name}…`, "tv.connect", { host }, 5000);
  } catch {
    pairView.error = `Couldn't switch to ${name}. Pair it again.`;
  }
  apply(await aio.call<TvStatus>("tv.status").catch(() => ({ paired: false, connected: false, name: null })));
}

async function forgetTv(host?: string) {
  await aio.call("tv.forget", host ? { host } : {}).catch(() => {});
  searched = false;
  apply(await aio.call<TvStatus>("tv.status").catch(() => ({ paired: false, connected: false, name: null })));
}

function onPage(e: Event) {
  const el = (e.target as HTMLElement).closest<HTMLElement>("[data-act]");
  if (!el || (e.type === "click" && el.tagName === "FORM")) return;
  e.preventDefault();
  const value = (id: string) => (document.getElementById(id) as HTMLInputElement | null)?.value.trim() ?? "";
  switch (el.dataset.act) {
    case "find":
      return void findTvs();
    case "pick":
      return void pickTv(el.dataset.host!, el.dataset.name!);
    case "ip":
      return void (value("ip") && pickTv(value("ip"), value("ip")));
    case "code":
      return void sendCode(value("code"));
    case "cancel":
      pairView.pending = null;
      return showPhone();
    case "use":
      return void useTv(el.dataset.host!, el.dataset.name!);
    case "forget":
      return void forgetTv(el.dataset.host);
  }
}

const sent: Record<string, string> = {};
function show() {
  showPhone();
  const t = texts();
  if (render(s).header !== connection) redraw("top"); // the TV name and dot are drawn in the top image
  if (sent.status === t.status) return; // only text that changed goes over Bluetooth
  sent.status = t.status;
  bridge.textContainerUpgrade(
    new TextContainerUpgrade({
      containerID: TEXTS.status.containerID,
      containerName: "status",
      content: t.status,
    }),
  );
}

// One image send at a time (parallel sends lock the bridge); only redraw the parts that changed.
const dirty = new Set<"pad" | "buttons" | "top">();
let drawing = false;
function redraw(...parts: ("pad" | "buttons" | "top")[]) {
  parts.forEach((p) => dirty.add(p));
  if (!drawing) void drain();
}

async function send(name: keyof typeof IMAGES, imageData: number[]): Promise<boolean> {
  const res = await bridge.updateImageRawData(
    new ImageRawDataUpdate({ containerID: IMAGES[name].containerID, containerName: name, imageData }),
  );
  const err = ImageRawDataUpdateResult.isSuccess(res) ? "" : `  · img ${res}`;
  if (err !== imageError) {
    imageError = err;
    show();
  }
  return !err;
}

// The glasses keep the last picture sent, so a container is only re-sent when its picture changes.
const pngs = new Map<string, Promise<number[] | [number[], number[]]>>();
const cached = <T extends number[] | [number[], number[]]>(id: string, draw: () => Promise<T>) => {
  if (!pngs.has(id)) pngs.set(id, draw());
  return pngs.get(id) as Promise<T>;
};
const sendIfChanged = imageCache((name, data) => send(name as keyof typeof IMAGES, data));

async function drain() {
  drawing = true;
  await new Promise((r) => setTimeout(r, 100)); // the containers must be registered first
  const retries: Record<string, number> = {};
  try {
    while (dirty.size) {
      const part = [...dirty][0];
      dirty.delete(part);
      let ok: boolean;
      if (part === "pad") {
        const m = mode === "vertical" || mode === "horizontal" ? mode : "volume"; // volume and buttons draw the same pad
        const strips = () => cached(`pad-${m}`, () => dpad(null, m));
        ok = await sendIfChanged("padTop", `pad-${m}`, async () => (await strips())[0]);
        ok = (await sendIfChanged("padBottom", `pad-${m}`, async () => (await strips())[1])) && ok;
      } else if (part === "top") {
        connection = render(s).header;
        const ring = mode === "buttons" && sel < 3 ? sel : -1;
        const id = `${mode}-${ring}-${connection}`;
        ok = await sendIfChanged("top", id, () => cached(id, () => top(mode, ring, connection, hints(mode))));
      } else {
        const ring = mode === "buttons" && sel >= 3 ? sel : -1;
        const id = `${mode === "buttons" ? "buttons" : mode === "volume" ? "volume" : "nav"}-${ring}`;
        ok = await sendIfChanged("buttons", id, () => cached(id, () => buttons(mode, ring)));
      }
      // A failed upload would leave the old mode's picture up: try that part again, twice at most.
      if (!ok && (retries[part] = (retries[part] ?? 0) + 1) <= 2) dirty.add(part);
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

/** Shows a TV status from `tv.status` or a `tv.state` event. */
function apply(st: TvStatus) {
  s.tvName = st.name;
  pairView.paired = st.tvs ?? null;
  // Look for TVs as soon as the page knows there's none paired, or, when it can switch TVs, once on opening.
  if ((!st.paired || st.tvs) && !searched) void findTvs();
  setError(!st.paired ? ERRORS.not_paired : !st.connected && !s.disconnected ? ERRORS.tv_unreachable : null);
}

/** Shows a failed call; a refused token starts pairing (or, after a denial, waits for a key press). */
function fail(p: Problem) {
  if (p === "unauthorised") return void pair();
  if (p === "unknown_key") return show();
  setError(ERRORS[p]);
}

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
let denied = false; // the user tapped Deny (or didn't answer): ask again only when they press something
let pairing: Promise<void> | null = null;
let live: AbortController | null = null;

/** Asks the phone for the TV ("Tap Allow on your phone"), then starts following the TV. */
function pair() {
  if (denied) return setError(ERRORS.denied);
  if (pairing) return; // one Allow prompt at a time
  live?.abort();
  pairing = aio
    .pair(() => setError(ERRORS.allow))
    .then(
      () => {
        pairing = null;
        void follow();
      },
      async (e) => {
        if (problem(e) === "bridge_down") {
          setError(ERRORS.bridge_down);
          await sleep(2000);
          pairing = null;
          return pair();
        }
        pairing = null;
        denied = true;
        setError(ERRORS.denied);
      },
    );
}

/** Reads the TV status, then follows `tv.state` events until stopped; recovers from the bridge going away. */
async function follow() {
  live?.abort();
  const ctl = (live = new AbortController());
  while (!ctl.signal.aborted) {
    try {
      apply(await aio.call<TvStatus>("tv.status"));
      await aio.events(
        ["tv.state"],
        (_, p) => apply(p as TvStatus),
        ctl.signal,
        (up) =>
          up ? void aio.call<TvStatus>("tv.status").then(apply, () => {}) : setError(ERRORS.bridge_down),
      );
    } catch (e) {
      const p = problem(e);
      if (p === "unauthorised") return pair();
      fail(p);
      await sleep(2000);
    }
  }
}

async function press(key: string) {
  if (denied || !(await aio.paired())) {
    denied = false; // a key press after a denial asks again
    return pair();
  }
  s.disconnected = false; // any key reconnects
  const r = await client.send(key);
  s.last = { key, ok: r === "ok" };
  if (r === "ok") setError(null);
  else fail(r);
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
  if ("exit" in a) return void bridge.shutDownPageContainer(1); // the glasses' exit dialog (Even Hub rule)
  if ("key" in a) {
    if (a.key === "connect" || a.key === "disconnect")
      void tvAction((m) => aio.call(m), a.key).then((r) => {
        if (r !== "ok") return fail(r);
        s.disconnected = a.key === "disconnect";
        show(); // the tv.state event brings the new connection state
      });
    else void press(a.key);
  }
  if ("mode" in a && a.mode) {
    mode = a.mode;
    show();
    return redraw("pad", "buttons", "top");
  }
  if ("select" in a) {
    sel = a.select;
    redraw("buttons", "top");
  }
}

async function main() {
  bridge = await waitForEvenAppBridge();
  await bridge.createStartUpPageContainer(new CreateStartUpPageContainer(remotePage()));
  showPhone();
  const app = document.getElementById("app")!;
  app.addEventListener("click", onPage);
  app.addEventListener("submit", onPage);
  redraw("pad", "buttons", "top");
  bridge.onEvenHubEvent(onRemote);
  aio = new AioClient({
    name: "TV Remote",
    modules: ["tv"],
    store: {
      get: async (k) => (await bridge.getLocalStorage(k)) || null,
      set: async (k, v) => void (await bridge.setLocalStorage(k, v)),
    },
  });
  client = new KeyClient((m, p) => aio.call(m, p));
  // The phone app shows the glasses' battery; only glasses apps can read it (the Even app owns that link).
  const report = (st?: Parameters<typeof deviceReport>[0]) => {
    const r = deviceReport(st);
    if (r) void aio.call("hub.device", r).catch(() => {});
  };
  void bridge.getDeviceInfo().then(
    (d) => {
      if (!d?.isGlasses()) return;
      report(d.status);
      bridge.onDeviceStatusChanged((st) => st.sn === d.sn && report(st)); // a ring has its own sn
    },
    () => {},
  );
  // Events, not polling: the bridge tells the plugin when the TV connects or drops.
  if (await aio.paired()) void follow();
  else pair();
}

main();
