"""Add the eight local floor waves used by Zenmode's Earth tap reaction.

Run on the *prepared* island_earth.glb, not the original Meshy export:
    python add_earth_ground_morphs.py app/src/main/assets/bodhi3d/island_earth.glb

Only the ritual platform's surface bends. The central seat, pillars, island
underside, textures and detached boulders remain untouched. No extra images or
dependencies are needed. Re-running on an already prepared file is a no-op.
"""

import argparse
import json
import math
from pathlib import Path
import struct


SECTORS = 8


def smooth(x):
    x = max(0.0, min(1.0, x))
    return x * x * (3.0 - 2.0 * x)


def add_morphs(path):
    raw = path.read_bytes()
    magic, version, total, jslen, kind = struct.unpack_from('<IIIII', raw)
    if (magic, version, total, kind) != (0x46546c67, 2, len(raw), 0x4e4f534a):
        raise ValueError('Expected a binary glTF 2.0')
    doc = json.loads(raw[20:20 + jslen])
    size, kind = struct.unpack_from('<II', raw, 20 + jslen)
    if kind != 0x004e4942:
        raise ValueError('Missing BIN chunk')
    data = bytearray(raw[28 + jslen:28 + jslen + size])
    node = next(n for n in doc['nodes'] if n.get('name') == 'island_ground')
    mesh = doc['meshes'][node['mesh']]
    prim = mesh['primitives'][0]
    if prim.get('targets'):
        if len(prim['targets']) == SECTORS:
            print('Earth ground already has its eight morph targets')
            return
        raise ValueError('Unexpected morph targets on the Earth platform')

    acc = doc['accessors'][prim['attributes']['POSITION']]
    view = doc['bufferViews'][acc['bufferView']]
    offset = view.get('byteOffset', 0) + acc.get('byteOffset', 0)
    stride = view.get('byteStride', 12)
    positions = [struct.unpack_from('<fff', data, offset + i * stride)
                 for i in range(acc['count'])]

    targets = []
    # Same sector centres as the runtime stone ring. Each sector overlaps its
    # neighbours with a smooth falloff, so shared seams never split apart.
    for i in range(SECTORS):
        centre = math.tau * i / SECTORS + 0.15
        deltas = bytearray()
        maximum = 0.0
        for x, y, z in positions:
            radius = math.hypot(x, z)
            # Limit deformation to the flat medallion and leave Bodhi's seat
            # (x=0, z=.16) and the surrounding built scenery stationary.
            radial = smooth((radius - .27) / .12) * smooth((.61 - radius) / .12)
            surface = smooth((y - .13) / .075) * smooth((.285 - y) / .045)
            seat = smooth((math.hypot(x, z - .16) - .23) / .13)
            angle = math.atan2(z, x)
            distance = abs(math.atan2(math.sin(angle - centre), math.cos(angle - centre)))
            angular = smooth(1.0 - distance / (math.tau / SECTORS))
            lift = .19 * radial * surface * seat * angular
            maximum = max(maximum, lift)
            deltas.extend(struct.pack('<fff', 0.0, lift, 0.0))

        data.extend(b'\0' * (-len(data) % 4))
        idx = len(doc['bufferViews'])
        doc['bufferViews'].append({'buffer': 0, 'byteOffset': len(data),
                                   'byteLength': len(deltas), 'target': 34962})
        data.extend(deltas)
        accessor = len(doc['accessors'])
        doc['accessors'].append({'bufferView': idx, 'componentType': 5126,
                                 'count': len(positions), 'type': 'VEC3',
                                 'min': [0.0, 0.0, 0.0], 'max': [0.0, maximum, 0.0]})
        targets.append({'POSITION': accessor})

    prim['targets'] = targets
    mesh['weights'] = [0.0] * SECTORS
    mesh.setdefault('extras', {})['targetNames'] = [f'floor_wave_{i + 1:02}' for i in range(SECTORS)]
    data.extend(b'\0' * (-len(data) % 4))
    doc['buffers'][0]['byteLength'] = len(data)
    js = json.dumps(doc, separators=(',', ':')).encode('utf-8')
    js += b' ' * (-len(js) % 4)
    out = struct.pack('<IIIII', magic, version, 28 + len(js) + len(data), len(js), 0x4e4f534a)
    out += js + struct.pack('<II', len(data), 0x004e4942) + data
    path.write_bytes(out)
    print(f'Added {SECTORS} floor waves to {path} ({len(out)/1e6:.2f} MB)')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('path', type=Path)
    add_morphs(parser.parse_args().path)
