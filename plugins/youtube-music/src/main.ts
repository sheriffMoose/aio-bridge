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
import {
  AioClient,
  AioRpcError,
  BRIDGE_DOWN,
  NOT_AUTHORISED,
} from "../../aio-client/aio-client";
import { coverOrBlack, coverPng } from "./cover";
import { greyPng } from "./png";
import { PIC_H, PIC_W, textPicture } from "./picture";
import { phoneHtml } from "./phone";
import { Player, type Action, type Boxes, type Lyrics } from "./player";
import { currentIndex, fmt, positionNow } from "./view";
import type { State } from "./view";

export type Aio = Pick<AioClient, "call" | "events" | "paired" | "pair">;

const LYRICS_MS = 15_000;
const CONTROL_MS = 5000;
const ART_MS = 5000;
const FAILED_MS = 3000;
const LYRICS_RETRY_MS = 5000;

// Text boxes 1–7, the cover 8, Arabic pictures 9–10. "message" has no box of its own: it shows in meta, with the rest blank.
type Box = Exclude<keyof Boxes, "message">;
const BOXES: [Box, number, number, number, number, number][] = [
  ["meta", 2, 132, 8, 428, 64],
  ["progress", 3, 132, 72, 428, 32],
  ["controls", 4, 132, 110, 428, 58], // the buttons, and the selection bar under them
  ["lyric1", 5, 16, 170, 544, 34],
  ["lyric2", 6, 16, 206, 544, 30],
  ["error", 7, 16, 248, 544, 30],
];
const COVER_ID = 8;
// Arabic title and lyric pictures, right-aligned over the meta and lyric boxes (x + w = 560).
// They sit behind the text (zOrderIndex): black while unused, so the text shows; the text box blank while used.
const PICS = [
  ["lyricPic", "lyric", 9, 272, 170],
  ["titlePic", "title", 10, 272, 8],
] as const;
const LYRIC2_BRIGHTNESS = 2; // the next lyric line, dimmer than the current one (4)

let bridge: EvenAppBridge;
let aio: Aio;
const player = new Player();
let denied = false;

const page = () =>
  new CreateStartUpPageContainer({
    containerTotalNum: BOXES.length + 2 + PICS.length,
    textObject: [
      // Gestures go to an invisible box holding one dot (as in TV Remote).
      new TextContainerProperty({
        containerID: 1,
        containerName: "capture",
        xPosition: 0,
        yPosition: 0,
        width: 0,
        height: 0,
        isEventCapture: 1,
        content: ".",
        zOrderIndex: 20,
      }),
      ...BOXES.map(
        ([name, id, x, y, w, h]) =>
          new TextContainerProperty({
            containerID: id,
            containerName: name,
            xPosition: x,
            yPosition: y,
            width: w,
            height: h,
            isEventCapture: 0,
            content: " ",
            zOrderIndex: 10 + id,
            ...(name === "lyric2" ? { textColor: LYRIC2_BRIGHTNESS } : {}),
          }),
      ),
    ],
    imageObject: [
      new ImageContainerProperty({
        containerID: COVER_ID,
        containerName: "cover",
        xPosition: 16,
        yPosition: 16,
        width: 100,
        height: 100,
        zOrderIndex: 1,
      }),
      ...PICS.map(
        ([name, , id, x, y]) =>
          new ImageContainerProperty({
            containerID: id,
            containerName: name,
            xPosition: x,
            yPosition: y,
            width: PIC_W,
            height: PIC_H,
            zOrderIndex: id - 7,
          }),
      ),
    ],
  });

/** Box texts as sent; " " stands for empty (as in SmartThings). */
const sent: Record<string, string> = {};
let sentArt: string | undefined = "";
let black: number[] | null = null;
let blackPic: number[] | null = null;
const sentPic: Record<string, string> = {}; // "" = black (as built)

/** The text each box should show now. */
function texts(): Record<Box, string> {
  const r = player.render(Date.now());
  const t = { ...r } as Record<Box, string>;
  if (r.message) t.meta = r.message;
  return t;
}

async function renderOnce() {
  const t = texts();
  for (const [name, id] of BOXES) {
    const content = t[name] || " ";
    if (content === sent[name]) continue;
    const ok = await bridge.textContainerUpgrade(
      new TextContainerUpgrade({
        containerID: id,
        containerName: name,
        content,
        ...(name === "lyric2" ? { textColor: LYRIC2_BRIGHTNESS } : {}),
      }),
    );
    if (ok) sent[name] = content;
  }
}

/** Pictures and the cover: about a second each over Bluetooth, so they never hold up the text (the clock). */
async function imagesOnce() {
  // The lyric first, as it changes most. (about a second each): the lyric first, as it changes most.
  const pics = player.pictures(Date.now());
  for (const [name, key, id] of PICS) {
    const text = pics[key];
    if (text === (sentPic[name] ?? "")) continue;
    const imageData = text
      ? await textPicture(text)
      : (blackPic ??= Array.from(
          await greyPng(new Uint8Array(PIC_W * PIC_H), PIC_W, PIC_H),
        ));
    const r = await bridge.updateImageRawData(
      new ImageRawDataUpdate({
        containerID: id,
        containerName: name,
        imageData,
      }),
    );
    if (r === ImageRawDataUpdateResult.success) sentPic[name] = text;
    else console.error(`YouTube Music: ${name} refused: ${r}`);
  }
  // The cover. Black while nothing (or a message) shows.
  const s = player.state;
  const want = player.render(Date.now()).message ? undefined : s.artId;
  if (want === sentArt) return;
  const blackPng = async () =>
    (black ??= Array.from(await greyPng(new Uint8Array(100 * 100), 100, 100)));
  const imageData =
    want === undefined
      ? await blackPng()
      : await coverOrBlack(async () => {
          const art = await aio.call<{ artId: string; png: string }>(
            "media.art",
            {},
            ART_MS,
          );
          if (art.artId !== player.state.artId) return null; // the track moved on: its state event redraws
          cover = { artId: art.artId, url: `data:image/png;base64,${art.png}` };
          renderPhone();
          return coverPng(
            Uint8Array.from(atob(art.png), (c) => c.charCodeAt(0)),
          );
        }, blackPng);
  if (!imageData) return;
  const r = await bridge.updateImageRawData(
    new ImageRawDataUpdate({
      containerID: COVER_ID,
      containerName: "cover",
      imageData,
    }),
  );
  if (r === ImageRawDataUpdateResult.success) sentArt = want;
  else console.error(`YouTube Music: cover refused: ${r}`);
}

/** One send at a time per queue; a request while busy runs once more afterwards with the latest state. */
function queue(once: () => Promise<void>) {
  let busy = false;
  let again = false;
  const run = async (): Promise<void> => {
    if (busy) return void (again = true);
    busy = true;
    try {
      do {
        again = false;
        await once();
      } while (again);
    } catch (e) {
      console.error("YouTube Music: render failed", e);
    } finally {
      busy = false;
    }
  };
  return run;
}
const renderText = queue(renderOnce);
const renderImages = queue(imagesOnce);
function render() {
  void renderText();
  void renderImages();
  renderPhone();
}

let seeking = false; // the phone page's slider is being dragged
let cover: { artId: string; url: string } | null = null; // for the phone page, in colour
let shownHtml = "";
let shownLine = -1;
/** The phone page (Even app): redrawn only when its text changes; the current lyric scrolled into view when it moves. */
function renderPhone() {
  const now = Date.now();
  const s = player.state;
  const message = player.message();
  const html = phoneHtml({
    status: message || "Connected to AIO Bridge",
    problem: !!message && message !== "Connecting…",
    state: s,
    lines: player.lines,
    source: player.source,
    cover: cover && cover.artId === s.artId ? cover.url : null,
    now,
  });
  if (html === shownHtml || seeking) return; // a redraw mid-drag would replace the slider under the finger
  const app = document.getElementById("app")!;
  // Only the lyrics card scrolls (the player stays put): keep its place across redraws, then centre a new line.
  const kept = app.querySelector(".lyrics")?.scrollTop ?? 0;
  app.innerHTML = shownHtml = html;
  const list = app.querySelector<HTMLElement>(".lyrics");
  if (!list) return void (shownLine = -1);
  list.scrollTop = kept;
  const line = player.lines
    ? currentIndex(player.lines, positionNow(s, now))
    : -1;
  const li = list.querySelector<HTMLElement>('[aria-current="true"]');
  if (line !== shownLine && li)
    list.scrollTo({
      top: li.offsetTop - (list.clientHeight - li.offsetHeight) / 2,
      behavior: "smooth",
    });
  shownLine = line;
}

function apply(s: State) {
  const before = player.state.artId;
  player.note = "";
  player.apply(s);
  if (s.available && s.artId !== before) void lyrics(s.artId);
  void render();
}

/** A failed call (timeout, bridge briefly gone) is retried once after 5 s if the track is still on; then "No lyrics". */
async function lyrics(artId: string | undefined, retry = true) {
  let r: Lyrics = { source: null, lines: [] };
  try {
    r = await aio.call<Lyrics>("media.lyrics", {}, LYRICS_MS);
  } catch {
    if (retry)
      return void setTimeout(
        () => player.state.artId === artId && void lyrics(artId, false),
        LYRICS_RETRY_MS,
      );
  }
  player.lyricsFor(artId, r);
  void render();
}

const code = (e: unknown) => (e instanceof AioRpcError ? e.code : BRIDGE_DOWN);

function note(text: string) {
  player.note = text;
  void render();
}

/** A failed media.* call; true when the caller should stop (pairing takes over). */
function fail(e: unknown): boolean {
  const c = code(e);
  if (c === NOT_AUTHORISED) {
    if (!denied) void pair(); // after a denial only a tap asks again
    return true;
  }
  if (c === BRIDGE_DOWN) note("Open AIO Bridge on your phone");
  else {
    player.note = "";
    player.failed(c);
    void render();
  }
  return false;
}

const readState = () =>
  aio.call<State>("media.state").then(apply, (e) => void fail(e));

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));

/** Reads the state, then follows `media.state` events; while access is off it re-reads every 2 s (no events then). */
async function follow() {
  for (;;) {
    if (pairing) await pairing;
    if (denied) return;
    try {
      apply(await aio.call<State>("media.state"));
      await aio.events(
        ["media.state"],
        (_, p) => apply(p as State),
        new AbortController().signal,
        (up) => (up ? void readState() : note("Open AIO Bridge on your phone")),
      );
    } catch (e) {
      if (fail(e)) continue;
      await sleep(2000);
    }
  }
}

/** The reply's state may predate the change (controls are async on the phone): `media.state` events show it. */
async function control(a: Action) {
  try {
    await aio.call<State>("media.control", { action: a }, CONTROL_MS);
  } catch (e) {
    if (code(e) === NOT_AUTHORISED) return void pair();
    player.controlFailed(a, Date.now());
    void render();
    setTimeout(render, FAILED_MS);
  }
}

/** The phone page's slider let go: the phone's state event moves the clock (AIO Bridge 1.0.8+ knows seek). */
async function seek(positionMs: number) {
  seeking = false;
  try {
    await aio.call<State>(
      "media.control",
      { action: "seek", positionMs },
      CONTROL_MS,
    );
  } catch (e) {
    if (code(e) === NOT_AUTHORISED) return void pair();
    player.controlFailed("seek", Date.now());
    setTimeout(render, FAILED_MS);
  }
  render();
}

let pairing: Promise<void> | null = null;
/** At most one pairing at a time, however many calls come back NOT_AUTHORISED. */
function pair() {
  pairing ??= (async () => {
    for (;;) {
      try {
        await aio.pair(() => note("Tap Allow on your phone"));
        note("Connecting…");
        return;
      } catch (e) {
        if (code(e) !== BRIDGE_DOWN) {
          denied = true;
          note("Not allowed. Tap to ask again");
          return;
        }
        note("Open AIO Bridge on your phone");
        await sleep(2000);
      }
    }
  })().finally(() => (pairing = null));
  return pairing;
}

let tick: ReturnType<typeof setInterval> | undefined;
function foreground(on: boolean) {
  clearInterval(tick);
  tick = undefined;
  if (!on) return;
  // Progress and lyrics move from the last known position; paused, nothing moves, so no tick work.
  // 4 times a second, so the clock turns within a quarter second of the real one; unchanged text isn't sent.
  tick = setInterval(() => player.state.playing && render(), 250);
  void readState();
}

function onEvent(e: EvenHubEvent) {
  const ev = e.textEvent ?? e.sysEvent;
  if (!ev) return;
  const t = ev.eventType ?? OsEventTypeList.CLICK_EVENT; // CLICK_EVENT is 0, which protobuf JSON may omit
  if (t === OsEventTypeList.DOUBLE_CLICK_EVENT)
    return void bridge.shutDownPageContainer(1); // the glasses' exit dialog
  if (t === OsEventTypeList.FOREGROUND_ENTER_EVENT) return foreground(true);
  if (t === OsEventTypeList.FOREGROUND_EXIT_EVENT) return foreground(false);
  if (t === OsEventTypeList.SCROLL_BOTTOM_EVENT) player.swipe(1);
  else if (t === OsEventTypeList.SCROLL_TOP_EVENT) player.swipe(-1);
  else if (t === OsEventTypeList.CLICK_EVENT) {
    if (denied) {
      denied = false;
      return void pair().then(follow);
    }
    const a = player.press();
    if (a) void control(a);
    return;
  } else return;
  void render();
}

async function main() {
  bridge = await waitForEvenAppBridge();
  player.note = "Connecting…";
  const r = await bridge.createStartUpPageContainer(page());
  if (r !== 0) console.error(`YouTube Music: start-up page refused: ${r}`);
  bridge.onEvenHubEvent(onEvent);
  // The phone page's buttons run the same actions as the glasses; its slider seeks on release.
  const phone = document.getElementById("app")!;
  phone.addEventListener("click", (e) => {
    const b = (e.target as Element).closest<HTMLElement>("[data-action]");
    if (b) void control(b.dataset.action as Action);
  });
  phone.addEventListener("pointerdown", (e) => {
    if ((e.target as Element).matches(".seek")) seeking = true;
  });
  phone.addEventListener("input", (e) => {
    const s = e.target as HTMLInputElement;
    if (!s.matches(".seek")) return;
    seeking = true;
    s.style.setProperty("--pct", `${(+s.value / +s.max) * 100}%`);
    phone.querySelector(".time")!.textContent =
      `${fmt(+s.value)} / ${fmt(+s.max)}`;
  });
  phone.addEventListener("change", (e) => {
    const s = e.target as HTMLInputElement;
    if (s.matches(".seek")) void seek(+s.value);
  });
  // Dev only (stripped from builds): ?fake plays a made-up track, since the simulator has no AIO Bridge.
  if (import.meta.env.DEV && new URLSearchParams(location.search).has("fake"))
    aio = (await import("./fake")).fakeAio();
  else
    aio = new AioClient({
      name: "YouTube Music Player",
      modules: ["media"],
      store: {
        get: async (k) => (await bridge.getLocalStorage(k)) || null,
        set: async (k, v) => void (await bridge.setLocalStorage(k, v)),
      },
    });
  if (!(await aio.paired())) void pair();
  foreground(true);
  void follow();
}

main();
