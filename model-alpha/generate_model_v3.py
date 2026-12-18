#!/usr/bin/env python3
"""Procedural 3D model of Alpha v3 -> GLB + previews.

Refinement of v2 after Joe asked for a smoother model much closer to
Alpha's live avatar in posture and body structure.  Measured from
avatar-alpha-live-sumber-3d.png: about 5.3 heads tall, small oval head
with tapered chin, narrow shoulders, defined waist, hips a little
wider than the waist, long slim legs (hip-to-foot is roughly half the
height), thin arms close to the body, flat center-part silver hair
sheets, fitted black high-collar sleeveless top/shorts/gloves and slim
thigh-high boots.  Higher segment counts and smooth normals throughout
so no low-poly facets show.  Named nodes per part for stage-3 rigging;
AlphaModel3D.java mirrors these parameters.  v1/v2 files are kept.

Outputs: model-alpha-3d-v3.glb, -preview.png, -compare.png, -views.png
"""
import json, math, os, random, struct, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from generate_model import ellipsoid, capsule, torus_arc, merge

OUT = os.path.expanduser("~/workspace/goals/pengembangan-muse-galaxy/files")
REF = os.path.join(OUT, "avatar-alpha-live-sumber-3d.png")

MATERIALS = {
    "skin":        ((0.985, 0.875, 0.79, 1.0), 0.72, 0.0),
    "hair_silver": ((0.82, 0.85, 0.90, 1.0), 0.42, 0.04),
    "hair_shadow": ((0.64, 0.68, 0.76, 1.0), 0.58, 0.0),
    "cloth_black": ((0.070, 0.070, 0.085, 1.0), 0.78, 0.0),
    "boot_black":  ((0.055, 0.055, 0.070, 1.0), 0.30, 0.08),
    "eye_dark":    ((0.10, 0.07, 0.08, 1.0), 0.18, 0.0),
    "eye_white":   ((1.0, 1.0, 1.0, 1.0), 0.22, 0.0),
    "brow_gray":   ((0.40, 0.41, 0.45, 1.0), 0.8, 0.0),
    "seam_dark":   ((0.16, 0.16, 0.18, 1.0), 0.8, 0.0),
    "blush_pink":  ((0.98, 0.76, 0.72, 1.0), 0.9, 0.0),
    "mouth_dark":  ((0.45, 0.27, 0.25, 1.0), 0.6, 0.0),
    "metal_stud":  ((0.48, 0.46, 0.42, 1.0), 0.4, 0.8),
}

# ---------------------------------------------------------------- geometry
def _catmull(ctrl, samples):
    """Smooth-interpolate rows of floats (Catmull-Rom per column)."""
    pts = [ctrl[0]] + list(ctrl) + [ctrl[-1]]
    out = []
    for i in range(len(ctrl) - 1):
        p0, p1, p2, p3 = pts[i], pts[i+1], pts[i+2], pts[i+3]
        n = max(2, samples // (len(ctrl) - 1))
        for k in range(n):
            t = k / n; t2, t3 = t*t, t*t*t
            out.append(tuple(
                0.5*((2*p1[c]) + (-p0[c]+p2[c])*t
                     + (2*p0[c]-5*p1[c]+4*p2[c]-p3[c])*t2
                     + (-p0[c]+3*p1[c]-3*p2[c]+p3[c])*t3)
                for c in range(len(p1))))
    out.append(ctrl[-1])
    return out

def loft(ctrl, seg=48, samples=40):
    """Elliptical loft along Y. ctrl rows: (y, cx, cz, rx, rz), bottom->top.
    End rows may use rx=rz=0 for a pointed/closed tip."""
    rows = _catmull(ctrl, samples)
    verts, norms = [], []
    for i, (y, cx, cz, rx, rz) in enumerate(rows):
        rx, rz = max(rx, 0.0), max(rz, 0.0)
        y0 = rows[max(0, i-1)]; y1 = rows[min(len(rows)-1, i+1)]
        dy = y1[0] - y0[0]
        drx = y1[3] - y0[3]; drz = y1[4] - y0[4]
        for j in range(seg + 1):
            th = 2 * math.pi * j / seg
            co, si = math.cos(th), math.sin(th)
            verts.append((cx + rx * co, y, cz + rz * si))
            n = np.array([dy * co / max(rx, 1e-4), -(drx * co*co + drz * si*si),
                          dy * si / max(rz, 1e-4)])
            if rx < 1e-4 and rz < 1e-4:
                n = np.array([0.0, 1.0 if i else -1.0, 0.0])
            n /= (np.linalg.norm(n) + 1e-9)
            norms.append(tuple(n))
    idx = []
    for i in range(len(rows) - 1):
        for j in range(seg):
            a = i * (seg + 1) + j; b = a + seg + 1
            idx += [a, a + 1, b, b, a + 1, b + 1]
    return verts, norms, idx

def tube(ctrl, seg=32, samples=34):
    """Swept elliptical tube. ctrl rows: (x, y, z, rx, rz) along the path,
    cross-section in the XZ-ish plane (paths here are near-vertical)."""
    rows = _catmull(ctrl, samples)
    verts, norms = [], []
    for i, (x, y, z, rx, rz) in enumerate(rows):
        rx, rz = max(rx, 0.0), max(rz, 0.0)
        for j in range(seg + 1):
            th = 2 * math.pi * j / seg
            co, si = math.cos(th), math.sin(th)
            verts.append((x + rx * co, y, z + rz * si))
            n = np.array([co / max(rx, 1e-4), 0.0, si / max(rz, 1e-4)])
            if rx < 1e-4 and rz < 1e-4:
                n = np.array([0.0, -1.0, 0.0])
            n /= (np.linalg.norm(n) + 1e-9)
            norms.append(tuple(n))
    idx = []
    for i in range(len(rows) - 1):
        for j in range(seg):
            a = i * (seg + 1) + j; b = a + seg + 1
            idx += [a, b, a + 1, b, b + 1, a + 1]
    return verts, norms, idx

def transform(mesh, rot_z=0.0, rot_x=0.0, around=(0, 0, 0)):
    verts, norms, idx = mesh
    cz, sz = math.cos(rot_z), math.sin(rot_z)
    cx, sx = math.cos(rot_x), math.sin(rot_x)
    def xf(p, is_norm=False):
        x, y, z = (p[0]-around[0], p[1]-around[1], p[2]-around[2]) \
            if not is_norm else p
        x, y = x*cz - y*sz, x*sz + y*cz
        y, z = y*cx - z*sx, y*sx + z*cx
        if not is_norm:
            return (x+around[0], y+around[1], z+around[2])
        return (x, y, z)
    return ([xf(v) for v in verts], [xf(n, True) for n in norms], idx)

def head_mesh():
    """Oval head, tapered jaw/chin, slightly flattened face plane."""
    verts, norms, idx = ellipsoid((0, 2.86, 0), (0.218, 0.318, 0.208), 56, 42)
    out_v, out_n = [], []
    for (x, y, z), n in zip(verts, norms):
        t = (y - 2.86) / 0.318            # -1 chin .. +1 crown
        if t < 0:                          # taper jaw toward chin
            k = 1.0 + 0.88 * t * t * (1.0 if t > -0.85 else 0.55)
            x *= k; z *= (1.0 + 0.18 * t * t)
        if t < 0:
            y = 2.86 + (y - 2.86) * 0.94   # shorter, tapered jaw
        if z > 0.10:                       # gentle face plane
            z = 0.10 + (z - 0.10) * 0.88
        out_v.append((x, y, z)); out_n.append(n)
    ears = merge(ellipsoid((-0.238, 2.88, 0.015), (0.032, 0.055, 0.040), 24, 18),
                 ellipsoid((0.238, 2.88, 0.015), (0.032, 0.055, 0.040), 24, 18))
    return merge((out_v, out_n, idx), ears)

def hair_cap():
    """Center-part cap hugging the skull; front hairline arched up at
    the center parting so the forehead reads oval, not a straight fringe."""
    verts, norms, idx = ellipsoid((0, 2.975, -0.085), (0.256, 0.295, 0.230), 56, 42)
    out = []
    for (x, y, z) in verts:
        if z > 0.04 and y < 3.08:
            arch = max(0.0, 1.0 - (x / 0.24) ** 2)
            y += 0.12 * arch * min(1.0, (3.08 - y) / 0.18)
        out.append((x, y, z))
    return out, norms, idx

def strand(x, y0, y1, z, r=0.006):
    return tube([(x, y1, z, 0.0, 0.0), (x, (y0+y1)/2, z + 0.004, r, r*0.6),
                 (x, y0, z, 0.0, 0.0)], seg=10, samples=20)

# ------------------------------------------------------------------- parts
# Total height ~3.25 (hair crown), chin 2.58, shoulder 2.40, waist 1.98,
# hip 1.74, shorts hem 1.50, boot top 1.08, feet 0.  Front = +Z.
def _mirror(rows):
    return [(-x, y, z, rx, rz) for (x, y, z, rx, rz) in rows]

ARM = [(0.328, 1.62, 0.030, 0.0, 0.0), (0.330, 1.68, 0.028, 0.042, 0.040),
       (0.316, 1.96, 0.018, 0.052, 0.050), (0.282, 2.20, 0.008, 0.060, 0.057),
       (0.242, 2.38, 0.0, 0.066, 0.062), (0.215, 2.47, 0.0, 0.0, 0.0)]
GLOVE = [(0.330, 1.40, 0.038, 0.0, 0.0), (0.332, 1.47, 0.036, 0.050, 0.045),
         (0.331, 1.60, 0.032, 0.054, 0.049), (0.330, 1.70, 0.030, 0.048, 0.045),
         (0.330, 1.76, 0.030, 0.0, 0.0)]
THUMB = [(0.294, 1.41, 0.064, 0.0, 0.0), (0.298, 1.50, 0.068, 0.022, 0.020),
         (0.308, 1.59, 0.062, 0.0, 0.0)]
LEG = [(0.115, 1.00, 0.005, 0.0, 0.0), (0.115, 1.08, 0.005, 0.070, 0.065),
       (0.113, 1.30, 0.002, 0.086, 0.079), (0.111, 1.52, 0.0, 0.096, 0.087),
       (0.109, 1.68, 0.0, 0.0, 0.0)]
BOOT = [(0.115, 0.10, 0.010, 0.0, 0.0), (0.115, 0.16, 0.010, 0.058, 0.058),
        (0.115, 0.42, 0.008, 0.066, 0.068), (0.115, 0.72, 0.006, 0.079, 0.081),
        (0.115, 0.98, 0.005, 0.083, 0.083), (0.115, 1.10, 0.005, 0.087, 0.087),
        (0.115, 1.16, 0.005, 0.0, 0.0)]
LOCK = [(0.248, 1.92, 0.045, 0.0, 0.0), (0.246, 2.10, 0.050, 0.048, 0.034),
        (0.244, 2.45, 0.055, 0.060, 0.042), (0.240, 2.80, 0.045, 0.064, 0.046),
        (0.218, 3.05, 0.010, 0.055, 0.044), (0.170, 3.18, -0.020, 0.0, 0.0)]

PARTS = [
    # long flat back-hair sheet to the hips + pointed strand tips
    ("hairBack", "hair_silver", merge(
        loft([(1.58, 0, -0.155, 0.0, 0.0), (1.72, 0, -0.160, 0.235, 0.080),
              (2.10, 0, -0.165, 0.275, 0.090), (2.55, 0, -0.150, 0.282, 0.100),
              (2.95, 0, -0.115, 0.265, 0.110), (3.22, 0, -0.060, 0.0, 0.0)]),
        tube([(-0.17, 1.52, -0.15, 0.0, 0.0), (-0.185, 1.78, -0.16, 0.055, 0.035),
              (-0.19, 2.05, -0.165, 0.0, 0.0)], seg=28),
        tube([(0.17, 1.52, -0.15, 0.0, 0.0), (0.185, 1.78, -0.16, 0.055, 0.035),
              (0.19, 2.05, -0.165, 0.0, 0.0)], seg=28))),
    ("hairStrandsBack", "hair_shadow", merge(
        strand(-0.13, 1.80, 3.05, -0.245), strand(-0.045, 1.72, 3.12, -0.252),
        strand(0.045, 1.72, 3.12, -0.252), strand(0.13, 1.80, 3.05, -0.245))),
    ("legL", "skin", tube(_mirror(LEG), seg=48)),
    ("legR", "skin", tube(LEG, seg=48)),
    ("bootL", "boot_black", merge(
        tube(_mirror(BOOT), seg=52),
        ellipsoid((-0.115, 0.055, 0.095), (0.084, 0.052, 0.185), 36, 24))),
    ("bootR", "boot_black", merge(
        tube(BOOT, seg=52),
        ellipsoid((0.115, 0.055, 0.095), (0.084, 0.052, 0.185), 36, 24))),
    # fitted shorts: hip curve + two leg openings
    ("shorts", "cloth_black", merge(
        loft([(1.46, 0, 0, 0.0, 0.0), (1.52, 0, 0, 0.225, 0.138),
              (1.66, 0, 0, 0.248, 0.150), (1.80, 0, 0, 0.230, 0.142),
              (1.90, 0, 0, 0.200, 0.128), (1.94, 0, 0, 0.0, 0.0)]),
        tube([( -0.104, 1.44, 0, 0.0, 0.0), (-0.111, 1.52, 0, 0.108, 0.097),
              (-0.110, 1.66, 0, 0.114, 0.103), (-0.102, 1.76, 0, 0.0, 0.0)], seg=48),
        tube([(0.104, 1.44, 0, 0.0, 0.0), (0.111, 1.52, 0, 0.108, 0.097),
              (0.110, 1.66, 0, 0.114, 0.103), (0.102, 1.76, 0, 0.0, 0.0)], seg=48))),
    # fitted sleeveless top: hip -> narrow waist -> chest -> shoulder slope
    ("torso", "cloth_black", loft(
        [(1.72, 0, 0, 0.0, 0.0), (1.80, 0, 0, 0.216, 0.132),
         (1.96, 0, 0, 0.178, 0.114), (2.08, 0, 0, 0.174, 0.112),
         (2.22, 0, 0, 0.204, 0.128), (2.36, 0, 0, 0.218, 0.130),
         (2.46, 0, 0, 0.182, 0.114), (2.54, 0, 0, 0.095, 0.075),
         (2.57, 0, 0, 0.0, 0.0)])),
    ("collar", "cloth_black", loft(
        [(2.40, 0, 0, 0.0, 0.0), (2.44, 0, 0, 0.098, 0.082),
         (2.52, 0, 0, 0.090, 0.076), (2.59, 0, 0, 0.084, 0.072),
         (2.62, 0, 0, 0.0, 0.0)], seg=56, samples=40)),
    ("seam", "seam_dark",
        tube([(0, 1.86, 0.118, 0.004, 0.003), (0, 2.15, 0.112, 0.004, 0.003),
              (0, 2.48, 0.096, 0.004, 0.003)], seg=10, samples=24)),
    ("studs", "metal_stud", merge(
        ellipsoid((-0.150, 2.40, 0.092), (0.011, 0.011, 0.008), 20, 14),
        ellipsoid((0.150, 2.40, 0.092), (0.011, 0.011, 0.008), 20, 14),
        ellipsoid((-0.158, 2.28, 0.096), (0.010, 0.010, 0.007), 20, 14),
        ellipsoid((0.158, 2.28, 0.096), (0.010, 0.010, 0.007), 20, 14),
        ellipsoid((-0.165, 1.86, 0.104), (0.010, 0.010, 0.007), 20, 14),
        ellipsoid((0.165, 1.86, 0.104), (0.010, 0.010, 0.007), 20, 14))),
    ("armL", "skin", tube(_mirror(ARM), seg=44)),
    ("armR", "skin", tube(ARM, seg=44)),
    ("gloveL", "cloth_black", merge(tube(_mirror(GLOVE), seg=40),
                                    tube(_mirror(THUMB), seg=24))),
    ("gloveR", "cloth_black", merge(tube(GLOVE, seg=40), tube(THUMB, seg=24))),
    ("neck", "skin", tube([(0, 2.46, 0, 0.0, 0.0), (0, 2.54, 0, 0.056, 0.052),
                           (0, 2.68, 0.005, 0.052, 0.050), (0, 2.74, 0.005, 0.0, 0.0)],
                          seg=40)),
    ("head", "skin", head_mesh()),
    ("hairCap", "hair_silver", hair_cap()),
    ("hairLockL", "hair_silver", tube(_mirror(LOCK), seg=44)),
    ("hairLockR", "hair_silver", tube(LOCK, seg=44)),
    ("hairStrandsFront", "hair_shadow", merge(
        strand(-0.248, 2.05, 2.95, 0.098, 0.005), strand(0.248, 2.05, 2.95, 0.098, 0.005))),
    # face: thin straight gray brows, oval dark eyes low on the face
    ("browL", "brow_gray", capsule((-0.148, 2.958, 0.172), (-0.032, 2.968, 0.200),
                                   0.017, 0.015, seg=24, rings=8)),
    ("browR", "brow_gray", capsule((0.032, 2.968, 0.200), (0.148, 2.958, 0.172),
                                   0.015, 0.017, seg=24, rings=8)),
    ("eyeL", "eye_dark", ellipsoid((-0.088, 2.872, 0.190), (0.024, 0.032, 0.017), 32, 24)),
    ("eyeR", "eye_dark", ellipsoid((0.088, 2.872, 0.190), (0.024, 0.032, 0.017), 32, 24)),
    ("eyeHiL", "eye_white", ellipsoid((-0.098, 2.889, 0.208), (0.008, 0.011, 0.005), 18, 12)),
    ("eyeHiR", "eye_white", ellipsoid((0.078, 2.889, 0.208), (0.008, 0.011, 0.005), 18, 12)),
    ("nose", "skin", ellipsoid((0, 2.815, 0.196), (0.013, 0.021, 0.016), 24, 18)),
    ("mouth", "mouth_dark", torus_arc((0, 2.738, 0.184), 0.021, 0.0048, 215, 325, seg=28, tseg=12)),
    ("blushL", "blush_pink", ellipsoid((-0.136, 2.785, 0.164), (0.034, 0.019, 0.011), 24, 18)),
    ("blushR", "blush_pink", ellipsoid((0.136, 2.785, 0.164), (0.034, 0.019, 0.011), 24, 18)),
]

def write_glb(path):
    bin_chunks, buffer_views, accessors, meshes, nodes = [], [], [], [], []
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
    gltf = {"asset": {"version": "2.0",
                      "generator": "Muse Orbit procedural Alpha model v3 (manual, refined likeness)"},
            "scene": 0,
            "scenes": [{"name": "Alpha", "nodes": list(range(len(nodes)))}],
            "nodes": nodes, "meshes": meshes,
            "materials": [{"name": n, "pbrMetallicRoughness": {
                "baseColorFactor": list(c), "roughnessFactor": r,
                "metallicFactor": m}} for n, (c, r, m) in MATERIALS.items()],
            "accessors": accessors, "bufferViews": buffer_views,
            "buffers": [{"byteLength": offset}]}
    js = json.dumps(gltf).encode(); js += b" " * ((-len(js)) % 4)
    bin_data = b"".join(bin_chunks)
    total = 12 + 8 + len(js) + 8 + len(bin_data)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(js), 0x4E4F534A)); f.write(js)
        f.write(struct.pack("<II", len(bin_data), 0x004E4942)); f.write(bin_data)
    return total_tris

# ------------------------------------------------------------- preview render
CENTER_Y = 1.62
def render(yaw_deg, pitch_deg, w=900, h=1150, bg=True, ss=2):
    """Supersampled painter render of the real geometry (smooth shading)."""
    W, H = w * ss, h * ss
    img = Image.new("RGB", (W, H), (10, 8, 24))
    if bg:
        glow = Image.new("RGB", (W, H), (0, 0, 0))
        gd = ImageDraw.Draw(glow)
        gd.ellipse([W*0.02, H*0.0, W*0.72, H*0.45], fill=(66, 13, 25))
        gd.ellipse([W*0.42, H*0.32, W*1.05, H*0.92], fill=(15, 17, 60))
        glow = glow.filter(ImageFilter.GaussianBlur(90 * ss))
        img = Image.fromarray(np.clip(np.array(img, int) + np.array(glow, int),
                                      0, 255).astype(np.uint8))
        d = ImageDraw.Draw(img, "RGBA")
        rnd = random.Random(42)
        for _ in range(300):
            x, y = rnd.uniform(0, W), rnd.uniform(0, H)
            r = rnd.choice([1, 1, 2]) * ss; a = rnd.randint(80, 255)
            d.ellipse([x-r, y-r, x+r, y+r], fill=(255, 255, 255, a))
            if rnd.random() < 0.07:
                d.line([x-6*ss, y, x+6*ss, y], fill=(255, 255, 255, 110))
                d.line([x, y-6*ss, x, y+6*ss], fill=(255, 255, 255, 110))
    d = ImageDraw.Draw(img, "RGBA")
    yaw, pitch = math.radians(yaw_deg), math.radians(pitch_deg)
    cy_, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)
    def rot(p):
        x, y, z = p[0], p[1] - CENTER_Y, p[2]
        x, z = x * cy_ + z * sy, -x * sy + z * cy_
        y, z = y * cp - z * sp, y * sp + z * cp
        return (x, y, z)
    light = np.array([-0.45, 0.75, 0.85]); light /= np.linalg.norm(light)
    scale = H * 0.285
    cx, cy2 = W / 2, H / 2
    d.ellipse([cx-W*0.17, H*0.952, cx+W*0.17, H*0.978], fill=(0, 0, 0, 130))
    tris = []
    for name, mat, (verts, norms, idx) in PARTS:
        base = np.array(MATERIALS[mat][0][:3])
        rv = [rot(v) for v in verts]
        rn = [rot((n[0], n[1] + CENTER_Y, n[2])) for n in norms]
        rn = [(a[0], a[1] - 0, a[2]) for a in rn]
        # normals: rotate direction only (undo center offset effect on y)
        rn = []
        for n in norms:
            x, y, z = n
            x, z = x * cy_ + z * sy, -x * sy + z * cy_
            y, z = y * cp - z * sp, y * sp + z * cp
            rn.append((x, y, z))
        for i in range(0, len(idx), 3):
            a, b, c = idx[i], idx[i+1], idx[i+2]
            z = (rv[a][2] + rv[b][2] + rv[c][2]) / 3
            nx = rn[a][0] + rn[b][0] + rn[c][0]
            ny = rn[a][1] + rn[b][1] + rn[c][1]
            nz = rn[a][2] + rn[b][2] + rn[c][2]
            ln = math.sqrt(nx*nx + ny*ny + nz*nz) + 1e-9
            nx, ny, nz = nx/ln, ny/ln, nz/ln
            if nz < -0.02:
                continue
            diff = max(0.0, nx*light[0] + ny*light[1] + nz*light[2])
            wrap = min(1.0, max(0.0, (nx*light[0] + ny*light[1]
                                      + nz*light[2] + 0.55) / 1.55))
            rim = (1 - abs(nz)) ** 3 * 0.15
            shade = 0.44 + 0.64 * wrap
            col = np.clip(base * shade + rim * np.array([1.0, 0.75, 0.7]), 0, 1)
            pts = [(cx + rv[k][0] * scale, cy2 - rv[k][1] * scale)
                   for k in (a, b, c)]
            tris.append((z, pts, tuple(int(v * 255) for v in col)))
    tris.sort(key=lambda t: t[0])
    for _, pts, col in tris:
        d.polygon(pts, fill=col)
    return img.resize((w, h), Image.LANCZOS)

def compare_image():
    """Reference crop (left) vs model front (right), same character height."""
    ref = Image.open(REF).convert("RGB")
    # character bbox in the 825x2025 crop (hair crown -> shoe soles)
    char = ref.crop((150, 95, 675, 1915))
    H = 1150
    char = char.resize((int(char.width * H / char.height), H), Image.LANCZOS)
    model = render(0, 2, w=560, h=H)
    out = Image.new("RGB", (char.width + model.width + 24, H), (18, 14, 34))
    out.paste(char, (0, 0)); out.paste(model, (char.width + 24, 0))
    return out

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    glb = os.path.join(OUT, "model-alpha-3d-v3.glb")
    tris = write_glb(glb)
    print(f"GLB {glb} {os.path.getsize(glb)} bytes, {tris} tris, {len(PARTS)} parts")
    render(18, 4, w=900, h=1150).save(os.path.join(OUT, "model-alpha-3d-v3-preview.png"))
    compare_image().save(os.path.join(OUT, "model-alpha-3d-v3-compare.png"))
    strip = Image.new("RGB", (1800, 700), (10, 8, 24))
    for i, (yaw, pitch) in enumerate([(0, 3), (55, 6), (140, 6), (180, 3)]):
        strip.paste(render(yaw, pitch, w=450, h=640), (i * 450, 30))
    strip.save(os.path.join(OUT, "model-alpha-3d-v3-views.png"))
    print("previews written")
