"""Перевірка Bedrock-моделей без клієнта Bedrock.

Читає те, що віддаємо GeyserModelEngine (<id>.geo.json + <id>.animation.json), так, як це робить сам
Blockbench 4.10 при імпорті Bedrock-моделі (а Blockbench показує модель так само, як Bedrock у грі),
і рендерить поруч із Java-моделлю (.bbmodel, як її бачить BetterModel) в тих самих кадрах анімацій.
Якщо пари однакові - конвертація правильна.

python3 check_bedrock.py <тека input> <тека .bbmodel> <вихідний png> [моделі...]
"""
import json, os, sys, base64, io
import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "modelkit"))
from modelkit import render


def bedrock_to_bb(d, mid):
    """Імпорт Bedrock-геометрії як у Blockbench 4.10 (js/io/formats/bedrock.js): pivot.x і повороти x,y зі знаком мінус,
    кубик: from.x = -(origin.x + size.x), UV верху й низу - з кінця."""
    geo = json.load(open(os.path.join(d, mid, mid + ".geo.json")))["minecraft:geometry"][0]
    png = open(os.path.join(d, mid, mid + ".png"), "rb").read()
    desc = geo["description"]
    groups, elements = {}, []
    outliner = []
    for b in geo["bones"]:
        g = {"name": b["name"], "uuid": "g_" + b["name"], "origin": [-b["pivot"][0], b["pivot"][1], b["pivot"][2]],
             "rotation": [-b.get("rotation", [0, 0, 0])[0], -b.get("rotation", [0, 0, 0])[1], b.get("rotation", [0, 0, 0])[2]],
             "children": []}
        for c in b.get("cubes", []):
            fx = -(c["origin"][0] + c["size"][0])
            frm = [fx, c["origin"][1], c["origin"][2]]
            to = [frm[i] + c["size"][i] for i in range(3)]
            r = c.get("rotation", [0, 0, 0])
            piv = c.get("pivot", [-(frm[0] + to[0]) / 2, (frm[1] + to[1]) / 2, (frm[2] + to[2]) / 2])
            faces = {}
            for fn, u in c["uv"].items():
                a, bb_ = u["uv"]
                w, h = u["uv_size"]
                uv = [a, bb_, a + w, bb_ + h]
                if fn in ("up", "down"):
                    uv = [uv[2], uv[3], uv[0], uv[1]]
                faces[fn] = {"uv": uv, "texture": 0}
            e = {"uuid": "e%d" % len(elements), "from": frm, "to": to, "rotation": [-r[0], -r[1], r[2]],
                 "origin": [-piv[0], piv[1], piv[2]], "faces": faces}
            elements.append(e)
            g["children"].append(e["uuid"])
        groups[b["name"]] = (g, b.get("parent"))
    for name, (g, par) in groups.items():
        if par:
            groups[par][0]["children"].append(g)
        else:
            outliner.append(g)
    return {"elements": elements, "outliner": outliner,
            "resolution": {"width": desc["texture_width"], "height": desc["texture_height"]},
            "textures": [{"source": "data:image/png;base64," + base64.b64encode(png).decode()}]}


def interp(keys, t):
    """keys: {час: [x,y,z]} -> лінійно."""
    ts = sorted(keys, key=float)
    pts = [(float(k), keys[k]["post"] if isinstance(keys[k], dict) else keys[k]) for k in ts]
    if t <= pts[0][0]:
        return pts[0][1]
    for (t0, a), (t1, b) in zip(pts, pts[1:]):
        if t0 <= t <= t1:
            k = (t - t0) / (t1 - t0) if t1 > t0 else 1
            return [a[i] + (b[i] - a[i]) * k for i in range(3)]
    return pts[-1][1]


def pose_bedrock(d, mid, anim, t):
    """Ключі Bedrock -> поза в «людських» знаках, як показує Blockbench 4.10: rotation x,y зі знаком мінус, position x мінус."""
    a = json.load(open(os.path.join(d, mid, mid + ".animation.json")))["animations"].get(anim)
    pose, offs, scl = {}, {}, {}
    if not a:
        return pose, offs, scl
    for bone, ch in a["bones"].items():
        if "rotation" in ch:
            v = interp(ch["rotation"], t)
            pose[bone] = (-v[0], -v[1], v[2])
        if "position" in ch:
            v = interp(ch["position"], t)
            offs[bone] = (-v[0], v[1], v[2])
        if "scale" in ch:
            scl[bone] = tuple(interp(ch["scale"], t))
    return pose, offs, scl


def pose_java(bb, anim, t):
    """.bbmodel формату 4.10, як показує Blockbench / BetterModel."""
    ids = {}

    def walk(n):
        if isinstance(n, dict):
            ids[n["uuid"]] = n["name"]
            for c in n.get("children", []):
                walk(c)
    for n in bb["outliner"]:
        walk(n)
    pose, offs, scl = {}, {}, {}
    for a in bb.get("animations", []):
        if a["name"] != anim:
            continue
        for uid, an in a["animators"].items():
            name = ids.get(uid, an.get("name"))
            by = {}
            for kf in an["keyframes"]:
                dp = kf["data_points"][0]
                by.setdefault(kf["channel"], {})[str(kf["time"])] = [float(dp["x"]), float(dp["y"]), float(dp["z"])]
            if "rotation" in by:
                v = interp(by["rotation"], t)
                pose[name] = (-v[0], -v[1], v[2])
            if "position" in by:
                v = interp(by["position"], t)
                offs[name] = (-v[0], v[1], v[2])
            if "scale" in by:
                scl[name] = tuple(interp(by["scale"], t))
    return pose, offs, scl


def main():
    d, mdir, out = sys.argv[1:4]
    names = sys.argv[4:] or sorted(os.listdir(d))
    S = 220
    rows = []
    for mid in names:
        bb = json.load(open(os.path.join(mdir, mid + ".bbmodel")))
        br = bedrock_to_bb(d, mid)
        anims = [a["name"] for a in bb.get("animations", [])]
        pick = [a for a in ("attack", "walk", "idle") if a in anims][:2] or anims[:1]
        row = Image.new("RGB", (S * 4, S), (30, 31, 42))
        diff_total = 0.0
        for j, an in enumerate(pick):
            L = next(a["length"] for a in bb["animations"] if a["name"] == an)
            t = L * 0.45
            pj, oj, sj = pose_java(bb, an, t)
            pb, ob, sb = pose_bedrock(d, mid, an, t)
            ij = render(bb, pj, yaw=-35, size=S, scale=4.2, center_y=16, ss=1, offs=oj, scl=sj)
            ib = render(br, pb, yaw=-35, size=S, scale=4.2, center_y=16, ss=1, offs=ob, scl=sb)
            diff_total += float(np.abs(np.asarray(ij, float) - np.asarray(ib, float)).mean())
            ImageDraw.Draw(ij).text((5, 4), f"Java {an}", fill=(230, 230, 240))
            ImageDraw.Draw(ib).text((5, 4), f"Bedrock {an}", fill=(255, 220, 120))
            row.paste(ij, (j * 2 * S, 0))
            row.paste(ib, (j * 2 * S + S, 0))
        ImageDraw.Draw(row).text((5, S - 14), mid, fill=(200, 255, 200))
        print(f"{mid:18s} різниця Java/Bedrock: {diff_total / max(1, len(pick)):.2f}")
        rows.append(row)
    img = Image.new("RGB", (S * 4, S * len(rows)))
    for i, r in enumerate(rows):
        img.paste(r, (0, i * S))
    img.save(out)


if __name__ == "__main__":
    main()
