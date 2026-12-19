"""Adds tap reactions to the kneeling, praying Bodhi, as extra animations on his own skeleton.

  python add_reactions.py praying_fixed.glb out.glb shrug=shrug.glb thankful=thankful.glb ...

Each reaction is a standing Mixamo clip downloaded for the same rigged Bodhi
(FBX, with skin, 30 fps), converted with FBX2glTF --binary. Only his upper body
reacts, so he stays kneeling:

  hips and legs        hold the prayer pose
  spine, neck, head    the prayer pose plus the reaction's change from its first frame
  shoulders to fingers the reaction's own rotations, or the prayer pose when
                       the reaction's arms barely move (a nod)

Every reaction eases out of the prayer's first pose and back into it, so the app
can stop the prayer loop, play a reaction once, and restart the loop from 0
without a jump. Animation 0 stays the prayer, named "pray"; reactions follow in
the order given. Run shrink_glb.py after.
"""
import sys

import numpy as np

import fix_prayer_arms as f
import shrink_glb as s

FPS = 30
EASE_S = 0.45

LOWER = ("Hips", "UpLeg", "Leg", "Foot", "ToeBase")
ADDITIVE = ("Spine", "Neck", "Head")


def kind(name):
    bone = name.replace("mixamorig:", "")
    if bone == "Hips" or any(bone.endswith(w) for w in LOWER[1:]):
        return "hold"
    if any(bone.startswith(w) for w in ADDITIVE) and "Hand" not in bone:
        return "add"
    return "take"


def unit(q):
    return q / np.linalg.norm(q)


def qinv(q):
    return q * np.array([-1, -1, -1, 1])


def slerp(a, b, w):
    if np.dot(a, b) < 0:
        b = -b
    return unit(a * (1 - w) + b * w)


def ease(t, dur):
    w = min(1.0, t / EASE_S, (dur - t) / EASE_S)
    w = max(0.0, w)
    return w * w * (3 - 2 * w)


def arm_swing(r, bone):
    """Largest turn, in degrees, of a bone away from its first frame."""
    n = r.names.get(f"mixamorig:{bone}")
    if n is None or (n, "rotation") not in r.tracks:
        return 0.0
    q0 = r.sample(n, "rotation", 0.0, [0, 0, 0, 1])
    qs = r.tracks[(n, "rotation")][1]
    return float(np.degrees(2 * np.arccos(np.clip(np.abs(qs @ q0), 0, 1))).max())


def main(src, dst, reactions):
    doc, b = s.read_glb(src)
    rig = f.Rig(doc, b)
    pray = doc["animations"][0]
    pray["name"] = "pray"
    by_name = {n.get("name"): i for i, n in enumerate(doc["nodes"])}

    for name, path in reactions:
        rdoc, rb = s.read_glb(path)
        r = f.Rig(rdoc, rb)
        dur = r.duration
        times = np.arange(0, dur + 1e-6, 1 / FPS)
        times[-1] = min(times[-1], dur)
        anim = {"name": name, "channels": [], "samplers": []}
        # A reaction whose arms hardly move (a nod) keeps his praying hands.
        arms_move = max(arm_swing(r, side) for side in ("LeftArm", "RightArm", "LeftForeArm", "RightForeArm")) > 15
        for ch in pray["channels"]:
            n, p = ch["target"]["node"], ch["target"]["path"]
            nm = doc["nodes"][n].get("name", "")
            default = doc["nodes"][n].get(p, [0, 0, 0, 1] if p == "rotation" else [1, 1, 1] if p == "scale" else [0, 0, 0])
            base = rig.sample(n, p, 0.0, default)
            rn = r.names.get(nm)
            k = kind(nm)
            if k == "take" and not arms_move:
                k = "hold"
            vals = np.tile(base, (len(times), 1))
            if p == "rotation" and k != "hold" and rn is not None and (rn, "rotation") in r.tracks:
                r0 = r.sample(rn, "rotation", 0.0, [0, 0, 0, 1])
                for i, t in enumerate(times):
                    rq = r.sample(rn, "rotation", t, [0, 0, 0, 1])
                    target = unit(f.qmul(base, f.qmul(qinv(r0), rq))) if k == "add" else rq
                    vals[i] = slerp(base, target, ease(t, dur))
            ti, b = f.append(doc, b, times)
            vo, b = f.append(doc, b, vals)
            anim["samplers"].append({"input": ti, "output": vo, "interpolation": "LINEAR"})
            anim["channels"].append({"sampler": len(anim["samplers"]) - 1, "target": {"node": n, "path": p}})
        doc["animations"].append(anim)
        print(f"{name}: {dur:.2f} s, {'arms react' if arms_move else 'praying hands kept'}, from {path}")
    missing = [n for n in by_name if n and n.startswith("mixamorig") and n not in r.names]
    if missing:
        print("bones missing from the last reaction:", missing)
    s.write_glb(dst, doc, b)
    print(f"wrote {dst}: animations {[a.get('name') for a in doc['animations']]}")


if __name__ == "__main__":
    a = sys.argv[1:]
    main(a[0], a[1], [tuple(x.split("=", 1)) for x in a[2:]])
