"""Void IDE icon ("V_") -> Android bitmaps, Play PNG, and the iOS app icon.

    python make_icon.py <out-dir>

Geometry lives in the 108x108 adaptive-icon space (safe zone r=33 around 54,54).
Colours match android/app/src/main/res/values(-night)/colors.xml.
"""
import json, pathlib, sys
from PIL import Image, ImageDraw

out = pathlib.Path(sys.argv[1])
BG, INK, ORANGE = (0x18, 0x1A, 0x1F), (0xF5, 0xF5, 0xF4), (0xFD, 0x90, 0x00)
DAY_BG, DAY_INK = (0xFA, 0xFA, 0xFA), (0x18, 0x1A, 0x1F)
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


def full(bg=BG, ink=INK, cursor=ORANGE):
    im = Image.new("RGBA", (HI, HI), bg + (255,))
    d = ImageDraw.Draw(im)
    stroke(d, V, ink)
    stroke(d, CURSOR, cursor)
    return im


# The part of the adaptive icon a launcher shows: the centre 72x72
VISIBLE0, VISIBLE1 = 18, 90


def visible(im):
    c0, c1 = round(VISIBLE0 * K), round(VISIBLE1 * K)
    return im.crop((c0, c0, c1, c1))


def masked(shape):
    """Legacy icon: the visible 72x72 centre of the adaptive icon, masked."""
    im = visible(full())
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


# iOS: one 1024 square per appearance (Xcode masks the corners itself, so no alpha and no
# rounding). The glyph keeps the same share of the icon as on Android's visible area.
# Light and dark follow the Android day/night icon; tinted is grey on black, and the system
# colours it, so the cursor is a lighter grey to stay the accent.
IOS = 1024
iconset = out / "ios" / "AppIcon.appiconset"
iconset.mkdir(parents=True, exist_ok=True)
variants = {
    "light": full(DAY_BG, DAY_INK, ORANGE),
    "dark": full(BG, INK, ORANGE),
    "tinted": full((0, 0, 0), (0xFF, 0xFF, 0xFF), (0xB0, 0xB0, 0xB0)),
}
images = []
for name, im in variants.items():
    file = f"AppIcon-{name}.png"
    visible(im).convert("RGB").resize((IOS, IOS), Image.LANCZOS).save(iconset / file)
    entry = {"filename": file, "idiom": "universal", "platform": "ios", "size": "1024x1024"}
    if name != "light":
        entry = {"appearances": [{"appearance": "luminosity", "value": name}], **entry}
    images.append(entry)
(iconset / "Contents.json").write_text(
    json.dumps({"images": images, "info": {"author": "xcode", "version": 1}}, indent=2) + "\n")


# iOS 26 (Liquid Glass): Icon Composer builds the icon from layers. Each stroke is its own
# transparent SVG on the 1024 canvas; the background colour is set in Icon Composer.
def svg_layer(pts, colour):
    f = IOS / (VISIBLE1 - VISIBLE0)
    xy = " ".join(f"{(x - VISIBLE0) * f:.1f},{(y - VISIBLE0) * f:.1f}" for x, y in pts)
    hex_ = "#%02X%02X%02X" % colour
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {IOS} {IOS}">\n'
            f'  <polyline points="{xy}" fill="none" stroke="{hex_}" stroke-width="{W * f:.1f}" '
            'stroke-linecap="round" stroke-linejoin="round"/>\n</svg>\n')


layers = out / "ios" / "layers"
layers.mkdir(parents=True, exist_ok=True)
(layers / "1-v.svg").write_text(svg_layer(V, DAY_INK))
(layers / "2-cursor.svg").write_text(svg_layer(CURSOR, ORANGE))


# Android XML (ic_launcher_*.xml, splash_icon.xml, mipmap-anydpi-v26) is maintained by hand in
# android/app/src/main/res: colours come from values(-night)/colors.xml and the glyph is a
# <group> with the SCALE/SHIFT_X above. This script only renders the bitmaps.
print("ok")
