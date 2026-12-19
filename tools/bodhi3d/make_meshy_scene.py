"""Builds the app's novice scene from the Meshy models.

  python make_meshy_scene.py MESHY_DIR PRAYING_GLB OUT_DIR

MESHY_DIR holds island_novice_split.glb (split_tree.py). PRAYING_GLB is Bodhi
kneeling in prayer: the Meshy standing Bodhi, auto-rigged in Mixamo with
"Kneeling In Prayer" (FBX, with skin, Arm-Space 50, Overdrive 19), converted with
FBX2glTF --binary, then fix_prayer_arms.py, add_reactions.py (Shrugging,
Thankful and Head Nod Yes, downloaded the same way) and shrink_glb.py.
Writes to OUT_DIR:

  island_novice.glb   the island, tree under the node "tree_pivot"
  bodhi_praying.glb   Bodhi kneeling in prayer (animation 0, loops) and his tap reactions
  petal.glb           one blossom petal, see-through so it can fade

Where Bodhi sits on the island and how big everything is lives in
MeditateActivity.kt (SEAT and friends).
"""
import shutil
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

import glbtools as g
import shrink_glb as s


def petal(dst):
    size = 128
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # A rounded petal with a small notch at the tip, pink fading to white at the base.
    for i in range(size):
        t = i / (size - 1)
        col = (int(248 - 10 * t), int(196 - 40 * t), int(214 - 20 * t), 255)
        d.line([(0, i), (size, i)], fill=col)
    mask = Image.new("L", (size, size), 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([18, 6, size - 18, size - 6], fill=255)
    md.polygon([(size / 2 - 10, 0), (size / 2 + 10, 0), (size / 2, 18)], fill=0)
    mask = mask.filter(ImageFilter.GaussianBlur(1.2))
    img.putalpha(mask)

    w, h = 0.5, 0.62
    # Two halves folded along the middle: a slight cup that catches the light as
    # it tumbles. (A perfectly flat quad has an empty bounding box, and Filament
    # culls it.)
    pos = np.array([[-w, 0.1, -h], [0, 0, -h], [w, 0.1, -h],
                    [-w, 0.1, h], [0, 0, h], [w, 0.1, h]], np.float32)
    uv = np.array([[0, 0], [0.5, 0], [1, 0], [0, 1], [0.5, 1], [1, 1]], np.float32)
    nor = np.tile([0, 1, 0], (6, 1)).astype(np.float32)
    faces = np.array([[0, 4, 1], [0, 3, 4], [1, 5, 2], [1, 4, 5]])
    g.write(dst, faces, pos, uv, nor, img, roughness=0.8)
    # PNG with alpha, blended and visible from both sides.
    doc, bin_ = s.read_glb(dst)
    doc["materials"][0].update(alphaMode="BLEND", doubleSided=True)
    s.write_glb(dst, doc, bin_)


def main(meshy, praying, out):
    shutil.copy(f"{meshy}/island_novice_split.glb", f"{out}/island_novice.glb")
    shutil.copy(praying, f"{out}/bodhi_praying.glb")
    petal(f"{out}/petal.glb")
    print("wrote island_novice, bodhi_praying, petal")


if __name__ == "__main__":
    main(*sys.argv[1:4])
