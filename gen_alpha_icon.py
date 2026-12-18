#!/usr/bin/env python3
"""Generate Alpha's launcher icon from her current A2 avatar.

Usage: gen_alpha_icon.py <res_dir>

Joe (2026-12-15): "buat icon appnya dengan avatar alpha saat ini".
Head/upper-body portrait (face readable at launcher size) cut out from
the white-background illustration in icon-src/alpha-avatar.webp,
composed on a dark space background with an Alpha-red glow/ring so it
sits naturally beside Omega's black spark icon. Emits:
  - adaptive icon: mipmap-anydpi-v26/ic_launcher.xml (+ _round)
    with ic_launcher_background / ic_launcher_foreground PNGs
    (108dp canvas per density, portrait inside the 66dp safe zone)
  - legacy mipmaps ic_launcher.png + ic_launcher_round.png
Alpha variant only; other variants keep gen_icons.py spark icons.
"""
import math
import os
import random
import sys
from collections import deque

from PIL import Image, ImageDraw, ImageFilter

PROJECT_DIR = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(PROJECT_DIR, "icon-src", "alpha-avatar.webp")

# Legacy launcher sizes (48dp) and adaptive canvas sizes (108dp).
LEGACY = {"mipmap-mdpi": 48, "mipmap-hdpi": 72, "mipmap-xhdpi": 96,
          "mipmap-xxhdpi": 144, "mipmap-xxxhdpi": 192}
ADAPTIVE = {"mipmap-mdpi": 108, "mipmap-hdpi": 162, "mipmap-xhdpi": 216,
            "mipmap-xxhdpi": 324, "mipmap-xxxhdpi": 432}

MASTER = 1024  # compose once big, downscale per density


def cutout_white_bg(img):
    """Border-connected flood fill through near-white pixels -> alpha.
    Interior white (hair highlights) survives; 1px feather via blur."""
    img = img.convert("RGB")
    w, h = img.size
    px = img.load()
    seen = bytearray(w * h)
    q = deque()

    def near_white(x, y):
        r, g, b = px[x, y]
        return min(r, g, b) >= 238 and max(r, g, b) - min(r, g, b) <= 18

    for x in range(w):
        for y in (0, h - 1):
            if near_white(x, y) and not seen[y * w + x]:
                seen[y * w + x] = 1
                q.append((x, y))
    for y in range(h):
        for x in (0, w - 1):
            if near_white(x, y) and not seen[y * w + x]:
                seen[y * w + x] = 1
                q.append((x, y))
    while q:
        x, y = q.popleft()
        for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if 0 <= nx < w and 0 <= ny < h and not seen[ny * w + nx] \
                    and near_white(nx, ny):
                seen[ny * w + nx] = 1
                q.append((nx, ny))
    alpha = Image.new("L", (w, h), 255)
    ap = alpha.load()
    for y in range(h):
        row = y * w
        for x in range(w):
            if seen[row + x]:
                ap[x, y] = 0
    alpha = alpha.filter(ImageFilter.GaussianBlur(1.2))
    out = img.convert("RGBA")
    out.putalpha(alpha)
    return out


def portrait():
    """Head/upper-body crop of the cutout. Source is 981x2048, face
    around x 330-490 / y 90-270; crop keeps face large with flowing
    hair and shoulders, trimmed to content."""
    full = cutout_white_bg(Image.open(SOURCE))
    crop = full.crop((120, 0, 860, 700))
    bbox = crop.getbbox()
    return crop.crop(bbox)


def background(size):
    """Dark space: near-black plum center, Alpha-red nebula glow
    lower-left, faint stars, thin red ring."""
    img = Image.new("RGBA", (size, size), (10, 6, 14, 255))
    # Radial glow layers.
    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    cx, cy = size * 0.50, size * 0.42
    for r_frac, alpha in ((0.85, 46), (0.62, 58), (0.42, 66)):
        r = size * r_frac
        gd.ellipse([cx - r, cy - r, cx + r, cy + r],
                   fill=(150, 18, 32, alpha))
    glow = glow.filter(ImageFilter.GaussianBlur(size * 0.06))
    img.alpha_composite(glow)
    # Nebula accent bottom.
    neb = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    nd = ImageDraw.Draw(neb)
    nd.ellipse([-size * 0.3, size * 0.62, size * 0.75, size * 1.25],
               fill=(211, 47, 47, 52))
    neb = neb.filter(ImageFilter.GaussianBlur(size * 0.09))
    img.alpha_composite(neb)
    # Stars (deterministic).
    rng = random.Random(20261215)
    d = ImageDraw.Draw(img)
    for _ in range(90):
        x, y = rng.uniform(0, size), rng.uniform(0, size)
        r = rng.uniform(0.8, 2.6) * size / MASTER
        a = rng.randint(60, 200)
        d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 240, 240, a))
    # Small white spark accent top-right (ties to the family design).
    sx, sy, so = size * 0.80, size * 0.18, size * 0.045
    pts = []
    for i in range(8):
        ang = math.radians(i * 45 - 90)
        rad = so if i % 2 == 0 else so * 0.22
        pts.append((sx + rad * math.cos(ang), sy + rad * math.sin(ang)))
    d.polygon(pts, fill=(255, 255, 255, 235))
    return img


def compose(size, portrait_img, safe_frac):
    """Background + portrait. safe_frac: portrait height as fraction
    of canvas (adaptive keeps face inside the 66/108 safe zone;
    legacy can fill more since the whole square shows, but Samsung
    squircle masks still crop corners)."""
    img = background(size)
    # Soft red ring behind the portrait.
    ring = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    rd = ImageDraw.Draw(ring)
    cx, cy, r = size * 0.50, size * 0.50, size * 0.40
    rd.ellipse([cx - r, cy - r, cx + r, cy + r],
               outline=(255, 82, 82, 150), width=max(2, int(size * 0.012)))
    ring = ring.filter(ImageFilter.GaussianBlur(size * 0.004))
    img.alpha_composite(ring)
    # Portrait: height = safe_frac of canvas, centered horizontally,
    # face in upper-middle; bottom may bleed past canvas (cropped).
    ph = int(size * safe_frac)
    pw = int(portrait_img.width * ph / portrait_img.height)
    p = portrait_img.resize((pw, ph), Image.LANCZOS)
    # Gentle drop shadow.
    shadow = Image.new("RGBA", (pw, ph), (0, 0, 0, 0))
    shadow.putalpha(p.split()[3].point(lambda a: int(a * 0.55)))
    shadow = shadow.filter(ImageFilter.GaussianBlur(size * 0.012))
    x = (size - pw) // 2
    y = int(size * 0.50 - ph * 0.46)
    img.alpha_composite(shadow, (x + int(size * 0.012),
                                  y + int(size * 0.016)))
    img.alpha_composite(p, (x, y))
    return img


def foreground(size, portrait_img):
    """Adaptive foreground layer: portrait only, transparent bg,
    sized so the face sits inside the central safe zone."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ph = int(size * 0.85)
    pw = int(portrait_img.width * ph / portrait_img.height)
    p = portrait_img.resize((pw, ph), Image.LANCZOS)
    x = (size - pw) // 2
    y = int(size * 0.50 - ph * 0.44)
    img.alpha_composite(p, (x, y))
    return img


ADAPTIVE_XML = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
"""


def save(img, res_dir, folder, name, px):
    out_dir = os.path.join(res_dir, folder)
    os.makedirs(out_dir, exist_ok=True)
    # Photographic PNGs are huge; 256-color quantization keeps the
    # portrait crisp at launcher sizes and the APK lean.
    small = img.resize((px, px), Image.LANCZOS)
    small.quantize(256, method=Image.FASTOCTREE).save(
        os.path.join(out_dir, name), optimize=True)


def main():
    res_dir = sys.argv[1]
    port = portrait()
    legacy = compose(MASTER, port, safe_frac=1.02)
    # Round legacy: same art, circular alpha.
    round_img = legacy.copy()
    mask = Image.new("L", (MASTER, MASTER), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, MASTER, MASTER], fill=255)
    round_img.putalpha(mask)
    bg = background(MASTER)
    fg = foreground(MASTER, port)
    for folder, px in LEGACY.items():
        save(legacy, res_dir, folder, "ic_launcher.png", px)
        save(round_img, res_dir, folder, "ic_launcher_round.png", px)
    for folder, px in ADAPTIVE.items():
        save(bg, res_dir, folder, "ic_launcher_background.png", px)
        save(fg, res_dir, folder, "ic_launcher_foreground.png", px)
    anydpi = os.path.join(res_dir, "mipmap-anydpi-v26")
    os.makedirs(anydpi, exist_ok=True)
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        with open(os.path.join(anydpi, name), "w") as f:
            f.write(ADAPTIVE_XML)
    # Master copies for preview/README use.
    legacy.save(os.path.join(PROJECT_DIR, "icon-src",
                             "alpha-icon-master.png"))


if __name__ == "__main__":
    main()
