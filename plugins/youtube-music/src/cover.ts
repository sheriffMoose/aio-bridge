import { greyPng } from "./png";

const SIZE = 100;

/** The module's colour cover PNG as the glasses' 100 x 100, 16-grey PNG (greyed as TV Remote's art.ts does). */
export async function coverPng(png: Uint8Array): Promise<number[]> {
  const bmp = await createImageBitmap(
    new Blob([png as BlobPart], { type: "image/png" }),
  );
  const c = document.createElement("canvas");
  c.width = SIZE;
  c.height = SIZE;
  const g = c.getContext("2d")!;
  g.drawImage(bmp, 0, 0, SIZE, SIZE);
  bmp.close();
  return canvasPng(g, SIZE, SIZE);
}

/** A canvas as the glasses' 16-grey PNG: luminance, snapped to the display's 16 levels. */
export async function canvasPng(
  g: CanvasRenderingContext2D,
  w: number,
  h: number,
): Promise<number[]> {
  const d = g.getImageData(0, 0, w, h).data;
  const grey = new Uint8Array(w * h).map(
    (_, i) =>
      Math.round(
        (d[i * 4] * 0.3 + d[i * 4 + 1] * 0.59 + d[i * 4 + 2] * 0.11) / 17,
      ) * 17,
  );
  return Array.from(await greyPng(grey, w, h));
}

/** The cover to send: `load`'s (null = stale, send nothing), or black when loading fails, never the old track's. */
export async function coverOrBlack(
  load: () => Promise<number[] | null>,
  black: () => Promise<number[]>,
): Promise<number[] | null> {
  try {
    return await load();
  } catch (e) {
    console.error("YouTube Music: cover failed", e);
    return black();
  }
}
