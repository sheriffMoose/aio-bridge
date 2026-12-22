# Dark HUD-panel covers and captioned galleries for each plugin README.
# Rebuild after changing a plugin's screenshots: python docs/assets/galleries.py (needs Pillow).
import os

from PIL import Image, ImageDraw, ImageFont

os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
BG, PANEL, EDGE, CAP = (7, 19, 11), (3, 8, 4), (40, 110, 60), (143, 194, 156)
# shortcut: Segoe UI is Windows-only; pass another .ttf here to run on macOS or Linux.
font = ImageFont.truetype("C:/Windows/Fonts/segoeui.ttf", 22)
S = "plugins/{}/screenshots/{}"


def panel(img, w, h, d, x, y):
    d.rounded_rectangle(
        [x - 1, y - 1, x + w, y + h], radius=16, fill=PANEL, outline=EDGE, width=2
    )
    img = img.convert("RGBA").resize((w, h), Image.LANCZOS)
    return img, (x, y)


def cover(p):
    out = Image.new("RGB", (576 + 48, 288 + 48), BG)
    im, pos = panel(
        Image.open(S.format(p, "0-cover.png")), 576, 288, ImageDraw.Draw(out), 24, 24
    )
    out.paste(im, pos, im)
    out.save(f"docs/assets/plugins/{p}-cover.png", optimize=True)


def gallery(p, items, w=576, h=288, ext="png"):
    cols, gap, pad, caph = 2, 24, 28, 40
    rows = (len(items) + 1) // 2
    out = Image.new(
        "RGB",
        (pad * 2 + w * cols + gap, pad * 2 + rows * (h + caph) + (rows - 1) * gap),
        BG,
    )
    d = ImageDraw.Draw(out)
    for i, (f, cap) in enumerate(items):
        x = pad + (i % cols) * (w + gap)
        y = pad + (i // cols) * (h + caph + gap)
        im, pos = panel(Image.open(S.format(p, f)), w, h, d, x, y)
        out.paste(im, pos, im)
        d.text((x + w / 2, y + h + 22), cap, font=font, fill=CAP, anchor="mm")
    out.save(
        f"docs/assets/plugins/{p}-gallery.{ext}",
        **({"quality": 86} if ext == "jpg" else {"optimize": True}),
    )


for p in [
    "tv-remote",
    "battery",
    "pc-stats",
    "smartthings",
    "youtube-music",
]:
    cover(p)
gallery(
    "tv-remote",
    [
        ("1-navigate-left-right.png", "Swipe left and right, tap for OK"),
        ("2-navigate-up-down.png", "Hold: swipe up and down"),
        ("3-volume.png", "Hold again: volume, tap to mute"),
        ("4-buttons.png", "Buttons: power, back, home, mute"),
    ],
)
gallery(
    "battery",
    [
        ("1-live-glasses.png", "Live levels, phone charging"),
        ("2-ring-glasses.png", "Glasses and R1 ring"),
        ("3-low-glasses.png", "Low battery"),
        ("4-widget.png", "Dashboard widget"),
    ],
)
gallery(
    "pc-stats",
    [
        ("1-grid.png", "3 × 4 grid"),
        ("3-grid-2x2.png", "2 × 2 grid"),
        ("4-grid-4x4.png", "4 × 4 grid"),
        ("2-text.png", "Text view"),
    ],
)
gallery(
    "smartthings",
    [
        ("1-tiles.png", "3 × 2 tiles, selection underlined"),
        ("2-switch.png", "Swipe to a tile, tap to switch it"),
        ("3-page-two.png", "More than 6 picks: page two"),
        ("4-big-tiles.png", "3 × 1 layout"),
    ],
)
gallery(
    "youtube-music",
    [
        ("1-playing.png", "Cover, wave progress, synced lyrics"),
        ("2-paused.png", "Paused: tap plays"),
        ("4-arabic.png", "Arabic title and lyrics as pictures"),
        ("5-break.png", "Instrumental break"),
    ],
)
# The root README's gallery: every plugin's cover, two per row (an odd last one centred).
covers = [
    "tv-remote",
    "battery",
    "pc-stats",
    "smartthings",
    "youtube-music",
]
rows = (len(covers) + 1) // 2
home = Image.new(
    "RGB", (32 * 2 + 576 * 2 + 24, 32 * 2 + rows * 288 + (rows - 1) * 24), BG
)
d = ImageDraw.Draw(home)
for i, p in enumerate(covers):
    alone = i == len(covers) - 1 and len(covers) % 2
    x = 32 + (288 + 12 if alone else (i % 2) * (576 + 24))
    im, pos = panel(
        Image.open(S.format(p, "0-cover.png")),
        576,
        288,
        d,
        x,
        32 + (i // 2) * (288 + 24),
    )
    home.paste(im, pos, im)
home.save("docs/assets/gallery.png", optimize=True)
print("ok")
