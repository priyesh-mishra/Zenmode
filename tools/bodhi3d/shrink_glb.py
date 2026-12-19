"""Make a Meshy GLB small enough to ship in the app.

Keeps meshes, skeleton and materials as they are. Re-encodes textures as
JPEG at a smaller size, drops animation clips that are not kept, and
rebuilds the binary buffer without the data nothing refers to any more.

  python shrink_glb.py in.glb out.glb [--keep Shrug,Formal_Bow,...]
                       [--base 1024] [--normal 1024] [--mr 512] [--no-normal]

Base colour textures with real transparency stay PNG.
"""
import argparse
import io
import json
import struct

from PIL import Image


def read_glb(path):
    b = open(path, 'rb').read()
    magic, _, _ = struct.unpack('<III', b[:12])
    assert magic == 0x46546C67, 'not a GLB'
    off, doc, bin_ = 12, None, b''
    while off < len(b):
        n, kind = struct.unpack('<II', b[off:off + 8])
        chunk = b[off + 8:off + 8 + n]
        if kind == 0x4E4F534A:
            doc = json.loads(chunk)
        elif kind == 0x004E4942:
            bin_ = chunk
        off += 8 + n
    return doc, bin_


def write_glb(path, doc, bin_):
    js = json.dumps(doc, separators=(',', ':')).encode()
    js += b' ' * (-len(js) % 4)
    bin_ += b'\0' * (-len(bin_) % 4)
    total = 12 + 8 + len(js) + 8 + len(bin_)
    with open(path, 'wb') as f:
        f.write(struct.pack('<III', 0x46546C67, 2, total))
        f.write(struct.pack('<II', len(js), 0x4E4F534A) + js)
        f.write(struct.pack('<II', len(bin_), 0x004E4942) + bin_)


def view_bytes(doc, bin_, i):
    v = doc['bufferViews'][i]
    o = v.get('byteOffset', 0)
    return bin_[o:o + v['byteLength']]


def image_roles(doc):
    roles = {}
    def mark(slot, role):
        if slot is not None:
            src = doc['textures'][slot['index']]['source']
            roles.setdefault(src, role)
    for m in doc.get('materials', []):
        pbr = m.get('pbrMetallicRoughness', {})
        mark(pbr.get('baseColorTexture'), 'base')
        mark(pbr.get('metallicRoughnessTexture'), 'mr')
        mark(m.get('normalTexture'), 'normal')
        mark(m.get('emissiveTexture'), 'base')
        mark(m.get('occlusionTexture'), 'mr')
    return roles


def encode(data, size, role, quality):
    im = Image.open(io.BytesIO(data))
    if max(im.size) > size:
        im = im.resize((size, size) if im.width == im.height
                       else (size, round(im.height * size / im.width)), Image.LANCZOS)
    has_alpha = im.mode in ('RGBA', 'LA') and im.getchannel('A').getextrema()[0] < 250
    out = io.BytesIO()
    if role == 'base' and has_alpha:
        im.save(out, 'PNG', optimize=True)
        return out.getvalue(), 'image/png'
    im.convert('RGB').save(out, 'JPEG', quality=quality, optimize=True)
    return out.getvalue(), 'image/jpeg'


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('src')
    ap.add_argument('dst')
    ap.add_argument('--keep', help='comma-separated animation names to keep (default: all)')
    ap.add_argument('--base', type=int, default=1024)
    ap.add_argument('--normal', type=int, default=1024)
    ap.add_argument('--mr', type=int, default=512)
    ap.add_argument('--no-normal', action='store_true', help='drop the normal map')
    a = ap.parse_args()

    doc, bin_ = read_glb(a.src)

    if a.keep is not None and 'animations' in doc:
        keep = {k.strip() for k in a.keep.split(',') if k.strip()}
        doc['animations'] = [x for x in doc['animations'] if x.get('name') in keep]
        missing = keep - {x.get('name') for x in doc['animations']}
        if missing:
            raise SystemExit(f'animations not found: {sorted(missing)}')
        if not doc['animations']:
            del doc['animations']

    if a.no_normal:
        for m in doc.get('materials', []):
            m.pop('normalTexture', None)

    # Which images and accessors are still used.
    used_tex = set()
    for m in doc.get('materials', []):
        pbr = m.get('pbrMetallicRoughness', {})
        for slot in (pbr.get('baseColorTexture'), pbr.get('metallicRoughnessTexture'),
                     m.get('normalTexture'), m.get('emissiveTexture'), m.get('occlusionTexture')):
            if slot:
                used_tex.add(slot['index'])
    used_img = {doc['textures'][t]['source'] for t in used_tex}

    used_acc = set()
    for mesh in doc.get('meshes', []):
        for p in mesh['primitives']:
            used_acc.update(p['attributes'].values())
            if 'indices' in p:
                used_acc.add(p['indices'])
            for t in p.get('targets', []):
                used_acc.update(t.values())
    for s in doc.get('skins', []):
        if 'inverseBindMatrices' in s:
            used_acc.add(s['inverseBindMatrices'])
    for an in doc.get('animations', []):
        for s in an['samplers']:
            used_acc.update((s['input'], s['output']))

    roles = image_roles(doc)
    sizes = {'base': a.base, 'normal': a.normal, 'mr': a.mr}
    quality = {'base': 88, 'normal': 92, 'mr': 85}

    # Rebuild the buffer, remapping accessors, images and textures.
    new_bin = bytearray()
    new_views = []

    def add_view(data, extra):
        new_bin.extend(b'\0' * (-len(new_bin) % 4))
        v = {'buffer': 0, 'byteOffset': len(new_bin), 'byteLength': len(data)}
        v.update(extra)
        new_views.append(v)
        new_bin.extend(data)
        return len(new_views) - 1

    view_map = {}
    acc_map, new_acc = {}, []
    for i in sorted(used_acc):
        acc = dict(doc['accessors'][i])
        if 'bufferView' in acc:
            old = acc['bufferView']
            if old not in view_map:
                ov = doc['bufferViews'][old]
                extra = {k: ov[k] for k in ('byteStride', 'target') if k in ov}
                view_map[old] = add_view(view_bytes(doc, bin_, old), extra)
            acc['bufferView'] = view_map[old]
        acc_map[i] = len(new_acc)
        new_acc.append(acc)

    img_map, new_imgs = {}, []
    for i in sorted(used_img):
        im = doc['images'][i]
        role = roles.get(i, 'base')
        data, mime = encode(view_bytes(doc, bin_, im['bufferView']), sizes[role], role, quality[role])
        img_map[i] = len(new_imgs)
        entry = {'bufferView': add_view(data, {}), 'mimeType': mime}
        if 'name' in im:
            entry['name'] = im['name']
        new_imgs.append(entry)

    tex_map, new_tex = {}, []
    for t in sorted(used_tex):
        tx = dict(doc['textures'][t])
        tx['source'] = img_map[tx['source']]
        tex_map[t] = len(new_tex)
        new_tex.append(tx)

    def remap_slot(slot):
        if slot:
            slot['index'] = tex_map[slot['index']]
    for m in doc.get('materials', []):
        pbr = m.get('pbrMetallicRoughness', {})
        remap_slot(pbr.get('baseColorTexture'))
        remap_slot(pbr.get('metallicRoughnessTexture'))
        for k in ('normalTexture', 'emissiveTexture', 'occlusionTexture'):
            remap_slot(m.get(k))
    for mesh in doc.get('meshes', []):
        for p in mesh['primitives']:
            p['attributes'] = {k: acc_map[v] for k, v in p['attributes'].items()}
            if 'indices' in p:
                p['indices'] = acc_map[p['indices']]
            if 'targets' in p:
                p['targets'] = [{k: acc_map[v] for k, v in t.items()} for t in p['targets']]
    for s in doc.get('skins', []):
        if 'inverseBindMatrices' in s:
            s['inverseBindMatrices'] = acc_map[s['inverseBindMatrices']]
    for an in doc.get('animations', []):
        for s in an['samplers']:
            s['input'], s['output'] = acc_map[s['input']], acc_map[s['output']]

    doc['accessors'] = new_acc
    doc['bufferViews'] = new_views
    doc['images'] = new_imgs
    doc['textures'] = new_tex
    doc['buffers'] = [{'byteLength': len(new_bin) + (-len(new_bin) % 4)}]
    write_glb(a.dst, doc, bytes(new_bin))

    names = [x.get('name') for x in doc.get('animations', [])]
    print(f'{a.dst}: {round((len(new_bin)) / 1e6, 2)} MB, '
          f'{len(new_imgs)} textures, animations: {names or "none"}')


if __name__ == '__main__':
    main()
