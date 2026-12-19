"""Seats Bodhi on the novice island's mossy spot and writes app-ready GLBs.

The island and Bodhi share one coordinate space (island centred at the
origin, about 1 unit wide), so the app places both at the origin.

    python place_bodhi.py island.glb bodhi.glb out_dir
"""
import sys

import numpy as np
from PIL import Image

import glbtools as g

SEAT = np.array([-0.18, 0.1049, 0.16])   # middle of the mossy hollow, floor height
HEIGHT = 0.30                            # Bodhi's height in island units
SINK = 0.006                             # settle into the moss a little
YAW_DEG = 20                             # turn slightly towards the camera's start
TEX = 1024


def prep(m):
    m["tex"] = m["tex"].resize((TEX, TEX), Image.LANCZOS)
    return m


def main(island_path, bodhi_path, out):
    island = prep(g.read(island_path))
    bodhi = prep(g.read(bodhi_path))
    B = bodhi["pos"]
    s = HEIGHT / (B[:, 1].max() - B[:, 1].min())
    c = (B.min(0) + B.max(0)) / 2
    a = np.radians(YAW_DEG)
    R = np.array([[np.cos(a), 0, np.sin(a)], [0, 1, 0], [-np.sin(a), 0, np.cos(a)]])
    p = (B - [c[0], B[:, 1].min(), c[2]]) * s
    bodhi["pos"] = p @ R.T + SEAT - [0, SINK, 0]
    bodhi["nor"] = bodhi["nor"] @ R.T
    island["name"], bodhi["name"] = "island", "bodhi"
    for name, parts in (("island_novice", [island]), ("bodhi", [bodhi]), ("preview_novice", [island, bodhi])):
        size = g.write_multi(f"{out}/{name}.glb", parts, jpeg_quality=85)
        print(f"{name}.glb  {size / 1024:.0f} KB")


if __name__ == "__main__":
    main(*sys.argv[1:4])
