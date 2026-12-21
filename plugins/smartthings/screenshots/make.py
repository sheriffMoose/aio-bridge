"""Store art for SmartThings Hub, all on transparent backgrounds (run from plugins/smartthings/):

  python screenshots/make.py

The screenshots (1-*.png ...) are simulator captures (`/api/screenshot/glasses`): already green on transparent.
- screenshots/0-cover.png: 576x288 cover, a crop of the tiles + the name
- icon.png: 24x24 Even Hub icon (2x2 blocks, #F4F4F4 on transparent) + screenshots/icon-preview.png
"""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
GREEN = (0, 255, 0)


BULB = [  # 12x12, '#' = lit; drawn as 2x2 blocks
    "....####....",
    "..##....##..",
    ".#........#.",
    ".#........#.",
    ".#........#.",
    "..#......#..",
    "...#....#...",
    "....####....",
    "....####....",
    "....####....",
    ".....##.....",
    "............",
]


def icon() -> Image.Image:
    img = Image.new("RGBA", (24, 24), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for y, row in enumerate(BULB):
        for x, c in enumerate(row):
            if c == "#":
                d.rectangle(
                    [x * 2, y * 2, x * 2 + 1, y * 2 + 1], fill=(244, 244, 244, 255)
                )
    return img


def cover(tiles: Path) -> Image.Image:
    img = Image.new("RGBA", (576, 288), GREEN + (0,))
    crop = Image.open(tiles).crop((0, 0, 384, 242))  # the first two columns of tiles
    crop = crop.resize((int(384 * 0.7), int(242 * 0.7)), Image.LANCZOS)
    img.alpha_composite(crop, (12, (288 - crop.height) // 2))
    glyph = (
        icon().getchannel("A").resize((48, 48), Image.NEAREST)
    )  # the store icon, scaled up
    img.paste(Image.new("RGBA", glyph.size, GREEN + (255,)), (300, 64), glyph)
    d = ImageDraw.Draw(img)
    bold = ImageFont.truetype("C:/Windows/Fonts/segoeuib.ttf", 40)
    plain = ImageFont.truetype("C:/Windows/Fonts/segoeui.ttf", 22)
    d.text((298, 120), "SmartThings", font=bold, fill=GREEN + (255,))
    d.text((298, 162), "Hub", font=bold, fill=GREEN + (255,))
    d.text((300, 214), "your switches on the G2", font=plain, fill=GREEN + (255,))
    return img


if __name__ == "__main__":
    icon().save(HERE.parent / "icon.png")
    icon().resize((192, 192), Image.NEAREST).save(HERE / "icon-preview.png")
    cover(HERE / "1-tiles.png").save(HERE / "0-cover.png")
    print("made 0-cover.png, icon.png, icon-preview.png")
