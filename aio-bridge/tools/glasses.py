"""Turns Even Realities' store images (transparent PNGs or renders on black) into the app's art.

  python tools/glasses.py <ring.jpg> g2_b_grey1=<front.jpg|png> g2_a_grey1=... ...      (from aio-bridge/)

Writes into drawable-nodpi/: device_ring.png (gauge picture), one <style>_<colour>.png per glasses variant (header
art with a soft floor shadow, also used in the gauge) and ic_launcher_glasses.png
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


def darken(img: Image.Image, k: float = 0.3) -> Image.Image:
    """Near-black frame for the launcher icon on its white background."""
    r, g, b, a = img.split()
    return Image.merge("RGBA", [c.point(lambda v: int(v * k)) for c in (r, g, b)] + [a])


def half_icon(front: Image.Image) -> Image.Image:
    """Launcher art: the left half of the square G2 B front view (cut at the bridge), near black, no floor shadow."""
    half = front.crop((36, 0, 470, 233))
    r, g, b, a = half.split()
    half = Image.merge("RGBA", (r, g, b, a.point(lambda v: 0 if v < 40 else v)))
    art = darken(half.resize((282, round(half.height * 282 / half.width)), Image.LANCZOS), 0.6)
    icon = Image.new("RGBA", (432, 432))
    icon.alpha_composite(art, (94, 124))  # the cut edge runs past the middle 72 dp that launchers show
    return icon


def small(img: Image.Image, box: int, fill: float = 1.0) -> Image.Image:
    """Fit into a transparent square, for the battery gauges; [fill] shrinks it inside the square."""
    img = img.copy()
    img.thumbnail((int(box * fill), int(box * fill)), Image.LANCZOS)
    out = Image.new("RGBA", (box, box))
    out.alpha_composite(img, ((box - img.width) // 2, (box - img.height) // 2))
    return out


def load(path: str) -> Image.Image:
    """A store image: transparent PNGs as they are, renders on black cut out."""
    img = Image.open(path).convert("RGBA")
    if img.getpixel((2, 2))[3] == 0:
        return img.crop(img.getchannel("A").getbbox())
    return cutout(img)


def main(ring: str, variants: list[str]):
    out = RES / "drawable-nodpi"
    out.mkdir(exist_ok=True)
    small(load(ring), 240, 0.7).save(out / "device_ring.png", optimize=True)  # 0.7: the ring fills its square, glasses don't
    for v in variants:  # name=path, e.g. g2_b_grey1=front.jpg
        name, path = v.split("=", 1)
        staged(load(path), 900, 70).save(out / f"{name}.png", optimize=True)
    half_icon(Image.open(out / "g2_b_grey1.png").convert("RGBA")).save(out / "ic_launcher_glasses.png", optimize=True)
    print(f"wrote device_ring.png, {len(variants)} glasses pictures and ic_launcher_glasses.png")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2:])
