#!/usr/bin/env python3
"""Generate Beta's launcher icon from her current 2B avatar.

Usage: gen_beta_icon.py <res_dir>

Joe (2026-12-16): Beta connected and her avatar (2B, NieR: Automata)
is live, so the blue spark icon is replaced with her avatar portrait,
like Alpha's A2 icon. Source is Joe's Ruang Hampa screenshot
(icon-src/beta-avatar-screenshot.jpg, 1200x1920): character
left-of-center on a dark blue starfield, dialog bubble right of her
head. Head/upper-body crop, bubble area painted out, dark-blue
background keyed away (border-connected flood through blue-dominant
dark pixels, so the neutral-black dress/blindfold and silver hair
survive; stray star specks dropped by keeping the largest alpha
component), composed on a dark space background with Beta-blue
glow/ring + small white spark accent. Emits adaptive icon
(background/foreground, face in safe zone) + legacy mipmaps + round
icon. Beta variant only.
"""
import math
import os
import random
import sys
from collections import deque

import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy import ndimage

PROJECT_DIR = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(PROJECT_DIR, "icon-src", "beta-avatar-screenshot.jpg")

LEGACY = {"mipmap-mdpi": 48, "mipmap-hdpi": 72, "mipmap-xhdpi": 96,
          "mipmap-xxhdpi": 144, "mipmap-xxxhdpi": 192}
ADAPTIVE = {"mipmap-mdpi": 108, "mipmap-hdpi": 162, "mipmap-xhdpi": 216,
            "mipmap-xxhdpi": 324, "mipmap-xxxhdpi": 432}

MASTER = 1024

# Head/upper-body crop in the 1200x1920 screenshot (head ~y290-460,
# waist ~y860); dialog bubble sits at x>=535, y360-465.
CROP = (205, 262, 685, 872)
BUBBLE_RECT = (528, 262, 685, 468)  # absolute coords, painted to bg


def cutout_dark_blue_bg(img):
    """Border-connected flood through dark blue-dominant pixels
    (b-r>=12, b<=95: the navy starfield) -> alpha. The black dress
    and blindfold are neutral (b-r ~5) and the silver hair/skin are
    bright, so they survive. Star specks left as alpha islands are
    dropped by keeping only the largest component."""
    img = img.convert("RGB")
    w, h = img.size
    px = img.load()
    seen = bytearray(w * h)
    q = deque()

    def is_bg(x, y):
        r, g, b = px[x, y]
        return b - r >= 12 and b <= 95

    for x in range(w):
        for y in (0, h - 1):
            if is_bg(x, y) and not seen[y * w + x]:
                seen[y * w + x] = 1
                q.append((x, y))
    for y in range(h):
        for x in (0, w - 1):
            if is_bg(x, y) and not seen[y * w + x]:
                seen[y * w + x] = 1
                q.append((x, y))
    while q:
        x, y = q.popleft()
        for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if 0 <= nx < w and 0 <= ny < h and not seen[ny * w + nx] \
                    and is_bg(nx, ny):
                seen[ny * w + nx] = 1
                q.append((nx, ny))
    alpha = np.where(np.frombuffer(bytes(seen), dtype=np.uint8)
                     .reshape(h, w) > 0, 0, 255).astype(np.uint8)
    # Keep largest opaque component (drops stars/UI specks).
    labels, n = ndimage.label(alpha > 0)
    if n > 1:
        sizes = ndimage.sum(alpha > 0, labels, range(1, n + 1))
        alpha[labels != (int(np.argmax(sizes)) + 1)] = 0
    # Erode 1px to eat the blue fringe, then feather.
    alpha = ndimage.binary_erosion(alpha > 0).astype(np.uint8) * 255
    alpha_img = Image.fromarray(alpha).filter(ImageFilter.GaussianBlur(1.2))
    out = img.convert("RGBA")
    out.putalpha(alpha_img)
    return out


def portrait():
    full = Image.open(SOURCE).convert("RGB")
    d = ImageDraw.Draw(full)
    d.rectangle(BUBBLE_RECT, fill=(8, 14, 34))  # erase dialog bubble
    crop = full.crop(CROP)
    cut = cutout_dark_blue_bg(crop)
    bbox = cut.getbbox()
    return cut.crop(bbox)


def background(size):
    """Dark space: near-black blue center, Beta-blue nebula glow,
    faint stars, small white spark accent."""
    img = Image.new("RGBA", (size, size), (6, 8, 20, 255))
    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    cx, cy = size * 0.50, size * 0.42
    for r_frac, alpha in ((0.85, 48), (0.62, 60), (0.42, 68)):
        r = size * r_frac
        gd.ellipse([cx - r, cy - r, cx + r, cy + r],
                   fill=(16, 52, 150, alpha))
    glow = glow.filter(ImageFilter.GaussianBlur(size * 0.06))
    img.alpha_composite(glow)
    neb = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    nd = ImageDraw.Draw(neb)
    nd.ellipse([-size * 0.3, size * 0.62, size * 0.75, size * 1.25],
               fill=(21, 101, 192, 54))
    neb = neb.filter(ImageFilter.GaussianBlur(size * 0.09))
    img.alpha_composite(neb)
    rng = random.Random(20261216)
    d = ImageDraw.Draw(img)
    for _ in range(90):
        x, y = rng.uniform(0, size), rng.uniform(0, size)
        r = rng.uniform(0.8, 2.6) * size / MASTER
        a = rng.randint(60, 200)
        d.ellipse([x - r, y - r, x + r, y + r], fill=(235, 242, 255, a))
    sx, sy, so = size * 0.80, size * 0.18, size * 0.045
    pts = []
    for i in range(8):
        ang = math.radians(i * 45 - 90)
        rad = so if i % 2 == 0 else so * 0.22
        pts.append((sx + rad * math.cos(ang), sy + rad * math.sin(ang)))
    d.polygon(pts, fill=(255, 255, 255, 235))
    return img


def compose(size, portrait_img, safe_frac):
    img = background(size)
    ring = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    rd = ImageDraw.Draw(ring)
    cx, cy, r = size * 0.50, size * 0.50, size * 0.40
    rd.ellipse([cx - r, cy - r, cx + r, cy + r],
               outline=(100, 181, 246, 150),
               width=max(2, int(size * 0.012)))
    ring = ring.filter(ImageFilter.GaussianBlur(size * 0.004))
    img.alpha_composite(ring)
    ph = int(size * safe_frac)
    pw = int(portrait_img.width * ph / portrait_img.height)
    p = portrait_img.resize((pw, ph), Image.LANCZOS)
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
    small = img.resize((px, px), Image.LANCZOS)
    small.quantize(256, method=Image.FASTOCTREE).save(
        os.path.join(out_dir, name), optimize=True)


def main():
    res_dir = sys.argv[1]
    port = portrait()
    legacy = compose(MASTER, port, safe_frac=1.02)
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
    legacy.save(os.path.join(PROJECT_DIR, "icon-src",
                             "beta-icon-master.png"))


if __name__ == "__main__":
    main()
