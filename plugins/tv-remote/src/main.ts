import {
  CreateStartUpPageContainer,
  TextContainerProperty,
  TextContainerUpgrade,
  EventSourceType,
  OsEventTypeList,
  waitForEvenAppBridge,
  type EvenHubEvent,
} from "@evenrealities/even_hub_sdk";
import { health } from "./bridge";

// Spike instrumentation (Task 3): shows bridge reachability and the last raw gestures. Replaced in Task 8.
const NAME = "main";
const events: string[] = [];
let bridgeLine = "Bridge: checking…";

function describe(e: EvenHubEvent): string | null {
  const ev = e.sysEvent ?? e.textEvent ?? e.listEvent;
  if (e.menuItemClickEvent) return `menu item ${e.menuItemClickEvent.itemID}`;
  if (!ev) return null;
  // CLICK_EVENT is 0, which protobuf JSON may omit, so a missing type means a tap.
  const type = OsEventTypeList[ev.eventType ?? OsEventTypeList.CLICK_EVENT];
  const src = e.sysEvent?.eventSource;
  const where = e.sysEvent ? "sys" : e.textEvent ? "text" : "list";
  return `${type} ${where} src=${src === undefined ? "-" : EventSourceType[src]}`;
}

async function main() {
  const bridge = await waitForEvenAppBridge();
  const text = () => [bridgeLine, "", ...events].join("\n");
  await bridge.createStartUpPageContainer(
    new CreateStartUpPageContainer({
      containerTotalNum: 1,
      textObject: [
        new TextContainerProperty({
          xPosition: 0,
          yPosition: 0,
          width: 576,
          height: 288,
          containerID: 1,
          containerName: NAME,
          content: text(),
          isEventCapture: 1,
        }),
      ],
    }),
  );
  const show = () =>
    bridge.textContainerUpgrade(
      new TextContainerUpgrade({ containerID: 1, containerName: NAME, content: text() }),
    );

  bridge.onEvenHubEvent((e) => {
    const line = describe(e);
    if (!line) return;
    events.unshift(line);
    events.length = Math.min(events.length, 5);
    show();
  });

  const h = await health();
  bridgeLine = h ? `Bridge: OK (${h.modules.join(", ") || "no modules"})` : "Bridge: not reachable";
  show();
}

main();
