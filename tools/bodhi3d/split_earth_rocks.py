"""Prepare a remeshed, textured Meshy Earth island for runtime interaction.

Usage (Python with numpy):
    python split_earth_rocks.py source.glb -o island_earth.glb
    python split_earth_rocks.py source.glb --extract-textures staging
    python split_earth_rocks.py source.glb -o island_earth.glb --texture-dir staging

The last form uses image_0.jpg, image_1.jpg, etc. when present (resize the
base/normal/MR maps to 1024/1024/512 first). The original Meshy surface and UVs
are unchanged. Vertices at UV seams are welded *only* for identifying loose
parts; each part keeps its own render vertices and material. Each detached
stone has a true, centred local pivot. Hidden spare stones share existing mesh
geometry for the ground-tap eruption, avoiding extra textures or vertex data.
The exported platform also receives the local ground-wave morph targets.
"""

import argparse
import json
from pathlib import Path
import struct

import numpy as np
from add_earth_ground_morphs import add_morphs


def read_glb(path):
    raw = Path(path).read_bytes()
    if raw[:4] != b'glTF':
        raise ValueError('Expected a binary glTF 2.0')
    length, kind = struct.unpack_from('<II', raw, 12)
    if kind != 0x4E4F534A:
        raise ValueError('Missing JSON chunk')
    doc = json.loads(raw[20:20 + length])
    size, kind = struct.unpack_from('<II', raw, 20 + length)
    if kind != 0x004E4942:
        raise ValueError('Missing BIN chunk')
    return doc, raw[28 + length:28 + length + size]


def write_glb(path, doc, data):
    data = bytes(data) + b'\0' * (-len(data) % 4)
    doc['buffers'] = [{'byteLength': len(data)}]
    js = json.dumps(doc, separators=(',', ':')).encode('utf-8')
    js += b' ' * (-len(js) % 4)
    out = struct.pack('<III', 0x46546C67, 2, 28 + len(js) + len(data))
    out += struct.pack('<II', len(js), 0x4E4F534A) + js
    out += struct.pack('<II', len(data), 0x004E4942) + data
    Path(path).write_bytes(out)


def prepare(src, dst, texture_dir=None, extract_dir=None):
    doc, data = read_glb(src)
    if len(doc['meshes']) != 1 or len(doc['meshes'][0]['primitives']) != 1:
        raise ValueError('Expected one static Meshy mesh and primitive')
    if len(doc['nodes']) != 1 or any(k in doc['nodes'][0] for k in ('matrix', 'translation', 'rotation', 'scale')):
        raise ValueError('Expected an identity-transformed Meshy export')
    if doc.get('extensionsRequired'):
        raise ValueError('Compressed or extended source not supported')
    prim = doc['meshes'][0]['primitives'][0]

    def view(i):
        x = doc['bufferViews'][i]
        start = x.get('byteOffset', 0)
        return data[start:start + x['byteLength']]

    if extract_dir:
        extract_dir.mkdir(parents=True, exist_ok=True)
        for i, img in enumerate(doc['images']):
            suffix = '.png' if img['mimeType'] == 'image/png' else '.jpg'
            (extract_dir / f'image_{i}{suffix}').write_bytes(view(img['bufferView']))
        if dst is None:
            return

    types = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}
    dtypes = {5121: np.uint8, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}

    def accessor(i):
        acc = doc['accessors'][i]
        bv = doc['bufferViews'][acc['bufferView']]
        dt = np.dtype(dtypes[acc['componentType']]).newbyteorder('<')
        n = types[acc['type']]
        start = bv.get('byteOffset', 0) + acc.get('byteOffset', 0)
        return np.ndarray((acc['count'], n), dtype=dt, buffer=data, offset=start,
                          strides=(bv.get('byteStride', n * dt.itemsize), dt.itemsize)).copy()

    attrs = {name: accessor(i) for name, i in prim['attributes'].items()}
    pos = attrs['POSITION']
    faces = accessor(prim['indices']).reshape(-1, 3)
    _, welded = np.unique(np.round(pos / 1e-5).astype(np.int64), axis=0, return_inverse=True)
    welded = welded.reshape(-1)
    wf = welded[faces]
    parent = np.arange(int(welded.max()) + 1)

    def root(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    for a, b, c in wf:
        ra = root(a)
        parent[root(b)] = ra
        parent[root(c)] = ra
    labels = np.array([root(f[0]) for f in wf])
    components = sorted(np.unique(labels), key=lambda x: -int(np.count_nonzero(labels == x)))
    if len(components) < 2:
        raise ValueError('No genuinely detached geometry in this model')

    out = bytearray()
    views, accessors, meshes, nodes = [], [], [], []

    def add_view(raw, target=None):
        out.extend(b'\0' * (-len(out) % 4))
        v = {'buffer': 0, 'byteOffset': len(out), 'byteLength': len(raw)}
        if target:
            v['target'] = target
        views.append(v)
        out.extend(raw)
        return len(views) - 1

    def add_acc(arr, typ, ctype, target, bound=False):
        acc = {'bufferView': add_view(arr.tobytes(), target), 'componentType': ctype,
               'count': len(arr), 'type': typ}
        if bound:
            acc['min'] = arr.min(axis=0).tolist()
            acc['max'] = arr.max(axis=0).tolist()
        accessors.append(acc)
        return len(accessors) - 1

    for n, label in enumerate(components):
        ff = faces[labels == label]
        used, remap = np.unique(ff.reshape(-1), return_inverse=True)
        remap = remap.reshape(-1)
        extent = pos[used].max(axis=0) - pos[used].min(axis=0)
        centre = (pos[used].min(axis=0) + pos[used].max(axis=0)) / 2 if n else np.zeros(3)
        radius = float(np.linalg.norm(extent) / 2)
        name = 'island_ground' if n == 0 else f'rock_{n:02d}'
        attr_indices = {}
        for key, arr in attrs.items():
            x = arr[used]
            if key == 'POSITION':
                x = x - centre
            src_acc = doc['accessors'][prim['attributes'][key]]
            attr_indices[key] = add_acc(x.astype(dtypes[src_acc['componentType']]), src_acc['type'],
                                        src_acc['componentType'], 34962, key == 'POSITION')
        dtype, ctype = (np.uint16, 5123) if len(used) < 65536 else (np.uint32, 5125)
        idx = add_acc(remap.astype(dtype), 'SCALAR', ctype, 34963)
        meshes.append({'name': name, 'primitives': [{'attributes': attr_indices, 'indices': idx,
                        'material': prim['material'], 'mode': 4}]})
        node = {'name': name, 'mesh': n, 'translation': centre.tolist()}
        if n:
            node['extras'] = {'radius': radius, 'extent': extent.tolist()}
        nodes.append(node)
        print(f'{name}: {len(ff)} triangles, centre {np.round(centre, 4).tolist()}, radius {radius:.4f}')

    # Reuse the four main boulder meshes for a temporary rising ring of stones.
    # At rest they're tiny and below the island. Kotlin sets their live poses.
    big = list(range(1, min(5, len(meshes))))
    for i in range(8):
        nodes.append({'name': f'ground_rock_{i + 1:02d}', 'mesh': big[i % len(big)],
                      'translation': [0, -0.8, 0], 'scale': [0.0001] * 3})

    for i, img in enumerate(doc['images']):
        replacement = texture_dir / f'image_{i}.jpg' if texture_dir else None
        if replacement and replacement.exists():
            raw = replacement.read_bytes()
            img['mimeType'] = 'image/jpeg'
        else:
            raw = view(img['bufferView'])
        img['bufferView'] = add_view(raw)

    doc.update(nodes=nodes, meshes=meshes, accessors=accessors, bufferViews=views,
               scenes=[{'nodes': list(range(len(nodes)))}], scene=0)
    # Preserving the colour and normal maps with the original PBR material keeps
    # the look matched to Meshy's preview, while all nodes share one set of maps.
    write_glb(dst, doc, out)
    add_morphs(dst)
    print(f'Wrote {dst}: {Path(dst).stat().st_size / 1e6:.2f} MB')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('src', type=Path)
    p.add_argument('-o', '--output', type=Path)
    p.add_argument('--extract-textures', type=Path)
    p.add_argument('--texture-dir', type=Path)
    a = p.parse_args()
    if a.output is None and a.extract_textures is None:
        p.error('Provide --output or --extract-textures')
    prepare(a.src, a.output, a.texture_dir, a.extract_textures)
