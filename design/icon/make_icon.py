"""Void IDE icon (variant C, "V_") -> Android res + Play PNG.

Geometry lives in the 108x108 adaptive-icon space (safe zone r=33 around 54,54).
"""
import pathlib, sys
from PIL import Image, ImageDraw

out = pathlib.Path(sys.argv[1])
BG, INK, ORANGE = (0x18, 0x1A, 0x1F), (0xF5, 0xF5, 0xF4), (0xFD, 0x90, 0x00)
# Drawn geometry (c-v-cursor.svg). The launcher/splash XML scales it by SCALE around (54,54)
# and shifts it by SHIFT_X, so the logo sits ~43dp wide, well inside the 66dp safe zone.
SCALE, SHIFT_X = 0.8, -0.8
_V = [(32, 38), (47, 70), (62, 38)]
_CURSOR = [(67, 70), (78, 70)]
_W = 8  # stroke width, units


def _fit(pts):
    return [(54 + (x - 54) * SCALE + SHIFT_X, 54 + (y - 54) * SCALE) for x, y in pts]


V, CURSOR, W = _fit(_V), _fit(_CURSOR), _W * SCALE

HI = 2160  # supersampled canvas for the full 108 square
K = HI / 108


def stroke(d, pts, color):
    p = [(x * K, y * K) for x, y in pts]
    w = round(W * K)
    d.line(p, fill=color, width=w, joint="curve")
    r = W * K / 2
    for x, y in (p[0], p[-1]):
        d.ellipse([x - r, y - r, x + r, y + r], fill=color)


def full():
    im = Image.new("RGBA", (HI, HI), BG + (255,))
    d = ImageDraw.Draw(im)
    stroke(d, V, INK)
    stroke(d, CURSOR, ORANGE)
    return im


def masked(shape):
    """Legacy icon: the visible 72x72 centre of the adaptive icon, masked."""
    big = full()
    c0, c1 = round(18 * K), round(90 * K)
    im = big.crop((c0, c0, c1, c1))
    n = im.size[0]
    m = Image.new("L", im.size, 0)
    md = ImageDraw.Draw(m)
    if shape == "round":
        md.ellipse([0, 0, n - 1, n - 1], fill=255)
    else:
        md.rounded_rectangle([0, 0, n - 1, n - 1], radius=round(n * 0.22), fill=255)
    im.putalpha(m)
    return im


res = out / "res"
DENS = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for name, shape in (("ic_launcher", "square"), ("ic_launcher_round", "round")):
    src = masked(shape)
    for dens, px in DENS.items():
        f = res / f"mipmap-{dens}" / f"{name}.webp"
        f.parent.mkdir(parents=True, exist_ok=True)
        src.resize((px, px), Image.LANCZOS).save(f, "WEBP", lossless=True)

play = out / "play"
play.mkdir(parents=True, exist_ok=True)
full().convert("RGB").resize((512, 512), Image.LANCZOS).save(play / "icon-512.png")
# a big preview for eyes only
masked("round").resize((432, 432), Image.LANCZOS).save(out / "preview-round.png")


# Android XML (ic_launcher_*.xml, splash_icon.xml, mipmap-anydpi-v26) is maintained by hand in
# android/app/src/main/res: colours come from values(-night)/colors.xml and the glyph is a
# <group> with the SCALE/SHIFT_X above. This script only renders the bitmaps.
print("ok")
