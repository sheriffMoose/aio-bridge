import { problem, type Call, type Problem } from "./bridge";

export type SendResult = "ok" | Problem;

/** Sends keys to the bridge one at a time, so rapid gestures reach the TV in order. */
export class KeyClient {
  private queue: Promise<unknown> = Promise.resolve();

  constructor(private call: Call) {}

  send(key: string): Promise<SendResult> {
    const next = this.queue.then(() => this.post(key));
    this.queue = next;
    return next;
  }

  private async post(key: string): Promise<SendResult> {
    try {
      await this.call("tv.key", { key });
      return "ok";
    } catch (e) {
      return problem(e);
    }
  }
}
