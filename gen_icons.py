#!/usr/bin/env python3
"""Generate launcher icons: one shared design (white 4-point spark on a
full-bleed colored background), differentiated only by background color.

Usage: gen_icons.py <res_dir> <hex_color>

Emits legacy mipmaps (ic_launcher + ic_launcher_round) and an
adaptive icon (background/foreground + mipmap-anydpi-v26 XML) so the
shared manifest's icon/roundIcon resolve for every variant. Alpha
does not use this since v5.1 (see gen_alpha_icon.py).
"""
import math
import os
import sys

from PIL import Image, ImageDraw

LEGACY = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}
ADAPTIVE = {
    "mipmap-mdpi": 108,
    "mipmap-hdpi": 162,
    "mipmap-xhdpi": 216,
    "mipmap-xxhdpi": 324,
    "mipmap-xxxhdpi": 432,
}

ADAPTIVE_XML = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
"""


def spark_points(cx, cy, outer, inner_ratio=0.22):
    """4-point sparkle (like a star glint): long points on the axes,
    pinched in between."""
    pts = []
    for i in range(8):
        angle = math.radians(i * 45 - 90)
        radius = outer if i % 2 == 0 else outer * inner_ratio
        pts.append((cx + radius * math.cos(angle), cy + radius * math.sin(angle)))
    return pts


def draw_spark(img, scale=1.0):
    size = img.width
    draw = ImageDraw.Draw(img)
    c = size / 2
    draw.polygon(spark_points(c, c, size * 0.34 * scale),
                 fill=(255, 255, 255, 255))
    # Small satellite dot, top-right, part of the shared design.
    r = size * 0.045 * scale
    dx, dy = c + size * 0.26 * scale, c - size * 0.26 * scale
    draw.ellipse([dx - r, dy - r, dx + r, dy + r], fill=(255, 255, 255, 255))
    return img


def save(img, res_dir, folder, name, px):
    out_dir = os.path.join(res_dir, folder)
    os.makedirs(out_dir, exist_ok=True)
    img.resize((px, px), Image.LANCZOS).save(os.path.join(out_dir, name))


def main():
    res_dir = sys.argv[1]
    hex_color = sys.argv[2].lstrip("#")
    bg = tuple(int(hex_color[i:i + 2], 16) for i in (0, 2, 4)) + (255,)

    # Render big once, downscale for each density (crisp edges).
    size = 768
    legacy = draw_spark(Image.new("RGBA", (size, size), bg))
    round_img = legacy.copy()
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size, size], fill=255)
    round_img.putalpha(mask)
    # Adaptive: solid color background; spark foreground scaled so it
    # sits inside the 66/108 safe zone at the same visual size.
    background = Image.new("RGBA", (size, size), bg)
    foreground = draw_spark(Image.new("RGBA", (size, size), (0, 0, 0, 0)),
                            scale=72 / 108)

    for folder, px in LEGACY.items():
        save(legacy, res_dir, folder, "ic_launcher.png", px)
        save(round_img, res_dir, folder, "ic_launcher_round.png", px)
    for folder, px in ADAPTIVE.items():
        save(background, res_dir, folder, "ic_launcher_background.png", px)
        save(foreground, res_dir, folder, "ic_launcher_foreground.png", px)
    anydpi = os.path.join(res_dir, "mipmap-anydpi-v26")
    os.makedirs(anydpi, exist_ok=True)
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        with open(os.path.join(anydpi, name), "w") as f:
            f.write(ADAPTIVE_XML)


if __name__ == "__main__":
    main()
