"""Cut the blossom tree out of a one-piece Meshy island, so the app can shake it.

  python split_tree.py island.glb out.glb [--cut 0.30] [--radius 0.5] [--lift 0]

Faces above the grass (--cut, in model units) near the tallest point become a
second mesh that shares the island's vertices and material. The tree hangs
under a node named "tree_pivot" placed at the base of the trunk, so rotating
that node sways the tree from its roots. --lift raises the tree to check the
cut by eye.
"""
import argparse
import sys

import numpy as np

import shrink_glb as s


def accessor(doc, b, i):
    a = doc['accessors'][i]
    v = doc['bufferViews'][a['bufferView']]
    dt = {5125: np.uint32, 5126: np.float32, 5123: np.uint16}[a['componentType']]
    n = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[a['type']]
    arr = np.frombuffer(b, dt, a['count'] * n, v.get('byteOffset', 0) + a.get('byteOffset', 0))
    return arr.reshape(-1, n) if n > 1 else arr


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('src')
    ap.add_argument('dst')
    ap.add_argument('--cut', type=float, default=0.30)
    ap.add_argument('--radius', type=float, default=0.5)
    ap.add_argument('--lift', type=float, default=0.0)
    a = ap.parse_args()

    doc, b = s.read_glb(a.src)
    if len(doc['meshes']) != 1 or len(doc['meshes'][0]['primitives']) != 1:
        sys.exit('expected one mesh with one primitive')
    prim = doc['meshes'][0]['primitives'][0]
    pos = accessor(doc, b, prim['attributes']['POSITION'])
    faces = accessor(doc, b, prim['indices']).reshape(-1, 3)

    top = pos[np.argsort(pos[:, 1])[-max(50, len(pos) // 50):]]
    centre = top[:, [0, 2]].mean(axis=0)
    cen = pos[faces].mean(axis=1)
    near = np.linalg.norm(cen[:, [0, 2]] - centre, axis=1) < a.radius
    tree = near & (cen[:, 1] > a.cut)

    # Keep only the part connected to the canopy: drop stray grass blades.
    # Vertices are split at texture seams, so join them by position first.
    _, weld = np.unique(np.round(pos / 2e-3).astype(np.int64), axis=0, return_inverse=True)
    tf = weld.reshape(-1)[faces[tree]]
    parent = {}
    def find(x):
        parent.setdefault(x, x)
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x
    for f in tf:
        r = find(int(f[0]))
        for v in f[1:]:
            parent[find(int(v))] = r
    roots = np.array([find(int(f[0])) for f in tf])
    labels, counts = np.unique(roots, return_counts=True)
    biggest = labels[np.argmax(counts)]
    keep = roots == biggest
    tree_idx = np.flatnonzero(tree)[keep]
    is_tree = np.zeros(len(faces), bool)
    is_tree[tree_idx] = True

    tv = np.unique(faces[is_tree])
    tp = pos[tv]
    low = tp[tp[:, 1] < tp[:, 1].min() + 0.08]
    pivot = [float(low[:, 0].mean()), float(tp[:, 1].min()), float(low[:, 2].mean())]

    # Two index accessors over the same vertices.
    bin_ = bytearray(b)
    def add_indices(arr):
        bin_.extend(b'\0' * (-len(bin_) % 4))
        data = arr.astype(np.uint32).tobytes()
        doc['bufferViews'].append({'buffer': 0, 'byteOffset': len(bin_), 'byteLength': len(data), 'target': 34963})
        bin_.extend(data)
        doc['accessors'].append({'bufferView': len(doc['bufferViews']) - 1, 'componentType': 5125,
                                 'count': arr.size, 'type': 'SCALAR'})
        return len(doc['accessors']) - 1

    island_prim = dict(prim, indices=add_indices(faces[~is_tree].reshape(-1)))
    tree_prim = dict(prim, indices=add_indices(faces[is_tree].reshape(-1)))
    doc['meshes'] = [{'name': 'island', 'primitives': [island_prim]},
                     {'name': 'tree', 'primitives': [tree_prim]}]
    old_root = doc['nodes'][doc['scenes'][doc.get('scene', 0)]['nodes'][0]]
    base = {k: old_root[k] for k in ('translation', 'rotation', 'scale', 'matrix') if k in old_root}
    doc['nodes'] = [
        dict(base, name='island_root', children=[1, 2]),
        {'name': 'island', 'mesh': 0},
        {'name': 'tree_pivot', 'translation': [pivot[0], pivot[1] + a.lift, pivot[2]], 'children': [3]},
        {'name': 'tree', 'mesh': 1, 'translation': [-pivot[0], -pivot[1], -pivot[2]]},
    ]
    doc['scenes'] = [{'nodes': [0]}]
    doc['scene'] = 0
    doc['buffers'] = [{'byteLength': len(bin_) + (-len(bin_) % 4)}]
    s.write_glb(a.dst, doc, bytes(bin_))
    print(f'tree: {int(is_tree.sum())} of {len(faces)} faces, pivot {np.round(pivot, 3).tolist()}, '
          f'dropped {int(tree.sum() - is_tree.sum())} stray faces')


if __name__ == '__main__':
    main()
