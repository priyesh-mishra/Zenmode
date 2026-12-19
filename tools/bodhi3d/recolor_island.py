"""Fixes the colours of a Hunyuan3D island so they match the concept art.

Each texel is placed in 3D (through the UV map), then coloured by where it
sits: rock below the grass line, grass on top, a pink canopy and a brown
trunk for the tree. The original texture's light and dark is kept, so the
painted detail survives; only the colours change. Loose specks floating
above the grass are removed.

    python recolor_island.py in.glb out.glb
"""
import colorsys
import sys

import numpy as np
from PIL import Image

import glbtools as g


def hexrgb(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], np.float32) / 255


PALETTES = {
    "rock": [hexrgb("#4a2c1a"), hexrgb("#7d4f2e"), hexrgb("#a8714a"), hexrgb("#d29a68")],
    "grass": [hexrgb("#3f7a24"), hexrgb("#6aa832"), hexrgb("#93c847"), hexrgb("#c3e07a")],
    "canopy": [hexrgb("#b4507e"), hexrgb("#e483ab"), hexrgb("#f7aecb"), hexrgb("#ffe0ec")],
    "trunk": [hexrgb("#3f2516"), hexrgb("#6a3f24"), hexrgb("#91603a"), hexrgb("#b88458")],
}


def ramp(t, pal):
    t = np.clip(t, 0, 1) * (len(pal) - 1)
    i = np.minimum(t.astype(int), len(pal) - 2)
    f = (t - i)[..., None]
    pal = np.array(pal)
    return pal[i] * (1 - f) + pal[i + 1] * f


def luminance(rgb):
    return rgb @ np.array([0.299, 0.587, 0.114], np.float32)


def hsv(rgb):
    mx, mn = rgb.max(-1), rgb.min(-1)
    d = mx - mn + 1e-6
    r, gg, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    h = np.where(mx == r, (gg - b) / d % 6, np.where(mx == gg, (b - r) / d + 2, (r - gg) / d + 4)) * 60
    s = np.where(mx > 0, (mx - mn) / (mx + 1e-6), 0)
    return h, s, mx


def dilate_fill(img, known, passes=12):
    """Spread known texels into unknown ones (texture gutters)."""
    img, known = img.copy(), known.copy()
    for _ in range(passes):
        acc = np.zeros_like(img)
        cnt = np.zeros(known.shape, np.float32)
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            k = np.roll(np.roll(known, dy, 0), dx, 1)
            v = np.roll(np.roll(img, dy, 0), dx, 1)
            acc += v * k[..., None]
            cnt += k
        new = (~known) & (cnt > 0)
        img[new] = acc[new] / cnt[new][:, None]
        known = known | new
        if known.all():
            break
    return img, known


def main(src, dst):
    m = g.read(src)
    P, F, UV, N = m["pos"], m["faces"], m["uv"], m["nor"]

    # --- geometry: weld, find parts, drop specks
    key = np.round(P / 1e-4).astype(np.int64)
    _, weld = np.unique(key, axis=0, return_inverse=True)
    weld = weld.ravel()
    lab = g.components(weld[F], weld.max() + 1)
    u, c = np.unique(lab, return_counts=True)
    main_part = u[np.argmax(c)]
    fc = P[F].mean(1)

    up = np.cross(P[F[:, 1]] - P[F[:, 0]], P[F[:, 2]] - P[F[:, 0]])
    up = up[:, 1] / (np.linalg.norm(up, axis=1) + 1e-12)
    top = float(np.median(fc[up > 0.8, 1]))

    high = P[:, 1] > top + 0.18
    tree_xz = np.median(P[high][:, [0, 2]], axis=0)
    trunk_band = (P[:, 1] > top + 0.03) & (P[:, 1] < top + 0.12) & (
        np.linalg.norm(P[:, [0, 2]] - tree_xz, axis=1) < 0.15)
    trunk_xz = np.median(P[trunk_band][:, [0, 2]], axis=0) if trunk_band.any() else tree_xz
    # where the canopy starts: lowest point of the wide part of the tree
    near_tree = np.linalg.norm(P[:, [0, 2]] - trunk_xz, axis=1)
    wide = (near_tree > 0.07) & (P[:, 1] > top + 0.08) & (np.linalg.norm(P[:, [0, 2]] - tree_xz, axis=1) < 0.25)
    canopy_y = float(np.percentile(P[wide, 1], 5)) if wide.any() else top + 0.2
    print(f"grass top y={top:.3f}  tree at xz={tree_xz.round(3)} trunk xz={trunk_xz.round(3)}  canopy from y={canopy_y:.3f}")

    keep = np.ones(len(F), bool)
    dropped = 0
    for part, n in zip(u, c):
        if part == main_part:
            continue
        s = lab == part
        centre = fc[s].mean(0)
        in_tree = np.linalg.norm(centre[[0, 2]] - tree_xz) < 0.25 and centre[1] > top
        if n < 40 or (centre[1] > top + 0.015 and not in_tree):
            keep[s] = False
            dropped += n
    print(f"removed {dropped} faces of loose specks, kept {keep.sum()}")
    F = F[keep]

    # --- texture: 3D position per texel
    tex = np.asarray(m["tex"], np.float32) / 255
    H, W, _ = tex.shape
    pos = g.texel_positions(F, P, UV, (W, H))
    known = ~np.isnan(pos[..., 0])
    y = pos[..., 1]
    xz = pos[..., [0, 2]]
    h, s, v = hsv(tex)
    lum = luminance(tex)

    d_trunk = np.linalg.norm(xz - trunk_xz, axis=-1)
    d_tree = np.linalg.norm(xz - tree_xz, axis=-1)
    canopy = known & (y >= canopy_y) & (d_tree < 0.32)
    trunk = known & ~canopy & (y > top + 0.005) & (d_trunk < 0.06)
    rock = known & ~canopy & ~trunk & (y < top - 0.03)
    topside = known & ~canopy & ~trunk & ~rock

    greenish = (h > 45) & (h < 170) & (s > 0.25)
    flower = topside & ~greenish & ((s < 0.25) & (v > 0.75) | (h > 280) | (h < 45) & (v > 0.6))
    moss_on_rock = rock & greenish & (s > 0.45)

    out = tex.copy()

    def paint(mask, pal, lo=5, hi=95, gamma=1.0):
        if not mask.any():
            return
        l = lum[mask]
        a, b = np.percentile(l, lo), np.percentile(l, hi)
        t = np.clip((l - a) / (b - a + 1e-6), 0, 1) ** gamma
        out[mask] = ramp(t, pal)

    paint(rock & ~moss_on_rock, PALETTES["rock"])
    paint(moss_on_rock | (topside & ~flower), PALETTES["grass"])
    paint(canopy, PALETTES["canopy"], gamma=0.8)
    paint(trunk, PALETTES["trunk"])
    # flowers keep their own colours, just a touch cleaner
    out[flower] = np.clip(tex[flower] * 1.05, 0, 1)

    out, filled = dilate_fill(out, known)
    out[~filled] = tex[~filled]
    img = Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8))
    for name, mask in (("rock", rock), ("grass+moss", topside | moss_on_rock), ("canopy", canopy), ("trunk", trunk), ("flowers", flower)):
        print(f"  {name:10s} {mask.mean() * 100:5.1f}% of texture")

    used = np.unique(F)
    remap = -np.ones(len(P), np.int64)
    remap[used] = np.arange(len(used))
    size = g.write(dst, remap[F], P[used], UV[used], N[used], img, roughness=0.95)
    print(f"wrote {dst} ({size / 1024 / 1024:.1f} MB)")
    img.save(dst.replace(".glb", "_texture.png"))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
