#!/usr/bin/env python3
"""Content-validation threshold test for AvatarSync.isUsable (v4.5).

Mirrors the native sampled-stats rules (keep in sync with
AvatarSync.java isUsable):
  - document-icon-like: grayWhite>0.92 and colored<0.02 and
    dark<0.01  -> always reject
  - low-confidence candidates: colored>=0.03 required
    (grayscale only trusted from high-confidence context)
Stats: ~64x64 grid over opaque pixels; colored = saturation>0.18,
grayWhite = saturation<0.08 and luminance>180, dark = lum<80.

Fixtures: Joe's supplied A2 picture, bundled fallback, chibi and
plush avatar crops, a synthetic white "MD" document icon (Joe's
2026-12-15 08:38 WIB screenshot), MD icon on white background,
grayscale A2, and a white-background line-art avatar.
"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(__file__), "..")
HOME = os.path.expanduser("~")


def stats(im):
    im = im.convert("RGBA")
    w, h = im.size
    stepx, stepy = max(1, w // 64), max(1, h // 64)
    px = im.load()
    n = colored = graywhite = dark = 0
    s = ss = 0.0
    for y in range(stepy // 2, h, stepy):
        for x in range(stepx // 2, w, stepx):
            r, g, b, a = px[x, y]
            if a < 16:
                continue
            mx, mn = max(r, g, b), min(r, g, b)
            sat = (mx - mn) / mx if mx else 0
            lum = 0.299 * r + 0.587 * g + 0.114 * b
            colored += sat > 0.18
            graywhite += sat < 0.08 and lum > 180
            dark += lum < 80
            s += lum
            ss += lum * lum
            n += 1
    var = ss / n - (s / n) ** 2
    return colored / n, graywhite / n, dark / n, var


def usable(im, high_conf):
    colored, graywhite, dark, var = stats(im)
    if var <= 60:
        return False
    if graywhite > 0.92 and colored < 0.02 and dark < 0.01:
        return False
    if not high_conf and colored < 0.03:
        return False
    return True


def md_icon():
    im = Image.new("RGBA", (512, 640), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([40, 20, 472, 620], 40, fill=(245, 245, 247, 255))
    d.polygon([(360, 20), (472, 140), (360, 140)], fill=(225, 225, 230, 255))
    try:
        f = ImageFont.truetype(
            "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 150)
    except Exception:
        f = ImageFont.load_default()
    d.text((256, 400), "MD", fill=(110, 110, 115, 255), font=f, anchor="mm")
    return im


def line_art():
    im = Image.new("RGBA", (512, 512), (255, 255, 255, 255))
    d = ImageDraw.Draw(im)
    d.ellipse([156, 60, 356, 260], outline=(40, 40, 40, 255), width=6)
    d.arc([200, 140, 312, 230], 20, 160, fill=(40, 40, 40, 255), width=5)
    d.ellipse([210, 140, 235, 165], fill=(40, 40, 40, 255))
    d.ellipse([277, 140, 302, 165], fill=(40, 40, 40, 255))
    d.line([256, 260, 256, 430], fill=(40, 40, 40, 255), width=6)
    return im


a2 = Image.open(os.path.join(HOME, "workspace/user/files/53338_0_e79v.webp"))
md = md_icon()
md_white = Image.new("RGBA", (512, 640), (255, 255, 255, 255))
md_white.alpha_composite(md)

# name, image, expect high-conf, expect low-conf
CASES = [
    ("A2 supplied webp", a2, True, True),
    ("bundled fallback jpg",
     Image.open(os.path.join(ROOT, "assets/avatar_fallback.jpg")), True, True),
    ("chibi avatar crop",
     Image.open(os.path.join(
         HOME, "workspace/goals/pengembangan-muse-galaxy/files/"
               "avatar-alpha-live-sumber-3d.png")), True, True),
    ("plush avatar source",
     Image.open(os.path.join(
         HOME, "workspace/goals/pengembangan-muse-galaxy/files/"
               "avatar-alpha-sumber-3d.png")), True, True),
    ("synthetic MD icon", md, False, False),
    ("MD icon on white bg", md_white, False, False),
    ("grayscale A2", a2.convert("L").convert("RGBA"), True, False),
    ("line-art avatar white bg", line_art(), True, False),
]

fail = 0
for name, im, want_high, want_low in CASES:
    colored, graywhite, dark, var = stats(im)
    got_high, got_low = usable(im, True), usable(im, False)
    ok = got_high == want_high and got_low == want_low
    fail += not ok
    print("%s %-26s colored=%.4f grayWhite=%.4f dark=%.4f var=%.0f "
          "high=%s low=%s" % ("PASS" if ok else "FAIL", name, colored,
                              graywhite, dark, var, got_high, got_low))
sys.exit(1 if fail else 0)
