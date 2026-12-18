#!/usr/bin/env python3
"""Procedural 3D model of Alpha v2 (silver-haired girl) -> GLB + preview.

Joe changed Alpha's muse.ai avatar (2026-12-15) and asked the 3D build
to match the new Avatar Live exactly: chibi/anime girl, long straight
silver-white center-part hair framing the face and falling behind the
shoulders to the hips, pale skin, thick gray brows, dark eyes, small
mouth, black high-collar sleeveless top with metal studs, black shorts,
black gloves, bare thighs, black thigh-high boots with shoes.
Reference crop: avatar-alpha-live-sumber-3d.png in the goal files dir.

Named nodes per part (head, hairBack, hairLockL/R, eyeL/R, torso,
armL/R, gloveL/R, shorts, legL/R, bootL/R, ...) so stage 3 rig work
can build on them. The Android app mirrors these exact part parameters
in AlphaModel3D.java. The previous plush model (generate_model.py,
model-alpha-3d.glb) is kept as-is.

Outputs (goal files dir):
  model-alpha-3d-v2.glb, model-alpha-3d-v2-preview.png,
  model-alpha-3d-v2-views.png
"""
import json, math, os, random, struct, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from generate_model import ellipsoid, lathe, capsule, torus_arc, merge

OUT = os.path.expanduser("~/workspace/goals/pengembangan-muse-galaxy/files")

# Materials: name -> (baseColor RGBA, roughness, metallic)
MATERIALS = {
    "skin":        ((0.98, 0.86, 0.77, 1.0), 0.75, 0.0),
    "hair_silver": ((0.80, 0.83, 0.89, 1.0), 0.55, 0.05),
    "hair_shadow": ((0.62, 0.66, 0.74, 1.0), 0.65, 0.0),
    "cloth_black": ((0.075, 0.075, 0.09, 1.0), 0.82, 0.0),
    "boot_black":  ((0.06, 0.06, 0.075, 1.0), 0.32, 0.1),
    "eye_dark":    ((0.09, 0.06, 0.07, 1.0), 0.2, 0.0),
    "eye_white":   ((1.0, 1.0, 1.0, 1.0), 0.25, 0.0),
    "brow_gray":   ((0.45, 0.46, 0.50, 1.0), 0.8, 0.0),
    "blush_pink":  ((0.97, 0.72, 0.68, 1.0), 0.9, 0.0),
    "mouth_dark":  ((0.42, 0.24, 0.22, 1.0), 0.6, 0.0),
    "metal_stud":  ((0.62, 0.60, 0.55, 1.0), 0.35, 0.85),
}

# ---- Part definitions (mirrored in AlphaModel3D.java) ----
# Y up, total height ~2.70, front = +Z. Head center y 2.32.
def _lathe_smooth(ctrl, zscale, seg=48, samples=36):
    pts = [ctrl[0]] + ctrl + [ctrl[-1]]
    out = []
    for i in range(len(ctrl) - 1):
        p0, p1, p2, p3 = pts[i], pts[i+1], pts[i+2], pts[i+3]
        n = max(2, samples // (len(ctrl) - 1))
        for k in range(n):
            t = k / n; t2, t3 = t*t, t*t*t
            y = 0.5*((2*p1[0]) + (-p0[0]+p2[0])*t + (2*p0[0]-5*p1[0]+4*p2[0]-p3[0])*t2 + (-p0[0]+3*p1[0]-3*p2[0]+p3[0])*t3)
            r = 0.5*((2*p1[1]) + (-p0[1]+p2[1])*t + (2*p0[1]-5*p1[1]+4*p2[1]-p3[1])*t2 + (-p0[1]+3*p1[1]-3*p2[1]+p3[1])*t3)
            out.append((y, max(0.0, r)))
    out.append(ctrl[-1])
    return lathe(out, zscale=zscale, seg=seg)

# Torso: sleeveless black top, waist -> chest -> shoulders -> collar base
TORSO_PROFILE = [(1.20, 0.0), (1.24, 0.235), (1.38, 0.215), (1.52, 0.195),
                 (1.66, 0.245), (1.78, 0.245), (1.88, 0.20), (1.94, 0.10),
                 (1.96, 0.0)]
# Shorts: hips with a defined hem
SHORTS_PROFILE = [(1.05, 0.0), (1.08, 0.235), (1.15, 0.26), (1.25, 0.26),
                  (1.33, 0.24), (1.36, 0.0)]
# High collar ring
COLLAR_PROFILE = [(1.86, 0.0), (1.88, 0.135), (1.98, 0.125), (2.04, 0.115),
                  (2.06, 0.0)]

PARTS = [
    # --- hair behind everything: long sheet to the hips + strand tips
    ("hairBack", "hair_silver", merge(
        ellipsoid((0, 1.92, -0.17), (0.40, 0.78, 0.17), 44, 32),
        capsule((-0.24, 1.45, -0.18), (-0.27, 1.08, -0.16), 0.10, 0.035),
        capsule((0.0, 1.42, -0.20), (0.0, 1.02, -0.18), 0.11, 0.04),
        capsule((0.24, 1.45, -0.18), (0.27, 1.08, -0.16), 0.10, 0.035))),
    # --- legs: bare thighs (boots cover below y ~0.82)
    ("legL", "skin", capsule((-0.135, 1.12, 0), (-0.145, 0.80, 0.01), 0.112, 0.096)),
    ("legR", "skin", capsule((0.135, 1.12, 0), (0.145, 0.80, 0.01), 0.112, 0.096)),
    # --- thigh-high boots: shaft + top band + shoe
    ("bootL", "boot_black", merge(
        capsule((-0.145, 0.74, 0.01), (-0.145, 0.16, 0.01), 0.102, 0.080),
        capsule((-0.145, 0.76, 0.01), (-0.145, 0.67, 0.01), 0.112, 0.106),
        ellipsoid((-0.145, 0.065, 0.085), (0.092, 0.062, 0.20), 32, 22))),
    ("bootR", "boot_black", merge(
        capsule((0.145, 0.74, 0.01), (0.145, 0.16, 0.01), 0.102, 0.080),
        capsule((0.145, 0.76, 0.01), (0.145, 0.67, 0.01), 0.112, 0.106),
        ellipsoid((0.145, 0.065, 0.085), (0.092, 0.062, 0.20), 32, 22))),
    # --- shorts + leg cuffs
    ("shorts", "cloth_black", merge(
        _lathe_smooth(SHORTS_PROFILE, zscale=0.74),
        capsule((-0.135, 1.16, 0), (-0.135, 1.07, 0), 0.130, 0.126),
        capsule((0.135, 1.16, 0), (0.135, 1.07, 0), 0.130, 0.126))),
    # --- torso top + collar + center seam + metal studs
    ("torso", "cloth_black", _lathe_smooth(TORSO_PROFILE, zscale=0.72)),
    ("collar", "cloth_black", _lathe_smooth(COLLAR_PROFILE, zscale=0.82, seg=36)),
    ("seam", "brow_gray", capsule((0, 1.92, 0.150), (0, 1.34, 0.158), 0.007, 0.007, seg=10, rings=4)),
    ("studs", "metal_stud", merge(
        ellipsoid((-0.165, 1.80, 0.135), (0.020, 0.020, 0.014), 16, 12),
        ellipsoid((0.165, 1.80, 0.135), (0.020, 0.020, 0.014), 16, 12),
        ellipsoid((-0.175, 1.68, 0.14), (0.017, 0.017, 0.012), 16, 12),
        ellipsoid((0.175, 1.68, 0.14), (0.017, 0.017, 0.012), 16, 12),
        ellipsoid((-0.16, 1.34, 0.15), (0.018, 0.018, 0.013), 16, 12),
        ellipsoid((0.16, 1.34, 0.15), (0.018, 0.018, 0.013), 16, 12))),
    # --- arms (skin) + gloves
    ("armL", "skin", merge(
        capsule((-0.26, 1.80, 0), (-0.345, 1.42, 0.02), 0.072, 0.060),
        capsule((-0.345, 1.42, 0.02), (-0.375, 1.12, 0.04), 0.058, 0.050))),
    ("armR", "skin", merge(
        capsule((0.26, 1.80, 0), (0.345, 1.42, 0.02), 0.072, 0.060),
        capsule((0.345, 1.42, 0.02), (0.375, 1.12, 0.04), 0.058, 0.050))),
    ("gloveL", "cloth_black", merge(
        capsule((-0.375, 1.18, 0.04), (-0.39, 0.99, 0.05), 0.068, 0.058),
        capsule((-0.345, 1.06, 0.07), (-0.325, 0.97, 0.08), 0.030, 0.024))),
    ("gloveR", "cloth_black", merge(
        capsule((0.375, 1.18, 0.04), (0.39, 0.99, 0.05), 0.068, 0.058),
        capsule((0.345, 1.06, 0.07), (0.325, 0.97, 0.08), 0.030, 0.024))),
    # --- neck + head + ears
    ("neck", "skin", capsule((0, 1.90, 0), (0, 2.10, 0.01), 0.085, 0.08)),
    ("head", "skin", merge(
        ellipsoid((0, 2.32, 0), (0.278, 0.345, 0.278), 48, 36),
        ellipsoid((-0.282, 2.30, 0), (0.042, 0.072, 0.048), 20, 14),
        ellipsoid((0.282, 2.30, 0), (0.042, 0.072, 0.048), 20, 14))),
    # --- hair cap (center part: offset back so the face stays clear)
    #     + two front fringe sweeps from the parting
    ("hairCap", "hair_silver",
        ellipsoid((0, 2.40, -0.07), (0.335, 0.34, 0.315), 48, 36)),
    # --- long side locks framing the face, down past the shoulders
    ("hairLockL", "hair_silver", merge(
        ellipsoid((-0.325, 1.97, 0.05), (0.095, 0.53, 0.115), 36, 28),
        capsule((-0.335, 1.62, 0.07), (-0.35, 1.40, 0.08), 0.052, 0.020))),
    ("hairLockR", "hair_silver", merge(
        ellipsoid((0.325, 1.97, 0.05), (0.095, 0.53, 0.115), 36, 28),
        capsule((0.335, 1.62, 0.07), (0.35, 1.40, 0.08), 0.052, 0.020))),
    # --- face: thick gray brows, dark eyes + highlights, nose, mouth, blush
    ("browL", "brow_gray", capsule((-0.175, 2.435, 0.255), (-0.065, 2.455, 0.275), 0.020, 0.017, seg=12, rings=5)),
    ("browR", "brow_gray", capsule((0.065, 2.455, 0.275), (0.175, 2.435, 0.255), 0.017, 0.020, seg=12, rings=5)),
    ("eyeL", "eye_dark", ellipsoid((-0.120, 2.335, 0.258), (0.038, 0.050, 0.026), 24, 18)),
    ("eyeR", "eye_dark", ellipsoid((0.120, 2.335, 0.258), (0.038, 0.050, 0.026), 24, 18)),
    ("eyeHiL", "eye_white", ellipsoid((-0.140, 2.360, 0.288), (0.013, 0.017, 0.008), 14, 10)),
    ("eyeHiR", "eye_white", ellipsoid((0.110, 2.360, 0.288), (0.013, 0.017, 0.008), 14, 10)),
    ("nose", "skin", ellipsoid((0, 2.26, 0.285), (0.020, 0.030, 0.022), 16, 12)),
    ("mouth", "mouth_dark", torus_arc((0, 2.205, 0.272), 0.032, 0.0075, 215, 325, seg=18, tseg=8)),
    ("blushL", "blush_pink", ellipsoid((-0.185, 2.24, 0.225), (0.055, 0.034, 0.018), 20, 14)),
    ("blushR", "blush_pink", ellipsoid((0.185, 2.24, 0.225), (0.055, 0.034, 0.018), 20, 14)),
]

def write_glb(path):
    bin_chunks = []
    buffer_views, accessors, meshes, nodes = [], [], [], []
    offset = 0
    def add_view(data, target):
        nonlocal offset
        pad = (-len(data)) % 4
        data = data + b"\x00" * pad
        buffer_views.append({"buffer": 0, "byteOffset": offset,
                             "byteLength": len(data) - pad, "target": target})
        bin_chunks.append(data); offset += len(data)
        return len(buffer_views) - 1
    mat_index = {name: i for i, name in enumerate(MATERIALS)}
    total_tris = 0
    for name, mat, (verts, norms, idx) in PARTS:
        pos = np.array(verts, dtype=np.float32)
        nor = np.array(norms, dtype=np.float32)
        ind = np.array(idx, dtype=np.uint32)
        total_tris += len(idx) // 3
        pv = add_view(pos.tobytes(), 34962)
        nv = add_view(nor.tobytes(), 34962)
        iv = add_view(ind.tobytes(), 34963)
        accessors.append({"bufferView": pv, "componentType": 5126,
                          "count": len(verts), "type": "VEC3",
                          "min": pos.min(axis=0).tolist(),
                          "max": pos.max(axis=0).tolist()})
        pa = len(accessors) - 1
        accessors.append({"bufferView": nv, "componentType": 5126,
                          "count": len(norms), "type": "VEC3"})
        na = len(accessors) - 1
        accessors.append({"bufferView": iv, "componentType": 5125,
                          "count": len(idx), "type": "SCALAR"})
        ia = len(accessors) - 1
        meshes.append({"name": name, "primitives": [{
            "attributes": {"POSITION": pa, "NORMAL": na},
            "indices": ia, "material": mat_index[mat]}]})
        nodes.append({"name": name, "mesh": len(meshes) - 1})
    gltf = {
        "asset": {"version": "2.0",
                  "generator": "Muse Orbit procedural Alpha model v2 (manual, silver-haired avatar)"},
        "scene": 0,
        "scenes": [{"name": "Alpha", "nodes": list(range(len(nodes)))}],
        "nodes": nodes, "meshes": meshes,
        "materials": [{"name": n,
                       "pbrMetallicRoughness": {
                           "baseColorFactor": list(c),
                           "roughnessFactor": r, "metallicFactor": m}}
                      for n, (c, r, m) in MATERIALS.items()],
        "accessors": accessors, "bufferViews": buffer_views,
        "buffers": [{"byteLength": offset}],
    }
    js = json.dumps(gltf).encode()
    js += b" " * ((-len(js)) % 4)
    bin_data = b"".join(bin_chunks)
    total = 12 + 8 + len(js) + 8 + len(bin_data)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(js), 0x4E4F534A)); f.write(js)
        f.write(struct.pack("<II", len(bin_data), 0x004E4942)); f.write(bin_data)
    return total_tris

# ---- Software preview renderer (real geometry, painter + lambert) ----
CENTER_Y = 1.35
def render(yaw_deg, pitch_deg, size=1100, bg=True):
    img = Image.new("RGB", (size, size), (10, 8, 24))
    d = ImageDraw.Draw(img, "RGBA")
    if bg:
        glow = Image.new("RGB", (size, size), (0, 0, 0))
        gd = ImageDraw.Draw(glow)
        gd.ellipse([size*0.05, size*0.02, size*0.75, size*0.55], fill=(70, 14, 26))
        gd.ellipse([size*0.45, size*0.35, size*1.05, size*0.95], fill=(16, 18, 64))
        glow = glow.filter(ImageFilter.GaussianBlur(90))
        img = Image.fromarray(np.clip(np.array(img, int) + np.array(glow, int), 0, 255).astype(np.uint8))
        d = ImageDraw.Draw(img, "RGBA")
        rnd = random.Random(42)
        for _ in range(260):
            x, y = rnd.uniform(0, size), rnd.uniform(0, size)
            r = rnd.choice([1, 1, 1, 2]); a = rnd.randint(90, 255)
            d.ellipse([x-r, y-r, x+r, y+r], fill=(255, 255, 255, a))
            if rnd.random() < 0.08:
                d.line([x-6, y, x+6, y], fill=(255, 255, 255, 120))
                d.line([x, y-6, x, y+6], fill=(255, 255, 255, 120))
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    cy_, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)
    def rot(p):
        x, y, z = p[0], p[1] - CENTER_Y, p[2]
        x, z = x * cy_ + z * sy, -x * sy + z * cy_
        y, z = y * cp - z * sp, y * sp + z * cp
        return np.array([x, y, z])
    light = np.array([-0.45, 0.75, 0.85]); light /= np.linalg.norm(light)
    scale = size * 0.315
    cx = cy2 = size / 2
    d.ellipse([cx-size*0.20, size*0.915, cx+size*0.20, size*0.955], fill=(0, 0, 0, 130))
    tris = []
    for name, mat, (verts, norms, idx) in PARTS:
        base = np.array(MATERIALS[mat][0][:3])
        rv = [rot(v) for v in verts]
        rn = [rot(np.array(n) + [0, CENTER_Y, 0]) - rot([0, CENTER_Y, 0]) for n in norms]
        for i in range(0, len(idx), 3):
            a, b, c = idx[i], idx[i+1], idx[i+2]
            z = (rv[a][2] + rv[b][2] + rv[c][2]) / 3
            n = (rn[a] + rn[b] + rn[c]); n /= (np.linalg.norm(n) + 1e-9)
            if n[2] < -0.02:
                continue
            diff = max(0.0, float(np.dot(n, light)))
            rim = (1 - abs(n[2])) ** 3 * 0.16
            shade = 0.46 + 0.68 * diff
            col = np.clip(base * shade + rim * np.array([1.0, 0.75, 0.7]), 0, 1)
            pts = [(cx + rv[k][0] * scale, cy2 - rv[k][1] * scale) for k in (a, b, c)]
            tris.append((z, pts, tuple(int(v * 255) for v in col)))
    tris.sort(key=lambda t: t[0])
    for _, pts, col in tris:
        d.polygon(pts, fill=col)
    return img

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    glb = os.path.join(OUT, "model-alpha-3d-v2.glb")
    tris = write_glb(glb)
    print(f"GLB {glb} {os.path.getsize(glb)} bytes, {tris} tris, {len(PARTS)} parts")
    render(20, 5).save(os.path.join(OUT, "model-alpha-3d-v2-preview.png"))
    render(0, 3).save("/tmp/alpha-v2-front.png")
    strip = Image.new("RGB", (1800, 620), (10, 8, 24))
    for i, (yaw, pitch) in enumerate([(0, 3), (55, 6), (140, 6), (180, 3)]):
        strip.paste(render(yaw, pitch, size=600).resize((450, 450)), (i * 450, 85))
    strip.save(os.path.join(OUT, "model-alpha-3d-v2-views.png"))
    print("previews written")
