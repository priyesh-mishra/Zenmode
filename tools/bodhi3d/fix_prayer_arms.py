"""Closes the gap between Bodhi's palms in Mixamo's "Kneeling In Prayer".

Mixamo's Arm-Space slider only swings the arms sideways, so on chibi Bodhi
(wide chest, short arms) the palms either stay apart or sink into his chest.
On every rotation key this turns each forearm at the elbow until the palms meet;
shoulders, wrists and fingers keep Mixamo's motion. (--hands also straightens
the index fingers and turns the wrists palm to palm; on Bodhi that looked worse.) It also makes the materials matte (FBX2glTF makes them shiny).

    python fix_prayer_arms.py praying.glb out.glb [--report]

The download kneels down, prays, then lowers its hands; only the held prayer
(3.0 to 6.6 s) is kept, eased at its end into its start so it loops.
Run shrink_glb.py on the result to drop the unused original keys.
"""
import sys

import numpy as np

import shrink_glb as s

COMP = {5121: np.uint8, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
WIDTH = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


def acc(doc, b, i):
    a = doc["accessors"][i]
    v = doc["bufferViews"][a["bufferView"]]
    n = WIDTH[a["type"]]
    off = v.get("byteOffset", 0) + a.get("byteOffset", 0)
    dt = np.dtype(COMP[a["componentType"]])
    stride = v.get("byteStride", 0)
    if stride and stride != dt.itemsize * n:
        raw = np.frombuffer(b, np.uint8, stride * a["count"], off).reshape(a["count"], stride)
        arr = raw[:, : dt.itemsize * n].copy().view(dt)
    else:
        arr = np.frombuffer(b, dt, a["count"] * n, off)
    arr = arr.reshape(-1, n) if n > 1 else arr
    if a.get("normalized"):
        arr = arr.astype(np.float32) / np.iinfo(dt).max
    return arr


# Quaternions are (x, y, z, w), as glTF stores them.
def qmul(a, b):
    ax, ay, az, aw = np.moveaxis(a, -1, 0)
    bx, by, bz, bw = np.moveaxis(b, -1, 0)
    return np.stack([
        aw * bx + ax * bw + ay * bz - az * by,
        aw * by - ax * bz + ay * bw + az * bx,
        aw * bz + ax * by - ay * bx + az * bw,
        aw * bw - ax * bx - ay * by - az * bz,
    ], -1)


def qaxis(axis, deg):
    a = np.radians(deg) / 2
    return np.array([*(np.asarray(axis, float) * np.sin(a)), np.cos(a)])


def qeuler(rx, ry, rz):
    return qmul(qmul(qaxis([0, 0, 1], rz), qaxis([0, 1, 0], ry)), qaxis([1, 0, 0], rx))


def qmat(q):
    x, y, z, w = q
    return np.array([
        [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
        [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
        [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)],
    ])


def trs(t, r, sc):
    m = np.eye(4)
    m[:3, :3] = qmat(r) * sc
    m[:3, 3] = t
    return m


class Rig:
    def __init__(self, doc, b):
        self.doc, self.b = doc, b
        self.nodes = doc["nodes"]
        self.parent = {c: i for i, n in enumerate(self.nodes) for c in n.get("children", [])}
        self.names = {n.get("name"): i for i, n in enumerate(self.nodes)}
        anim = doc["animations"][0]
        self.tracks = {}
        for ch in anim["channels"]:
            smp = anim["samplers"][ch["sampler"]]
            self.tracks[(ch["target"]["node"], ch["target"]["path"])] = (
                acc(doc, b, smp["input"]), acc(doc, b, smp["output"]).astype(float))
        self.duration = max(t[0][-1] for t in self.tracks.values())
        skin = doc["skins"][0]
        self.joints = skin["joints"]
        self.ibm = acc(doc, b, skin["inverseBindMatrices"]).reshape(-1, 4, 4).transpose(0, 2, 1)
        prim = doc["meshes"][0]["primitives"][0]
        self.pos = acc(doc, b, prim["attributes"]["POSITION"]).astype(float)
        self.nor = acc(doc, b, prim["attributes"]["NORMAL"]).astype(float)
        self.jnt = acc(doc, b, prim["attributes"]["JOINTS_0"]).astype(int)
        self.wgt = acc(doc, b, prim["attributes"]["WEIGHTS_0"]).astype(float)

    def sample(self, node, path, t, default):
        tr = self.tracks.get((node, path))
        if tr is None:
            return np.array(default, float)
        ts, vs = tr
        i = int(np.clip(np.searchsorted(ts, t) - 1, 0, len(ts) - 2)) if len(ts) > 1 else 0
        if len(ts) == 1:
            return vs[0]
        f = float(np.clip((t - ts[i]) / (ts[i + 1] - ts[i]), 0, 1))
        a, c = vs[i], vs[i + 1]
        if path == "rotation":
            if np.dot(a, c) < 0:
                c = -c
            q = a * (1 - f) + c * f
            return q / np.linalg.norm(q)
        return a * (1 - f) + c * f

    def globals(self, t, extra):
        """World matrices at time t; extra maps node -> quaternion applied after its own rotation."""
        out = {}

        def g(i):
            if i in out:
                return out[i]
            n = self.nodes[i]
            r = self.sample(i, "rotation", t, n.get("rotation", [0, 0, 0, 1]))
            if i in extra:
                r = qmul(r, extra[i])
            m = trs(self.sample(i, "translation", t, n.get("translation", [0, 0, 0])), r,
                    self.sample(i, "scale", t, n.get("scale", [1, 1, 1])))
            out[i] = g(self.parent[i]) @ m if i in self.parent else m
            return out[i]

        for i in range(len(self.nodes)):
            g(i)
        return out

    def skin(self, t, extra, idx):
        G = self.globals(t, extra)
        M = np.stack([G[j] @ self.ibm[k] for k, j in enumerate(self.joints)])
        J, W = self.jnt[idx], self.wgt[idx]
        mats = np.einsum("vk,vkij->vij", W, M[J])
        p = np.einsum("vij,vj->vi", mats[:, :3, :3], self.pos[idx]) + mats[:, :3, 3]
        nrm = np.einsum("vij,vj->vi", mats[:, :3, :3], self.nor[idx])
        return p, nrm / np.linalg.norm(nrm, axis=1, keepdims=True), G


def bone_set(rig, words):
    js = [k for k, j in enumerate(rig.joints) if any(w in (rig.nodes[j].get("name") or "") for w in words)]
    return np.isin(rig.jnt, js) * rig.wgt


def regions(rig):
    hand_l = bone_set(rig, ["LeftHand"]).sum(1) > 0.5
    hand_r = bone_set(rig, ["RightHand"]).sum(1) > 0.5
    torso = bone_set(rig, ["Spine", "Neck"]).sum(1) > 0.6
    return np.where(hand_l)[0], np.where(hand_r)[0], np.where(torso)[0]


def score(rig, extra, frames, hl, hr, tor, verbose=False):
    idx = np.concatenate([hl, hr, tor])
    worst_gap, worst_inside = 0.0, 0.0
    for t in frames:
        p, n, _ = rig.skin(t, extra, idx)
        L, R, T, TN = p[: len(hl)], p[len(hl): len(hl) + len(hr)], p[len(hl) + len(hr):], n[len(hl) + len(hr):]
        gap = np.sqrt(((L[:, None] - R[None]) ** 2).sum(-1)).min()
        inside = 0.0
        for H in (L, R):
            d = ((H[:, None] - T[None]) ** 2).sum(-1)
            k = d.argmin(1)
            depth = -((H - T[k]) * TN[k]).sum(1)          # > 0: behind the chest surface
            inside = max(inside, float(np.clip(depth, 0, None).max()))
        worst_gap, worst_inside = max(worst_gap, gap), max(worst_inside, inside)
        if verbose:
            print(f"  t={t:5.2f}s gap {gap:.4f} inside {inside:.4f}")
    return worst_gap, worst_inside


def append(doc, b, arr):
    """Adds a float array as a new accessor at the end of the buffer; returns (index, b)."""
    arr = np.ascontiguousarray(arr, np.float32)
    b = b + b"\0" * (-len(b) % 4)
    doc["bufferViews"].append({"buffer": 0, "byteOffset": len(b), "byteLength": arr.nbytes})
    kind = {1: "SCALAR", 3: "VEC3", 4: "VEC4"}[1 if arr.ndim == 1 else arr.shape[1]]
    a = {"bufferView": len(doc["bufferViews"]) - 1, "componentType": 5126, "count": len(arr), "type": kind}
    if kind == "SCALAR":
        a["min"], a["max"] = [float(arr.min())], [float(arr.max())]
    doc["accessors"].append(a)
    b = b + arr.tobytes()
    doc["buffers"][0]["byteLength"] = len(b)
    return len(doc["accessors"]) - 1, b


def loop_section(doc, b, start, end, blend):
    """Keeps only start..end of the animation, from 0, and eases its last `blend`
    seconds into its first pose so it loops without a jump."""
    anim = doc["animations"][0]
    for smp in anim["samplers"]:
        ts = acc(doc, b, smp["input"]).astype(float)
        vs = acc(doc, b, smp["output"]).astype(float)
        keep = (ts >= start - 1e-6) & (ts <= end + 1e-6)
        ts, vs = ts[keep] - ts[keep][0], vs[keep].copy()
        first = vs[0]
        for k, t in enumerate(ts):
            w = (t - (ts[-1] - blend)) / blend
            if w <= 0:
                continue
            w = w * w * (3 - 2 * w)
            f = first if vs.shape[1] != 4 or np.dot(vs[k], first) >= 0 else -first
            vs[k] = vs[k] * (1 - w) + f * w
            if vs.shape[1] == 4:
                vs[k] /= np.linalg.norm(vs[k])
        smp["input"], b = append(doc, b, ts)
        smp["output"], b = append(doc, b, vs)
    return b


def main(src, dst, report=False, start=3.0, end=6.6, blend=0.8, hands=False):
    doc, b = s.read_glb(src)
    if not report:
        b = loop_section(doc, b, start, end, blend)
    rig = Rig(doc, b)
    hl, hr, tor = regions(rig)
    frames = np.linspace(0, rig.duration, 6)
    height = np.ptp(rig.skin(0, {}, np.arange(len(rig.pos)))[0][:, 1])
    print(f"hand verts {len(hl)}/{len(hr)}, torso {len(tor)}, height {height:.4f}, {rig.duration:.1f}s")
    gap0, in0 = score(rig, {}, frames, hl, hr, tor, verbose=True)
    print(f"before: gap {gap0 / height:.3f} H, inside {in0 / height:.3f} H")
    if report:
        return

    anim = doc["animations"][0]
    N = rig.names
    sides = (("Left", 1), ("Right", -1))
    fore = {sd: N[f"mixamorig:{sd}ForeArm"] for sd, _ in sides}
    wrist = {sd: N[f"mixamorig:{sd}Hand"] for sd, _ in sides}
    index = {sd: [N[f"mixamorig:{sd}HandIndex{k}"] for k in (1, 2, 3)] for sd, _ in sides}
    thumb = {sd: N[f"mixamorig:{sd}HandThumb1"] for sd, _ in sides}
    edited = set(fore.values()) | set(wrist.values()) | {n for v in index.values() for n in v}
    chan = {}
    for ch in anim["channels"]:
        if ch["target"]["path"] == "rotation" and ch["target"]["node"] in edited:
            chan[ch["target"]["node"]] = anim["samplers"][ch["sampler"]]
    times = acc(doc, b, chan[fore["Left"]]["input"])
    keys = {n: acc(doc, b, smp["output"]).astype(float).copy() for n, smp in chan.items()}
    idx = np.concatenate([hl, hr])

    def unit(v):
        return v / np.linalg.norm(v)

    def arc(u, v):
        """Shortest rotation taking direction u to direction v."""
        u, v = unit(u), unit(v)
        axis = np.cross(u, v)
        sn, cs = np.linalg.norm(axis), float(np.dot(u, v))
        if sn < 1e-9:
            return np.array([0, 0, 0, 1.0])
        return qaxis(axis / sn, np.degrees(np.arctan2(sn, cs)))

    def mat_quat(m):
        w = np.sqrt(max(1e-12, 1 + m[0, 0] + m[1, 1] + m[2, 2])) / 2
        return np.array([(m[2, 1] - m[1, 2]) / (4 * w), (m[0, 2] - m[2, 0]) / (4 * w), (m[1, 0] - m[0, 1]) / (4 * w), w])

    def world_rot(G, i):
        m = G[i][:3, :3]
        return mat_quat(m / np.linalg.norm(m, axis=0))

    def qinv(q):
        return q * np.array([-1, -1, -1, 1])

    def turn(G, n, k, rw):
        """Applies world rotation rw to node n's key k, about its own joint."""
        pr = world_rot(G, rig.parent[n])
        keys[n][k] = unit(qmul(qmul(qmul(qinv(pr), rw), pr), keys[n][k]))

    def pose(k, t):
        extra = {n: qmul(qinv(rig.sample(n, "rotation", t, [0, 0, 0, 1])), keys[n][k]) for n in keys}
        return rig.skin(t, extra, idx)

    up = np.array([0, 1.0, 0])
    for k, t in enumerate(times):
        # 1. Straighten the index fingers most of the way (Mixamo curls them).
        #    Off by default: with only index and thumb bones, it looked worse.
        for sd, _ in (sides if hands else ()):
            for n in index[sd]:
                q = keys[n][k]
                q = q if q[3] >= 0 else -q
                keys[n][k] = unit(np.array([0, 0, 0, 1.0]) * 0.75 + q * 0.25)
        for _ in range(5):
            p, _, G = pose(k, t)
            # 2. Wrists: palm facing the other hand, fingers up and a little forward.
            across = unit(G[wrist["Right"]][:3, 3] - G[wrist["Left"]][:3, 3])
            for sd, sign in (sides if hands else ()):
                w = G[wrist[sd]][:3, 3]
                f = unit(G[index[sd][0]][:3, 3] - w)
                th = unit(G[thumb[sd]][:3, 3] - w)
                nrm = unit(np.cross(f, th))
                if np.dot(nrm, sign * across) < 0:
                    nrm = -nrm
                tn = sign * across
                tf = unit(up * 0.85 + np.cross(tn, up) * 0 + unit(np.array([0, 0, 1.0])) * 0.25)
                tf = unit(tf - np.dot(tf, tn) * tn)
                f = unit(f - np.dot(f, nrm) * nrm)
                cur = np.stack([f, nrm, np.cross(f, nrm)], 1)
                tgt = np.stack([tf, tn, np.cross(tf, tn)], 1)
                rw = mat_quat(tgt @ cur.T)
                # Ease in, so one pass doesn't overshoot what the elbow then fixes.
                rw = unit(np.array([0, 0, 0, 1.0]) * 0.4 + rw * 0.6 * (1 if rw[3] >= 0 else -1))
                turn(G, wrist[sd], k, rw)
            # 3. Elbows: turn the forearms so the palms' closest points meet.
            p, _, G = pose(k, t)
            L, R = p[: len(hl)], p[len(hl):]
            d = ((L[:, None] - R[None]) ** 2).sum(-1)
            a_, c_ = np.unravel_index(d.argmin(), d.shape)
            gapv = R[c_] - L[a_]
            for sd, sign in sides:
                n = fore[sd]
                el = G[n][:3, 3]
                h = G[wrist[sd]][:3, 3]
                turn(G, n, k, arc(h - el, h + sign * 0.5 * gapv - el))
    for n, smp in chan.items():
        a_ = doc["accessors"][smp["output"]]
        v = doc["bufferViews"][a_["bufferView"]]
        off = v.get("byteOffset", 0) + a_.get("byteOffset", 0)
        data = keys[n].astype(np.float32).tobytes()
        b = b[:off] + data + b[off + len(data):]
    rig2 = Rig(doc, b)
    gap, inside = score(rig2, {}, frames, hl, hr, tor, verbose=True)
    print(f"after: gap {gap / height:.3f} H, inside {inside / height:.3f} H")
    for m in doc["materials"]:
        pbr = m.setdefault("pbrMetallicRoughness", {})
        pbr["metallicFactor"], pbr["roughnessFactor"] = 0.0, 0.85
        m.pop("extensions", None)
    s.write_glb(dst, doc, b)
    print("wrote", dst)


if __name__ == "__main__":
    args = [x for x in sys.argv[1:] if not x.startswith("--")]
    main(*args[:2], report="--report" in sys.argv, hands="--hands" in sys.argv)
