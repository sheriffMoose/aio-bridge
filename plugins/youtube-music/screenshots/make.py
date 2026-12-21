"""Store art for YouTube Music Player, on transparent backgrounds (run from plugins/youtube-music/):

  python screenshots/make.py

The screenshots (1-*.png ...) are simulator captures of the dev build's ?fake track (made-up lyrics):
  ?fake&at=40000, ?fake&at=62000 + tap, ?fake&at=50000 + swipes, ?fake&track=2&at=3000, ?fake&at=17000
- screenshots/0-cover.png: 576x288 cover, the player's top half + the name
- icon.png: 24x24 Even Hub icon (2x2 blocks, #F4F4F4 on transparent) + screenshots/icon-preview.png
- ../../docs/assets/icons/youtube-music.png: the README icon (48x48, green)
"""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
GREEN = (0, 255, 0)

NOTES = [  # 12x12, '#' = lit; drawn as 2x2 blocks
    "............",
    "....#######.",
    "....#######.",
    "....#.....#.",
    "....#.....#.",
    "....#.....#.",
    "....#.....#.",
    "..###...###.",
    ".####..####.",
    ".####..####.",
    "..##....##..",
    "............",
]


def icon(colour=(244, 244, 244)) -> Image.Image:
    img = Image.new("RGBA", (24, 24), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    for y, row in enumerate(NOTES):
        for x, c in enumerate(row):
            if c == "#":
                d.rectangle(
                    [x * 2, y * 2, x * 2 + 1, y * 2 + 1], fill=colour + (255,)
                )
    return img


def cover(shot: Path) -> Image.Image:
    img = Image.new("RGBA", (576, 288), GREEN + (0,))
    img.alpha_composite(Image.open(shot).crop((0, 0, 576, 150)), (0, 6))
    glyph = (
        icon().getchannel("A").resize((48, 48), Image.NEAREST)
    )  # the store icon, scaled up
    img.paste(Image.new("RGBA", glyph.size, GREEN + (255,)), (24, 186), glyph)
    d = ImageDraw.Draw(img)
    bold = ImageFont.truetype("C:/Windows/Fonts/segoeuib.ttf", 36)
    plain = ImageFont.truetype("C:/Windows/Fonts/segoeui.ttf", 20)
    d.text((88, 172), "YouTube Music Player", font=bold, fill=GREEN + (255,))
    d.text(
        (90, 222),
        "what's playing, lyrics and controls on your G2",
        font=plain,
        fill=GREEN + (255,),
    )
    return img


if __name__ == "__main__":
    icon().save(HERE.parent / "icon.png")
    icon().resize((192, 192), Image.NEAREST).save(HERE / "icon-preview.png")
    icon((57, 255, 106)).resize((48, 48), Image.NEAREST).save(
        HERE.parent.parent.parent / "docs/assets/icons/youtube-music.png"
    )
    cover(HERE / "1-playing.png").save(HERE / "0-cover.png")
    print(
        "made 0-cover.png, icon.png, icon-preview.png, docs/assets/icons/youtube-music.png"
    )
