"""Builds the placeholder 3D scenes for Bodhi's meditation view.

Everything is generated: low-poly, flat-shaded meshes with per-face colours,
written as .glb files into the app's assets. Real art can replace any file
later with a model of the same name.

    python tools/bodhi3d/make_scenes.py

Outputs (app/src/main/assets/bodhi3d/):
    island_<element>.glb   floating island with that element's terrain
    sky_<element>.glb      inside-out sky dome with stars/embers/clouds
    rock_<element>.glb     small floating rock that orbits the island
    bodhi.glb              seated Bodhi placeholder
    flame.glb              floating flame (fire ranks)
"""
import json
import math
import os
import random
import struct
import sys

import numpy as np

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "app", "src", "main", "assets", "bodhi3d")


def hexc(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) / 255.0 for i in (0, 2, 4)])


def srgb_to_linear(c):
    c = np.clip(c, 0, 1)
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


class Mesh:
    """Flat-shaded triangles with one colour each, split into lit and glowing."""

    def __init__(self):
        self.tris = {"lit": [], "glow": []}

    def tri(self, a, b, c, color, glow=False):
        self.tris["glow" if glow else "lit"].append((np.array(a, float), np.array(b, float), np.array(c, float), np.array(color, float)))

    def quad(self, a, b, c, d, color, glow=False):
        self.tri(a, b, c, color, glow)
        self.tri(a, c, d, color, glow)

    def add_sphere(self, center, scale, color, subdiv=2, glow=False, jitter=0.0, rng=None, shade=None):
        verts, faces = icosphere(subdiv)
        if jitter and rng is not None:
            verts = verts * (1 + rng.uniform(-jitter, jitter, (len(verts), 1)))
        verts = verts * np.array(scale) + np.array(center)
        for f in faces:
            col = color
            if shade is not None:
                col = shade(verts[list(f)].mean(axis=0))
            self.tri(verts[f[0]], verts[f[1]], verts[f[2]], col, glow)

    def add(self, other):
        for k in self.tris:
            self.tris[k].extend(other.tris[k])


def icosphere(subdiv):
    t = (1 + 5 ** 0.5) / 2
    v = [(-1, t, 0), (1, t, 0), (-1, -t, 0), (1, -t, 0), (0, -1, t), (0, 1, t), (0, -1, -t), (0, 1, -t),
         (t, 0, -1), (t, 0, 1), (-t, 0, -1), (-t, 0, 1)]
    verts = [np.array(p, float) / np.linalg.norm(p) for p in v]
    faces = [(0, 11, 5), (0, 5, 1), (0, 1, 7), (0, 7, 10), (0, 10, 11), (1, 5, 9), (5, 11, 4), (11, 10, 2), (10, 7, 6),
             (7, 1, 8), (3, 9, 4), (3, 4, 2), (3, 2, 6), (3, 6, 8), (3, 8, 9), (4, 9, 5), (2, 4, 11), (6, 2, 10),
             (8, 6, 7), (9, 8, 1)]
    for _ in range(subdiv):
        cache, nf = {}, []

        def mid(a, b):
            key = (min(a, b), max(a, b))
            if key not in cache:
                m = verts[a] + verts[b]
                verts.append(m / np.linalg.norm(m))
                cache[key] = len(verts) - 1
            return cache[key]

        for a, b, c in faces:
            ab, bc, ca = mid(a, b), mid(b, c), mid(c, a)
            nf += [(a, ab, ca), (b, bc, ab), (c, ca, bc), (ab, bc, ca)]
        faces = nf
    return np.array(verts), faces


# ---------------------------------------------------------------- glb writer

def write_glb(path, mesh, double_sided=False):
    buf = bytearray()
    accessors, views, prims = [], [], []
    materials = [
        {"name": "lit", "pbrMetallicRoughness": {"baseColorFactor": [1, 1, 1, 1], "metallicFactor": 0.0, "roughnessFactor": 0.92},
         "doubleSided": double_sided},
        {"name": "glow", "pbrMetallicRoughness": {"baseColorFactor": [1, 1, 1, 1], "metallicFactor": 0.0, "roughnessFactor": 1.0},
         "extensions": {"KHR_materials_unlit": {}}, "doubleSided": double_sided},
    ]

    def add_view(data, target=34962):
        nonlocal buf
        while len(buf) % 4:
            buf.append(0)
        off = len(buf)
        buf += data
        views.append({"buffer": 0, "byteOffset": off, "byteLength": len(data), "target": target})
        return len(views) - 1

    for mi, kind in enumerate(("lit", "glow")):
        tris = mesh.tris[kind]
        if not tris:
            continue
        pos = np.zeros((len(tris) * 3, 3), np.float32)
        nor = np.zeros_like(pos)
        col = np.zeros((len(tris) * 3, 4), np.float32)
        for i, (a, b, c, color) in enumerate(tris):
            n = np.cross(b - a, c - a)
            ln = np.linalg.norm(n)
            n = n / ln if ln > 1e-12 else np.array([0, 1, 0])
            pos[i * 3:i * 3 + 3] = (a, b, c)
            nor[i * 3:i * 3 + 3] = n
            col[i * 3:i * 3 + 3, :3] = srgb_to_linear(color)
            col[i * 3:i * 3 + 3, 3] = 1
        attrs = {}
        for name, arr, typ in (("POSITION", pos, "VEC3"), ("NORMAL", nor, "VEC3"), ("COLOR_0", col, "VEC4")):
            v = add_view(arr.tobytes())
            acc = {"bufferView": v, "componentType": 5126, "count": len(arr), "type": typ}
            if name == "POSITION":
                acc["min"] = pos.min(axis=0).tolist()
                acc["max"] = pos.max(axis=0).tolist()
            accessors.append(acc)
            attrs[name] = len(accessors) - 1
        prims.append({"attributes": attrs, "material": mi, "mode": 4})

    gltf = {
        "asset": {"version": "2.0", "generator": "zen-mode make_scenes.py"},
        "extensionsUsed": ["KHR_materials_unlit"],
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"mesh": 0}],
        "meshes": [{"primitives": prims}], "materials": materials,
        "accessors": accessors, "bufferViews": views, "buffers": [{"byteLength": len(buf)}],
    }
    js = json.dumps(gltf, separators=(",", ":")).encode()
    js += b" " * ((4 - len(js) % 4) % 4)
    while len(buf) % 4:
        buf.append(0)
    total = 12 + 8 + len(js) + 8 + len(buf)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(js), 0x4E4F534A) + js)
        f.write(struct.pack("<II", len(buf), 0x004E4942) + bytes(buf))
    print(f"  {os.path.basename(path):22s} {len(mesh.tris['lit']) + len(mesh.tris['glow']):6d} tris  {total / 1024:7.1f} KB")


# ---------------------------------------------------------------- noise

class Noise:
    def __init__(self, seed):
        r = np.random.default_rng(seed)
        self.waves = [(r.uniform(0.6, 3.5), r.uniform(0, 2 * math.pi), r.uniform(0, 2 * math.pi), r.uniform(0.3, 1.0)) for _ in range(9)]

    def __call__(self, x, z):
        s = 0.0
        for f, a, p, amp in self.waves:
            s += amp * math.sin(f * (x * math.cos(a) + z * math.sin(a)) + p)
        return s / 3.0


def jitter_color(c, rng, amt=0.06):
    return np.clip(c * (1 + rng.uniform(-amt, amt)), 0, 1)


# ---------------------------------------------------------------- island

STYLES = {
    "novice": dict(
        top=[hexc("#6fae5c"), hexc("#8cc46e"), hexc("#a9d483")], under=[hexc("#8a6a4f"), hexc("#6e5440"), hexc("#54402f")],
        rough=0.07, edge_drop=0.12, depth=1.7,
    ),
    "earth": dict(
        top=[hexc("#8d8a80"), hexc("#a39e91"), hexc("#7b776d")], under=[hexc("#6f655a"), hexc("#5a5148"), hexc("#463f38")],
        rough=0.13, edge_drop=0.18, depth=2.0,
    ),
    "fire": dict(
        top=[hexc("#3a302c"), hexc("#4a3b34"), hexc("#2c2421")], under=[hexc("#3b2f2a"), hexc("#2a211e"), hexc("#1d1715")],
        rough=0.10, edge_drop=0.16, depth=2.1,
    ),
}

R_TOP = 1.35
SEAT = np.array([0.0, 0.0, 0.25])   # where Bodhi sits (x, -, z); height comes from the terrain


def island(element, seed):
    st = STYLES[element]
    rng = np.random.default_rng(seed)
    noise = Noise(seed)
    m = Mesh()
    segs, rings = 36, 9
    edge_r = [R_TOP * (1 + 0.12 * math.sin(3 * a + seed) + 0.07 * math.sin(7 * a + 2 * seed) + rng.uniform(-0.04, 0.04))
              for a in np.linspace(0, 2 * math.pi, segs, endpoint=False)]

    def height(x, z):
        d_seat = math.hypot(x - SEAT[0], z - SEAT[2])
        h = st["rough"] * noise(x * 1.6, z * 1.6)
        h *= min(1.0, d_seat / 0.45)  # a level spot to sit on
        return h

    # top surface: polar grid
    grid = []
    for ri in range(rings + 1):
        t = ri / rings
        row = []
        for si in range(segs):
            a = 2 * math.pi * si / segs
            r = edge_r[si] * t
            x, z = r * math.cos(a), r * math.sin(a)
            y = height(x, z) - st["edge_drop"] * max(0, t - 0.75) / 0.25
            row.append(np.array([x, y, z]))
        grid.append(row)

    def top_color(p):
        k = int(np.clip((p[1] / (st["rough"] * 2) + 0.5) * 3, 0, 2))
        return jitter_color(st["top"][k], rng)

    for ri in range(rings):
        for si in range(segs):
            sj = (si + 1) % segs
            a, b, c, d = grid[ri][si], grid[ri][sj], grid[ri + 1][sj], grid[ri + 1][si]
            if ri == 0:
                m.tri(a, c, d, top_color((a + c + d) / 3))
            else:
                m.tri(a, b, c, top_color((a + b + c) / 3))
                m.tri(a, c, d, top_color((a + c + d) / 3))

    # underside: a jagged cone hanging down to a point
    layers = [grid[rings]]
    n_under = 7
    for li in range(1, n_under + 1):
        t = li / n_under
        row = []
        for si in range(segs):
            a = 2 * math.pi * si / segs + rng.uniform(-0.04, 0.04)
            r = edge_r[si] * (1 - t) ** 1.25 * (1 + rng.uniform(-0.16, 0.12)) + 0.02
            y = -0.12 - st["depth"] * t ** 0.95 + rng.uniform(-0.08, 0.08)
            row.append(np.array([r * math.cos(a), y, r * math.sin(a)]))
        layers.append(row)
    tip = np.array([rng.uniform(-0.1, 0.1), -0.12 - st["depth"] - 0.25, rng.uniform(-0.1, 0.1)])
    for li in range(n_under):
        t = li / n_under
        base = st["under"][min(2, int(t * 3))]
        for si in range(segs):
            sj = (si + 1) % segs
            a, b, c, d = layers[li][si], layers[li][sj], layers[li + 1][sj], layers[li + 1][si]
            glow = element == "fire" and rng.random() < 0.06
            col = hexc("#ff6a1a") if glow else jitter_color(base, rng, 0.12)
            m.tri(a, b, c, col, glow)
            m.tri(a, c, d, col, glow)
    for si in range(segs):
        sj = (si + 1) % segs
        m.tri(layers[-1][si], layers[-1][sj], tip, jitter_color(st["under"][2], rng, 0.12))

    seat_y = height(SEAT[0], SEAT[2])

    # element features on top
    if element == "novice":
        for _ in range(26):  # little flowers
            a, r = rng.uniform(0, 2 * math.pi), rng.uniform(0.5, 1.15)
            x, z = r * math.cos(a), r * math.sin(a)
            y = height(x, z)
            col = [hexc("#f6e27a"), hexc("#f2a7c3"), hexc("#ffffff")][rng.integers(3)]
            m.add_sphere((x, y + 0.03, z), (0.025, 0.02, 0.025), col, subdiv=1)
        for _ in range(5):  # pebbles
            a, r = rng.uniform(0, 2 * math.pi), rng.uniform(0.6, 1.1)
            x, z = r * math.cos(a), r * math.sin(a)
            m.add_sphere((x, height(x, z) + 0.02, z), (0.07, 0.045, 0.06), hexc("#b9b4a8"), subdiv=1, jitter=0.25, rng=rng)
        # a small tree behind Bodhi
        tx, tz = -0.55, -0.6
        ty = height(tx, tz)
        trunk = hexc("#7a5537")
        for i in range(6):
            a0, a1 = 2 * math.pi * i / 6, 2 * math.pi * (i + 1) / 6
            p0 = np.array([tx + 0.05 * math.cos(a0), ty, tz + 0.05 * math.sin(a0)])
            p1 = np.array([tx + 0.05 * math.cos(a1), ty, tz + 0.05 * math.sin(a1)])
            q0, q1 = p0 + [0, 0.55, 0], p1 + [0, 0.55, 0]
            m.quad(p0, q0, q1, p1, trunk)
        for (dx, dy, dz, s) in ((0, 0.7, 0, 0.3), (0.18, 0.6, 0.08, 0.2), (-0.16, 0.62, -0.05, 0.22), (0.02, 0.88, 0.02, 0.2)):
            m.add_sphere((tx + dx, ty + dy, tz + dz), (s, s * 0.85, s), hexc("#e9a6bf"), subdiv=1, jitter=0.15, rng=rng,
                         shade=lambda p: jitter_color(hexc("#eaa7c0"), rng, 0.08))
    elif element == "earth":
        # stone pillars and boulders around the rim
        for i in range(9):
            a = 2 * math.pi * i / 9 + rng.uniform(-0.2, 0.2)
            if abs(((a - math.pi / 2 + math.pi) % (2 * math.pi)) - math.pi) < 0.6:
                continue  # keep the front, where the camera starts, open
            r = rng.uniform(0.75, 1.1)
            x, z = r * math.cos(a), r * math.sin(a)
            h = rng.uniform(0.35, 1.0)
            w = rng.uniform(0.09, 0.16)
            pillar(m, (x, height(x, z) - 0.05, z), w, h, rng, hexc("#8f897c"))
        for _ in range(10):
            a, r = rng.uniform(0, 2 * math.pi), rng.uniform(0.55, 1.2)
            x, z = r * math.cos(a), r * math.sin(a)
            s = rng.uniform(0.06, 0.16)
            m.add_sphere((x, height(x, z) + s * 0.5, z), (s, s * 0.8, s), hexc("#9a9488"), subdiv=1, jitter=0.3, rng=rng,
                         shade=lambda p: jitter_color(hexc("#9a9488"), rng, 0.1))
        # a flat meditation stone under Bodhi
        disc(m, (SEAT[0], seat_y + 0.02, SEAT[2]), 0.34, 0.06, hexc("#b5ae9f"), rng)
        seat_y += 0.08
    elif element == "fire":
        volcano(m, (0.05, -0.02, -0.55), 0.75, 1.05, rng)
        for _ in range(16):  # glowing cracks in the ground
            a, r = rng.uniform(0, 2 * math.pi), rng.uniform(0.45, 1.15)
            x, z = r * math.cos(a), r * math.sin(a)
            y = height(x, z) + 0.006
            ang = rng.uniform(0, math.pi)
            dx, dz = 0.12 * math.cos(ang), 0.12 * math.sin(ang)
            nx, nz = -0.012 * math.sin(ang), 0.012 * math.cos(ang)
            m.quad((x - dx - nx, y, z - dz - nz), (x - dx + nx, y, z - dz + nz), (x + dx + nx, y, z + dz + nz),
                   (x + dx - nx, y, z + dz - nz), hexc("#ff7a22"), glow=True)
        disc(m, (SEAT[0], seat_y + 0.02, SEAT[2]), 0.32, 0.06, hexc("#4b3b33"), rng)
        seat_y += 0.08
    return m, seat_y


def pillar(m, base, w, h, rng, color):
    x, y, z = base
    n = 6
    rot = rng.uniform(0, math.pi)
    bot = [np.array([x + w * math.cos(rot + 2 * math.pi * i / n), y, z + w * math.sin(rot + 2 * math.pi * i / n)]) for i in range(n)]
    top = [p + [0, h + rng.uniform(-0.05, 0.05), 0] for p in bot]
    tilt = np.array([rng.uniform(-0.04, 0.04), 0, rng.uniform(-0.04, 0.04)])
    top = [p + tilt for p in top]
    for i in range(n):
        j = (i + 1) % n
        m.quad(bot[i], top[i], top[j], bot[j], jitter_color(color, rng, 0.1))
    c = sum(top) / n + [0, 0.03, 0]
    for i in range(n):
        m.tri(top[i], c, top[(i + 1) % n], jitter_color(color * 1.08, rng, 0.08))


def disc(m, center, r, h, color, rng):
    x, y, z = center
    n = 12
    ring = [np.array([x + r * (1 + rng.uniform(-0.08, 0.05)) * math.cos(2 * math.pi * i / n), y,
                      z + r * (1 + rng.uniform(-0.08, 0.05)) * math.sin(2 * math.pi * i / n)]) for i in range(n)]
    top = [p + [0, h, 0] for p in ring]
    c = np.array([x, y + h, z])
    for i in range(n):
        j = (i + 1) % n
        m.tri(top[i], c, top[j], jitter_color(color, rng, 0.05))
        m.quad(ring[i], top[i], top[j], ring[j], jitter_color(color * 0.85, rng, 0.05))


def volcano(m, base, r, h, rng):
    x0, y0, z0 = base
    segs, rings = 18, 6
    crater = 0.16
    rows = []
    for ri in range(rings + 1):
        t = ri / rings
        rr = r * (1 - t) + crater * t
        yy = y0 + h * (t ** 0.85)
        row = []
        for si in range(segs):
            a = 2 * math.pi * si / segs
            k = 1 + rng.uniform(-0.12, 0.08) * (1 - t * 0.5)
            row.append(np.array([x0 + rr * k * math.cos(a), yy + rng.uniform(-0.03, 0.03) * (1 - t), z0 + rr * k * math.sin(a)]))
        rows.append(row)
    flows = {int(rng.integers(segs)) for _ in range(4)}  # lava streams down the sides
    for ri in range(rings):
        for si in range(segs):
            sj = (si + 1) % segs
            a, b, c, d = rows[ri][si], rows[ri][sj], rows[ri + 1][sj], rows[ri + 1][si]
            lava = si in flows and ri >= 1
            col = hexc("#ff5a14") if lava else jitter_color(hexc("#3d302a") * (0.85 + 0.25 * ri / rings), rng, 0.1)
            m.tri(a, c, b, col, lava)
            m.tri(a, d, c, col, lava)
    # crater: glowing lava pool
    top = rows[-1]
    c = np.array([x0, y0 + h - 0.05, z0])
    for si in range(segs):
        m.tri(top[si], c, top[(si + 1) % segs], hexc("#ffb02e"), glow=True)


# ---------------------------------------------------------------- props

def bodhi():
    m = Mesh()
    robe, robe_dark, skin = hexc("#f08a24"), hexc("#c9601a"), hexc("#f3c9a2")
    rng = np.random.default_rng(7)
    m.add_sphere((0, 0.08, 0.02), (0.3, 0.09, 0.22), robe_dark, subdiv=2)          # crossed legs
    m.add_sphere((0, 0.27, 0), (0.17, 0.2, 0.13), robe, subdiv=2)                  # torso
    m.add_sphere((0.06, 0.3, 0.05), (0.07, 0.17, 0.1), robe_dark, subdiv=1)        # sash
    m.add_sphere((0, 0.17, 0.16), (0.09, 0.05, 0.06), skin, subdiv=2)              # hands in lap
    m.add_sphere((0, 0.53, 0), (0.15, 0.15, 0.14), skin, subdiv=3)                 # head
    for sx in (-1, 1):
        m.add_sphere((sx * 0.15, 0.53, 0), (0.03, 0.045, 0.025), skin, subdiv=1)   # ears
        m.add_sphere((sx * 0.055, 0.52, 0.128), (0.035, 0.008, 0.012), hexc("#4a2f22"), subdiv=1)  # closed eyes
        m.add_sphere((sx * 0.08, 0.48, 0.115), (0.025, 0.012, 0.01), hexc("#f2a48e"), subdiv=1)    # cheeks
    m.add_sphere((0, 0.6, 0.135), (0.012, 0.012, 0.008), hexc("#d9342b"), subdiv=1)  # tilak
    m.add_sphere((0, 0.47, 0.135), (0.022, 0.006, 0.008), hexc("#b5644f"), subdiv=1)  # smile
    # halo ring behind the head
    n = 32
    for i in range(n):
        a0, a1 = 2 * math.pi * i / n, 2 * math.pi * (i + 1) / n
        r0, r1 = 0.21, 0.24
        p = lambda r, a: (r * math.cos(a), 0.55 + r * math.sin(a), -0.12)
        m.quad(p(r0, a0), p(r1, a0), p(r1, a1), p(r0, a1), hexc("#ffd36b"), glow=True)
    return m


def flame():
    m = Mesh()
    m.add_sphere((0, 0.0, 0), (0.07, 0.07, 0.07), hexc("#ff7a1a"), subdiv=2, glow=True)
    n = 10
    base = [np.array([0.068 * math.cos(2 * math.pi * i / n), 0.01, 0.068 * math.sin(2 * math.pi * i / n)]) for i in range(n)]
    tip = np.array([0, 0.2, 0])
    for i in range(n):
        m.tri(base[i], tip, base[(i + 1) % n], hexc("#ff9a2e"), glow=True)
    m.add_sphere((0, 0.02, 0), (0.035, 0.05, 0.035), hexc("#fff0a0"), subdiv=1, glow=True)
    return m


def rock(element, seed):
    m = Mesh()
    rng = np.random.default_rng(seed)
    col = {"novice": hexc("#8a6a4f"), "earth": hexc("#8d877b"), "fire": hexc("#3b2f2a")}[element]
    m.add_sphere((0, 0, 0), (0.16, 0.12, 0.14), col, subdiv=1, jitter=0.3, rng=rng, shade=lambda p: jitter_color(col, rng, 0.12))
    if element == "novice":
        m.add_sphere((0, 0.09, 0), (0.15, 0.04, 0.13), hexc("#7fba66"), subdiv=1, jitter=0.15, rng=rng)
    if element == "fire":
        m.add_sphere((0.05, 0.05, 0.08), (0.04, 0.03, 0.03), hexc("#ff6a1a"), subdiv=1, glow=True)
    return m


SKIES = {
    "novice": dict(top=hexc("#4f6fb3"), mid=hexc("#b9a3d6"), horizon=hexc("#ffd2b0"), bottom=hexc("#f3e6f0"), stars=0, clouds=True),
    "earth": dict(top=hexc("#1d3346"), mid=hexc("#5b7a7a"), horizon=hexc("#e6b87a"), bottom=hexc("#6b5a4a"), stars=140, clouds=False),
    "fire": dict(top=hexc("#12070a"), mid=hexc("#4a1012"), horizon=hexc("#d9531c"), bottom=hexc("#2a0a08"), stars=0, clouds=False, embers=220),
}


def sky(element):
    s = SKIES[element]
    rng = np.random.default_rng(11)
    m = Mesh()
    R = 22.0
    verts, faces = icosphere(3)

    def grad(y):  # y in [-1, 1]
        if y > 0.35:
            t = (y - 0.35) / 0.65
            return s["mid"] * (1 - t) + s["top"] * t
        if y > 0.0:
            t = y / 0.35
            return s["horizon"] * (1 - t) + s["mid"] * t
        t = min(1.0, -y / 0.5)
        return s["horizon"] * (1 - t) + s["bottom"] * t

    for a, b, c in faces:
        pa, pb, pc = verts[a] * R, verts[b] * R, verts[c] * R
        y = (verts[a][1] + verts[b][1] + verts[c][1]) / 3
        m.tri(pa, pc, pb, grad(y), glow=True)  # wound inward
    for _ in range(s.get("stars", 0)):
        d = rng.normal(size=3)
        d[1] = abs(d[1]) + 0.15
        d /= np.linalg.norm(d)
        sz = rng.uniform(0.04, 0.11)
        m.add_sphere(d * (R - 1), (sz, sz, sz), hexc("#fff6dc"), subdiv=0, glow=True)
    for _ in range(s.get("embers", 0)):
        d = rng.normal(size=3)
        d /= np.linalg.norm(d)
        sz = rng.uniform(0.03, 0.09)
        m.add_sphere(d * rng.uniform(6, R - 2), (sz, sz, sz), [hexc("#ff8a2a"), hexc("#ffc04a"), hexc("#ff5a1a")][rng.integers(3)],
                     subdiv=0, glow=True)
    if s.get("clouds"):
        for _ in range(16):
            a = rng.uniform(0, 2 * math.pi)
            r = rng.uniform(5, 11)
            y = rng.uniform(-5.5, -2.5)
            for k in range(4):
                c = (r * math.cos(a) + rng.uniform(-0.8, 0.8), y + rng.uniform(-0.2, 0.3), r * math.sin(a) + rng.uniform(-0.8, 0.8))
                sz = rng.uniform(0.6, 1.3)
                m.add_sphere(c, (sz * 1.6, sz * 0.6, sz * 1.2), hexc("#ffffff"), subdiv=1, glow=True,
                             shade=lambda p: hexc("#fff3f7") * (0.92 + 0.08 * rng.random()))
    return m


def main():
    os.makedirs(OUT, exist_ok=True)
    seats = {}
    for i, el in enumerate(("novice", "earth", "fire")):
        isl, seat_y = island(el, seed=3 + i * 17)
        write_glb(os.path.join(OUT, f"island_{el}.glb"), isl, double_sided=True)
        write_glb(os.path.join(OUT, f"sky_{el}.glb"), sky(el), double_sided=True)
        write_glb(os.path.join(OUT, f"rock_{el}.glb"), rock(el, seed=5 + i))
        seats[el] = round(float(seat_y), 4)
    write_glb(os.path.join(OUT, "bodhi.glb"), bodhi(), double_sided=True)
    write_glb(os.path.join(OUT, "flame.glb"), flame(), double_sided=True)
    print("seat heights:", seats, f"seat xz: ({SEAT[0]}, {SEAT[2]})")


if __name__ == "__main__":
    main()
