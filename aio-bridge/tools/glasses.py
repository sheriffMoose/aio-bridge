"""Cuts the glasses out of a product render on black and writes the app's art.

  python tools/glasses.py <glasses.jpg> <ring.jpg>      (from aio-bridge/)

Writes into drawable-nodpi/: device_glasses.png and device_ring.png (gauge pictures), glasses.png (header art, with
a soft floor shadow) and ic_launcher_glasses.png
(launcher foreground art, 432 px = 108 dp at xxxhdpi, kept inside the 66 dp safe zone).
The render is Even Realities' own: fine for a personal build, ask them before publishing the app with it.
"""

import sys
from pathlib import Path

from PIL import Image, ImageFilter

RES = Path(__file__).resolve().parent.parent / "app/src/main/res"


def cutout(photo: Image.Image) -> Image.Image:
    """Black background (and the clear lenses) become transparent; colours are un-darkened at soft edges."""
    rgb = photo.convert("RGB")
    px = rgb.load()
    out = Image.new("RGBA", rgb.size)
    op = out.load()
    for y in range(rgb.height):
        for x in range(rgb.width):
            r, g, b = px[x, y]
            v = max(r, g, b)
            a = 0 if v < 10 else min(255, (v - 10) * 255 // 38)
            if a:
                k = 255 / a  # un-premultiply so edges don't keep the black
                op[x, y] = (min(255, int(r * k)), min(255, int(g * k)), min(255, int(b * k)), a)
    return out.crop(out.getchannel("A").getbbox())


def staged(img: Image.Image, width: int, shadow: int) -> Image.Image:
    """The pair over a soft floor shadow on a transparent canvas `width` wide."""
    scale = width * 0.92 / img.width
    img = img.resize((int(img.width * scale), int(img.height * scale)), Image.LANCZOS)
    H = int(img.height * 1.18)
    canvas = Image.new("RGBA", (width, H))
    sh = Image.new("L", (width, H))
    ew, eh = int(img.width * 0.7), max(4, int(img.height * 0.07))
    ox, oy = (width - ew) // 2, int(img.height * 1.02)
    sh.paste(shadow, (ox, oy, ox + ew, oy + eh))
    sh = sh.filter(ImageFilter.GaussianBlur(eh))
    canvas.paste(Image.new("RGBA", (width, H), (0, 0, 0, 255)), (0, 0), sh)
    canvas.alpha_composite(img, ((width - img.width) // 2, 0))
    return canvas


def small(img: Image.Image, box: int) -> Image.Image:
    """Fit into a transparent square, for the battery gauges."""
    img = img.copy()
    img.thumbnail((box, box), Image.LANCZOS)
    out = Image.new("RGBA", (box, box))
    out.alpha_composite(img, ((box - img.width) // 2, (box - img.height) // 2))
    return out


def main(path: str, ring_path: str):
    (RES / "drawable-nodpi").mkdir(exist_ok=True)
    pair = cutout(Image.open(path))
    small(pair, 240).save(RES / "drawable-nodpi/device_glasses.png", optimize=True)
    small(cutout(Image.open(ring_path)), 240).save(RES / "drawable-nodpi/device_ring.png", optimize=True)
    staged(pair, 900, 70).save(RES / "drawable-nodpi/glasses.png", optimize=True)
    icon = Image.new("RGBA", (432, 432))
    art = staged(pair, 300, 0)
    icon.alpha_composite(art, ((432 - art.width) // 2 + 6, (432 - art.height) // 2 - 10))
    icon.save(RES / "drawable-nodpi/ic_launcher_glasses.png", optimize=True)
    print("wrote the gauge pictures, glasses.png and ic_launcher_glasses.png")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
