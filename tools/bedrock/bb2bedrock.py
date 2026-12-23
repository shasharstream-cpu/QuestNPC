"""ЗАВЖДИ з --bump: без нової версії пакета Bedrock не побачить змін.
Перетворює .bbmodel (free-формат, per-face UV) у Bedrock geometry + animation + png для GeyserModelEngineExtension.
Вихід: <out>/<model_id>/{<id>.geo.json, <id>.animation.json, <id>.png}"""
import json, sys, os, base64

def neg_rot(r):
    return [-r[0], -r[1], r[2]]

def convert(path, out):
    bb = json.load(open(path))
    mid = os.path.splitext(os.path.basename(path))[0]
    els = {e["uuid"]: e for e in bb["elements"]}
    tw, th = bb["resolution"]["width"], bb["resolution"]["height"]
    bones = []
    names = {}
    def walk(g, parent):
        b = {"name": g["name"], "pivot": [-g["origin"][0], g["origin"][1], g["origin"][2]]}
        if parent:
            b["parent"] = parent
        if any(g.get("rotation", [0, 0, 0])):
            b["rotation"] = neg_rot(g["rotation"])
        cubes = []
        for c in g["children"]:
            if isinstance(c, dict):
                continue
            e = els[c]
            f, t = e["from"], e["to"]
            cube = {"origin": [-t[0], f[1], f[2]], "size": [t[0] - f[0], t[1] - f[1], t[2] - f[2]], "uv": {}}
            if any(e.get("rotation", [0, 0, 0])):
                cube["rotation"] = neg_rot(e["rotation"])
                cube["pivot"] = [-e["origin"][0], e["origin"][1], e["origin"][2]]
            for fn, fd in e["faces"].items():
                if fd.get("texture") is None:
                    continue
                u0, v0, u1, v1 = fd["uv"]
                # Як у Blockbench (експорт/імпорт Bedrock): грані не міняються місцями; верх і низ - з кінця
                if fn in ("up", "down"):
                    cube["uv"][fn] = {"uv": [u1, v1], "uv_size": [u0 - u1, v0 - v1]}
                else:
                    cube["uv"][fn] = {"uv": [u0, v0], "uv_size": [u1 - u0, v1 - v0]}
            cubes.append(cube)
        if cubes:
            b["cubes"] = cubes
        bones.append(b)
        names[g["uuid"]] = g["name"]
        for c in g["children"]:
            if isinstance(c, dict):
                walk(c, g["name"])
    for g in bb["outliner"]:
        walk(g, None)
    geo = {"format_version": "1.12.0", "minecraft:geometry": [{
        "description": {"identifier": "geometry." + mid, "texture_width": tw, "texture_height": th,
                        "visible_bounds_width": 6, "visible_bounds_height": 6, "visible_bounds_offset": [0, 2, 0]},
        "bones": bones}]}
    anims = {}
    for a in bb.get("animations", []):
        ao = {"animation_length": a["length"]}
        if a["loop"] == "loop":
            ao["loop"] = True
        elif a["loop"] == "hold":
            ao["loop"] = "hold_on_last_frame"
        bo = {}
        for uid, an in a["animators"].items():
            bname = names.get(uid, an["name"])
            chans = {}
            for kf in an["keyframes"]:
                dp = kf["data_points"][0]
                v = [float(dp["x"]), float(dp["y"]), float(dp["z"])]
                ch = kf["channel"]
                # Ключі анімацій у .bbmodel уже в просторі Bedrock (Blockbench так їх і зберігає й експортує):
                # їх НЕ перевертаємо. Перевертаються лише повороти кісток і кубиків у спокої (геометрія вище).
                t = "%g" % round(kf["time"], 4)
                val = {"post": v, "lerp_mode": "catmullrom"} if kf.get("interpolation") == "catmullrom" else v
                chans.setdefault(ch, {})[t] = val
            bo[bname] = chans
        ao["bones"] = bo
        anims[a["name"]] = ao
    anim = {"format_version": "1.8.0", "animations": anims}
    d = os.path.join(out, mid)
    os.makedirs(d, exist_ok=True)
    json.dump(geo, open(os.path.join(d, mid + ".geo.json"), "w"), indent=1)
    json.dump(anim, open(os.path.join(d, mid + ".animation.json"), "w"), indent=1)
    src = bb["textures"][0]["source"].split(",", 1)[1]
    open(os.path.join(d, mid + ".png"), "wb").write(base64.b64decode(src))
    print(mid, len(bones), "bones", list(anims))

def bump(rp_dir):
    """Підготувати пакет GeyserModelEngine до перезбирання.

    1) Розширення НЕ перезаписує файли в generated_pack, якщо вони вже є (animations, entity, geometry,
       textures, контролери): без чистки Bedrock і далі отримує старі моделі й старий список анімацій
       (нові анімації випадають, номери анімацій з'їжджають). Тому стару теку відсуваємо вбік
       (видаляти нам не можна) - розширення збере її заново з input під час запуску сервера.
    2) Підняти версію (шаблон і manifest), інакше Bedrock-клієнт бере пакет зі свого кешу
       (той самий uuid + та сама версія).
    Сервер має бути вимкнений: пакет збирається під час запуску."""
    import shutil, time
    gen = os.path.join(rp_dir, "generated_pack")
    tpl = os.path.join(rp_dir, "Templates", "packmanifest.json")
    man = None
    if os.path.isdir(gen):
        mf = os.path.join(gen, "manifest.json")
        man = open(mf).read() if os.path.exists(mf) else None
        old = os.path.join(os.path.dirname(os.path.abspath(rp_dir)), "old-packs")
        os.makedirs(old, exist_ok=True)
        tag = time.strftime("%Y%m%d-%H%M%S")
        shutil.move(gen, os.path.join(old, "generated_pack-" + tag))
        z = gen + ".zip"
        if os.path.exists(z):
            shutil.move(z, os.path.join(old, "generated_pack-" + tag + ".zip"))
        print("стару зібрану теку відсунуто в", old)
    os.makedirs(gen, exist_ok=True)
    if man:
        open(os.path.join(gen, "manifest.json"), "w").write(man)
    for f in (tpl, os.path.join(gen, "manifest.json")):
        if not os.path.exists(f):
            continue
        d = json.load(open(f))
        v = d["header"]["version"]
        v = [v[0], v[1] + 1, 0]
        d["header"]["version"] = v
        for m in d.get("modules", []):
            m["version"] = v
        json.dump(d, open(f, "w"), indent=2)
        print("версія пакета", f, "->", v)


if __name__ == "__main__":
    # python3 bb2bedrock.py <тека input> <моделі.bbmodel...> [--bump <тека ResourcePack розширення>]
    args = sys.argv[1:]
    rp = None
    if "--bump" in args:
        i = args.index("--bump")
        rp = args[i + 1]
        args = args[:i] + args[i + 2:]
    for p in args[1:]:
        convert(p, args[0])
    if rp:
        bump(rp)
