"""Small helpers to read and write the single-mesh, single-texture GLBs that
Hunyuan3D exports (trimesh writer: one primitive, PNG base colour)."""
import io
import json
import struct

import numpy as np
from PIL import Image


def read(path):
    b = open(path, "rb").read()
    jl = struct.unpack("<I", b[12:16])[0]
    j = json.loads(b[20:20 + jl])
    off = 20 + jl
    bl = struct.unpack("<I", b[off:off + 4])[0]
    bin_ = b[off + 8:off + 8 + bl]

    def acc(i):
        a = j["accessors"][i]
        v = j["bufferViews"][a["bufferView"]]
        dt = {5125: np.uint32, 5126: np.float32, 5123: np.uint16}[a["componentType"]]
        n = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[a["type"]]
        start = v.get("byteOffset", 0) + a.get("byteOffset", 0)
        arr = np.frombuffer(bin_, dt, a["count"] * n, start)
        return arr.reshape(-1, n) if n > 1 else arr

    p = j["meshes"][0]["primitives"][0]
    img_view = j["bufferViews"][j["images"][0]["bufferView"]]
    s = img_view.get("byteOffset", 0)
    tex = Image.open(io.BytesIO(bin_[s:s + img_view["byteLength"]])).convert("RGB")
    return dict(
        faces=acc(p["indices"]).reshape(-1, 3).astype(np.int64),
        pos=acc(p["attributes"]["POSITION"]).copy(),
        uv=acc(p["attributes"]["TEXCOORD_0"]).copy(),
        nor=acc(p["attributes"]["NORMAL"]).copy(),
        tex=tex,
        roughness=j["materials"][0]["pbrMetallicRoughness"].get("roughnessFactor", 0.9),
    )


def write(path, faces, pos, uv, nor, tex, roughness=0.9, jpeg_quality=None):
    return write_multi(path, [dict(faces=faces, pos=pos, uv=uv, nor=nor, tex=tex, roughness=roughness)],
                       jpeg_quality=jpeg_quality)


def write_multi(path, parts, jpeg_quality=None):
    """One node, mesh and material per part (each its own texture)."""
    buf = bytearray()
    views, accs = [], []

    def add(data, target=None):
        while len(buf) % 4:
            buf.append(0)
        v = {"buffer": 0, "byteOffset": len(buf), "byteLength": len(data)}
        if target:
            v["target"] = target
        buf.extend(data)
        views.append(v)
        return len(views) - 1

    def add_acc(arr, typ, ctype, target, minmax=False):
        a = {"bufferView": add(arr.tobytes(), target), "componentType": ctype, "count": len(arr), "type": typ}
        if minmax:
            a["min"] = arr.min(axis=0).tolist()
            a["max"] = arr.max(axis=0).tolist()
        accs.append(a)
        return len(accs) - 1

    nodes, meshes, mats, texs, imgs = [], [], [], [], []
    for k, p in enumerate(parts):
        idx = p["faces"].reshape(-1)
        small = len(p["pos"]) < 65536
        i_idx = add_acc(idx.astype(np.uint16 if small else np.uint32), "SCALAR", 5123 if small else 5125, 34963)
        i_pos = add_acc(p["pos"].astype(np.float32), "VEC3", 5126, 34962, True)
        i_uv = add_acc(p["uv"].astype(np.float32), "VEC2", 5126, 34962)
        i_nor = add_acc(p["nor"].astype(np.float32), "VEC3", 5126, 34962)
        bio = io.BytesIO()
        if jpeg_quality:
            p["tex"].save(bio, "JPEG", quality=jpeg_quality)
            mime = "image/jpeg"
        else:
            p["tex"].save(bio, "PNG", optimize=True)
            mime = "image/png"
        imgs.append({"bufferView": add(bio.getvalue()), "mimeType": mime})
        texs.append({"source": k})
        mats.append({"pbrMetallicRoughness": {"baseColorTexture": {"index": k}, "baseColorFactor": [1, 1, 1, 1],
                                              "metallicFactor": 0.0, "roughnessFactor": p.get("roughness", 0.9)}})
        meshes.append({"primitives": [{"attributes": {"POSITION": i_pos, "TEXCOORD_0": i_uv, "NORMAL": i_nor},
                                       "indices": i_idx, "mode": 4, "material": k}]})
        nodes.append({"mesh": k, "name": p.get("name", "part%d" % k)})
    j = {
        "asset": {"version": "2.0", "generator": "zen-mode glbtools"},
        "scene": 0, "scenes": [{"nodes": list(range(len(nodes)))}], "nodes": nodes, "meshes": meshes,
        "materials": mats, "textures": texs, "images": imgs,
        "accessors": accs, "bufferViews": views, "buffers": [{"byteLength": len(buf)}],
    }
    js = json.dumps(j, separators=(",", ":")).encode()
    js += b" " * ((4 - len(js) % 4) % 4)
    while len(buf) % 4:
        buf.append(0)
    total = 12 + 8 + len(js) + 8 + len(buf)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(js), 0x4E4F534A) + js)
        f.write(struct.pack("<II", len(buf), 0x004E4942) + bytes(buf))
    return total


def components(faces, n_verts):
    """Connected-component label per face (faces sharing a vertex are joined)."""
    parent = np.arange(n_verts)

    def find(x):
        root = x
        while parent[root] != root:
            root = parent[root]
        while parent[x] != root:
            parent[x], x = root, parent[x]
        return root

    for a, b, c in faces:
        ra, rb, rc = find(a), find(b), find(c)
        parent[rb] = ra
        parent[rc] = ra
    roots = np.array([find(v) for v in range(n_verts)])
    return roots[faces[:, 0]]


def texel_positions(faces, pos, uv, size):
    """3D position for every texel covered by a triangle (NaN elsewhere)."""
    W, H = size
    out = np.full((H, W, 3), np.nan, np.float32)
    px = np.stack([uv[:, 0] * (W - 1), (1 - uv[:, 1]) * (H - 1)], axis=1)  # glTF v=0 is the top row... flipped below
    px[:, 1] = uv[:, 1] * (H - 1)
    for f in faces:
        p = px[f]
        x0, y0 = np.floor(p.min(axis=0)).astype(int)
        x1, y1 = np.ceil(p.max(axis=0)).astype(int)
        x0, y0 = max(x0, 0), max(y0, 0)
        x1, y1 = min(x1, W - 1), min(y1, H - 1)
        if x1 < x0 or y1 < y0:
            continue
        xs, ys = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        (ax, ay), (bx, by), (cx, cy) = p
        d = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
        if abs(d) < 1e-12:
            continue
        w0 = ((by - cy) * (xs - cx) + (cx - bx) * (ys - cy)) / d
        w1 = ((cy - ay) * (xs - cx) + (ax - cx) * (ys - cy)) / d
        w2 = 1 - w0 - w1
        m = (w0 >= -0.02) & (w1 >= -0.02) & (w2 >= -0.02)
        if not m.any():
            continue
        P = pos[f]
        val = w0[..., None] * P[0] + w1[..., None] * P[1] + w2[..., None] * P[2]
        sub = out[y0:y1 + 1, x0:x1 + 1]
        sub[m] = val[m]
    return out
