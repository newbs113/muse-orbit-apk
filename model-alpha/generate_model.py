#!/usr/bin/env python3
"""Procedural 3D model of Alpha (cute beige plush creature) -> GLB + preview.

Stage 2 Ruang Hampa manual model (Joe chose manual over Tripo/Meshy so the
model is fully his). Parts are named nodes (body, head, face, eyeL, eyeR,
blushL, blushR, mouth, armL, armR, legL, legR) so stage 3 rig/blendshape
work can build on them. The Android app mirrors these exact part parameters
in AlphaModel3D.java.

Outputs (goal files dir):
  model-alpha-3d.glb, model-alpha-3d-preview.png, model-alpha-3d-views.png
"""
import json, math, os, random, struct
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

OUT = os.path.expanduser("~/workspace/goals/pengembangan-muse-galaxy/files")

# Materials: name -> (baseColor RGBA linear-ish sRGB values, roughness, metallic)
MATERIALS = {
    "plush_cream": ((0.93, 0.87, 0.76, 1.0), 0.95, 0.0),
    "face_pale":   ((0.99, 0.93, 0.82, 1.0), 0.85, 0.0),
    "eye_black":   ((0.05, 0.05, 0.06, 1.0), 0.25, 0.0),
    "blush_pink":  ((0.98, 0.72, 0.70, 1.0), 0.9, 0.0),
    "mouth_dark":  ((0.25, 0.18, 0.16, 1.0), 0.6, 0.0),
}

def ellipsoid(center, radii, seg=40, rings=28):
    """UV ellipsoid. Returns verts, normals, indices."""
    cx, cy, cz = center; rx, ry, rz = radii
    verts, norms = [], []
    for i in range(rings + 1):
        phi = math.pi * i / rings
        for j in range(seg + 1):
            th = 2 * math.pi * j / seg
            x = rx * math.sin(phi) * math.cos(th)
            y = ry * math.cos(phi)
            z = rz * math.sin(phi) * math.sin(th)
            verts.append((cx + x, cy + y, cz + z))
            n = np.array([x / (rx * rx), y / (ry * ry), z / (rz * rz)])
            n /= (np.linalg.norm(n) + 1e-9)
            norms.append(tuple(n))
    idx = []
    for i in range(rings):
        for j in range(seg):
            a = i * (seg + 1) + j; b = a + seg + 1
            idx += [a, b, a + 1, b, b + 1, a + 1]
    return verts, norms, idx

def lathe(profile, zscale=0.84, seg=48):
    """Surface of revolution around Y. profile = [(y, r), ...] bottom->top,
    first/last r may be 0 for caps. Elliptical cross-section via zscale."""
    verts, norms = [], []
    # smooth profile normals from derivative
    for i, (y, r) in enumerate(profile):
        y0, r0 = profile[max(0, i - 1)]; y1, r1 = profile[min(len(profile) - 1, i + 1)]
        dy, dr = (y1 - y0), (r1 - r0)
        for j in range(seg + 1):
            th = 2 * math.pi * j / seg
            x, z = r * math.cos(th), r * zscale * math.sin(th)
            verts.append((x, y, z))
            n = np.array([dy * math.cos(th), -dr, dy * math.sin(th) / zscale])
            n /= (np.linalg.norm(n) + 1e-9)
            norms.append(tuple(n))
    idx = []
    for i in range(len(profile) - 1):
        for j in range(seg):
            a = i * (seg + 1) + j; b = a + seg + 1
            idx += [a, a + 1, b, b, a + 1, b + 1]
    return verts, norms, idx

def capsule(p0, p1, r0, r1=None, seg=28, rings=10):
    """Tapered capsule between two points (spherical caps)."""
    if r1 is None: r1 = r0
    a, b = np.array(p0, float), np.array(p1, float)
    axis = b - a; length = np.linalg.norm(axis); axis /= length
    helper = np.array([0, 0, 1.0]) if abs(axis[2]) < 0.9 else np.array([1.0, 0, 0])
    u = np.cross(axis, helper); u /= np.linalg.norm(u)
    v = np.cross(axis, u)
    verts, norms = [], []
    # rings from cap0 pole to cap1 pole: t in [0,1] along, angle from -axis..axis
    steps = []
    for i in range(rings + 1):  # cap at a: phi pi..pi/2
        steps.append((a, r0, math.pi - (math.pi / 2) * i / rings))
    for i in range(1, rings + 1):  # cap at b: phi pi/2..0
        steps.append((b, r1, (math.pi / 2) * (1 - i / rings)))
    for center, r, phi in steps:
        ring_c = center + axis * (r * math.cos(phi))
        ring_r = r * math.sin(phi)
        for j in range(seg + 1):
            th = 2 * math.pi * j / seg
            dirv = math.cos(th) * u + math.sin(th) * v
            p = ring_c + dirv * ring_r
            verts.append(tuple(p))
            n = (p - center) / (r + 1e-9) if phi not in (math.pi / 2,) else dirv
            # for the equator rings of each cap the sphere normal is dirv-ish;
            # blended normal below is good enough for plush shading
            nn = dirv * math.sin(phi) + axis * math.cos(phi)
            norms.append(tuple(nn / (np.linalg.norm(nn) + 1e-9)))
    idx = []
    rows = len(steps)
    for i in range(rows - 1):
        for j in range(seg):
            a0 = i * (seg + 1) + j; b0 = a0 + seg + 1
            idx += [a0, b0, a0 + 1, b0, b0 + 1, a0 + 1]
    return verts, norms, idx

def torus_arc(center, radius, tube, start_deg, end_deg, seg=24, tseg=10):
    """Arc in XY plane facing +Z (smile). Angles measured from +X axis."""
    cx, cy, cz = center
    verts, norms = [], []
    for i in range(seg + 1):
        a = math.radians(start_deg + (end_deg - start_deg) * i / seg)
        ring_c = np.array([cx + radius * math.cos(a), cy + radius * math.sin(a), cz])
        radial = np.array([math.cos(a), math.sin(a), 0.0])
        for j in range(tseg + 1):
            b = 2 * math.pi * j / tseg
            n = radial * math.cos(b) + np.array([0, 0, 1.0]) * math.sin(b)
            verts.append(tuple(ring_c + n * tube))
            norms.append(tuple(n))
    idx = []
    for i in range(seg):
        for j in range(tseg):
            a0 = i * (tseg + 1) + j; b0 = a0 + tseg + 1
            idx += [a0, b0, a0 + 1, b0, b0 + 1, a0 + 1]
    return verts, norms, idx

def merge(*parts):
    verts, norms, idx = [], [], []
    for v, n, i in parts:
        off = len(verts)
        verts += v; norms += n; idx += [k + off for k in i]
    return verts, norms, idx

# ---- Part definitions (mirrored in AlphaModel3D.java) ----
# Y up, total height ~1.95, front = +Z.
_PROFILE_CTRL = [(0.10, 0.0), (0.13, 0.32), (0.22, 0.48), (0.40, 0.58),
                 (0.68, 0.62), (0.95, 0.58), (1.16, 0.52), (1.32, 0.46),
                 (1.46, 0.38), (1.54, 0.0)]
def _smooth_profile(ctrl, samples=44):
    # Catmull-Rom through control points for a plush-smooth silhouette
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
    return out
BODY_PROFILE = _smooth_profile(_PROFILE_CTRL)
PARTS = [
    # name, material, geometry
    ("body",   "plush_cream", lathe(BODY_PROFILE, zscale=0.84, seg=64)),
    ("head",   "plush_cream", ellipsoid((0, 1.46, 0), (0.465, 0.465, 0.42), 48, 34)),
    ("face",   "face_pale",   ellipsoid((0, 1.46, 0.25), (0.355, 0.28, 0.20), 48, 34)),
    ("eyeL",   "eye_black",   ellipsoid((-0.16, 1.52, 0.43), (0.037, 0.042, 0.025), 24, 18)),
    ("eyeR",   "eye_black",   ellipsoid((0.16, 1.52, 0.43), (0.037, 0.042, 0.025), 24, 18)),
    ("blushL", "blush_pink",  ellipsoid((-0.24, 1.395, 0.40), (0.072, 0.052, 0.02), 24, 16)),
    ("blushR", "blush_pink",  ellipsoid((0.24, 1.395, 0.40), (0.072, 0.052, 0.02), 24, 16)),
    ("mouth",  "mouth_dark",  torus_arc((0, 1.465, 0.445), 0.05, 0.009, 205, 335)),
    ("armL",   "plush_cream", capsule((-0.52, 1.04, 0.0), (-0.69, 0.50, 0.05), 0.145, 0.115)),
    ("armR",   "plush_cream", capsule((0.52, 1.04, 0.0), (0.69, 0.50, 0.05), 0.145, 0.115)),
    ("legL",   "plush_cream", merge(
        capsule((-0.24, 0.34, 0.0), (-0.24, 0.10, 0.02), 0.165, 0.155),
        ellipsoid((-0.24, 0.06, 0.08), (0.155, 0.07, 0.20)))),
    ("legR",   "plush_cream", merge(
        capsule((0.24, 0.34, 0.0), (0.24, 0.10, 0.02), 0.165, 0.155),
        ellipsoid((0.24, 0.06, 0.08), (0.155, 0.07, 0.20)))),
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
                  "generator": "Muse Orbit procedural Alpha model (manual, stage 2)"},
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
def render(yaw_deg, pitch_deg, size=1100, bg=True):
    img = Image.new("RGB", (size, size), (10, 8, 24))
    d = ImageDraw.Draw(img, "RGBA")
    if bg:
        # nebula glows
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
        x, y, z = p[0], p[1] - 0.98, p[2]
        x, z = x * cy_ + z * sy, -x * sy + z * cy_
        y, z = y * cp - z * sp, y * sp + z * cp
        return np.array([x, y, z])
    light = np.array([-0.45, 0.75, 0.85]); light /= np.linalg.norm(light)
    scale = size * 0.40
    cx = cy2 = size / 2
    # ground shadow
    d.ellipse([cx-size*0.30, size*0.865, cx+size*0.30, size*0.925], fill=(0, 0, 0, 130))
    tris = []
    for name, mat, (verts, norms, idx) in PARTS:
        base = np.array(MATERIALS[mat][0][:3])
        rv = [rot(v) for v in verts]
        rn = [rot(np.array(n) + [0, 0.98, 0]) - rot([0, 0.98, 0]) for n in norms]
        for i in range(0, len(idx), 3):
            a, b, c = idx[i], idx[i+1], idx[i+2]
            z = (rv[a][2] + rv[b][2] + rv[c][2]) / 3
            n = (rn[a] + rn[b] + rn[c]); n /= (np.linalg.norm(n) + 1e-9)
            if n[2] < -0.02:  # backface-ish cull
                continue
            diff = max(0.0, float(np.dot(n, light)))
            rim = (1 - abs(n[2])) ** 3 * 0.18
            shade = 0.42 + 0.72 * diff
            col = np.clip(base * shade + rim * np.array([1.0, 0.75, 0.7]), 0, 1)
            pts = [(cx + rv[k][0] * scale, cy2 - rv[k][1] * scale) for k in (a, b, c)]
            tris.append((z, pts, tuple(int(v * 255) for v in col)))
    tris.sort(key=lambda t: t[0])
    for _, pts, col in tris:
        d.polygon(pts, fill=col)
    return img

if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    glb = os.path.join(OUT, "model-alpha-3d.glb")
    tris = write_glb(glb)
    print(f"GLB {glb} {os.path.getsize(glb)} bytes, {tris} tris, {len(PARTS)} parts")
    prev = render(22, 6)
    prev.save(os.path.join(OUT, "model-alpha-3d-preview.png"))
    strip = Image.new("RGB", (1800, 620), (10, 8, 24))
    for i, (yaw, pitch) in enumerate([(0, 4), (55, 8), (140, 8), (180, 4)]):
        strip.paste(render(yaw, pitch, size=600).resize((450, 450)), (i * 450, 85))
    strip.save(os.path.join(OUT, "model-alpha-3d-views.png"))
    print("previews written")
