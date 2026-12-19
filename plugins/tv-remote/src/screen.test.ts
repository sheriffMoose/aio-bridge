import { describe, expect, it } from "vitest";
import { appLabel, render } from "./screen";

describe("render", () => {
  it("connected with a last key", () => {
    expect(render({ tvName: "Bedroom TV 2", last: { key: "right", ok: true }, error: null })).toEqual({
      header: "Bedroom TV 2  ●",
      status: "Right  ✓",
      info: "No app info",
    });
  });

  it("before any key", () => {
    expect(render({ tvName: "TV", last: null, error: null }).status).toBe("Ready");
  });

  it("failed key", () => {
    expect(render({ tvName: "TV", last: { key: "ok", ok: false }, error: null }).status).toBe("OK  ✗");
  });

  it.each(["Bridge not running – open AIO Bridge", "Pair your TV in AIO Bridge", "TV offline"])(
    "error %s replaces the status and empties the dot",
    (error) => {
      const r = render({ tvName: null, last: { key: "ok", ok: true }, error });
      expect(r.header).toBe("No TV  ○");
      expect(r.status).toBe(error);
    },
  );

  it("puts the app on screen and the volume in the info card", () => {
    const tv = { tvName: "Bedroom TV 2", error: null, app: "com.google.android.youtube.tv", volume: 13 };
    expect(render({ ...tv, last: { key: "volup", ok: true } })).toEqual({
      header: "Bedroom TV 2  ●",
      status: "Vol +  ✓",
      info: "YouTube  ·  Vol 13",
    });
    expect(render({ ...tv, last: null, muted: true }).info).toBe("YouTube  ·  Muted");
    // never blank: the glasses drop a text box with nothing in it
    expect(render({ tvName: "TV", error: null, last: null }).info).toBe("No app info");
  });
});

describe("appLabel", () => {
  it.each([
    ["com.google.android.youtube.tv", "YouTube"],
    ["com.netflix.ninja", "Netflix"],
    ["com.google.android.apps.tv.launcherx", "Home"],
    ["com.example.coolplayer", "Coolplayer"],
  ])("%s → %s", (pkg, label) => expect(appLabel(pkg)).toBe(label));
});
