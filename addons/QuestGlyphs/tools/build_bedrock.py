"""Bedrock (Geyser): ресурс-пак QuestGlyphs-Bedrock.mcpack і мапінги Geyser для меблів і предметів аддона.
Запуск: python3 tools/build_bedrock.py <тека-виходу>  (з теки addons/QuestGlyphs).

Меблі на Java - ItemDisplay над бар'єром; у Bedrock дисплеїв немає, тому аддон надсилає Bedrock-гравцям
на місці бар'єра підставний стан jigsaw (його в survival-світі не буває), а цей мапінг малює його моделлю."""
import json, os, shutil, sys, uuid, zipfile
import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from render import render, load_tex
from gen_assets import FLOWS

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NS = os.path.join(ROOT, "resourcepack", "assets", "questglyphs")
OUT = sys.argv[1] if len(sys.argv) > 1 else "/tmp/qg-bedrock"
RP = os.path.join(OUT, "QuestGlyphs-Bedrock")

# Грона гліцинії на Bedrock: стани tripwire, яких у звичайній грі майже не буває (так само в Bedrock.CLUSTER)
CLUSTER_STATES = [f"attached=true,disarmed=true,east={e},north={n},powered=true,south={s},west=true"
                  for e, n, s in (("true", "true", "true"), ("false", "true", "true"), ("true", "false", "true"), ("true", "true", "false"))]
MAGIC = os.path.join(ROOT, "resourcepack", "assets", "questmagic")
# Печаті (так само в коді, Seals.ALL): id і назва для Bedrock
SEALS = [("thurisaz", "Печать Турисаз"), ("raidho", "Печать Райдо"), ("perthro", "Печать Перто"), ("algiz", "Печать Альгіз"),
         ("wisteria", "Печать Вістерії"), ("isa", "Печать Іси"), ("ehwaz", "Печать Ехваз"), ("jera", "Печать Йери"),
         ("ingwaz", "Печать Інгваз"), ("rose", "Печать Виклику Дівчати Трояндового Куща")]

# Стан jigsaw для кожної меблі (так само в коді аддона, Bedrock.FAKE)
FURNITURE = [
    ("glyph_table", "block/glyph_table", "Стіл гліфів", "down_east", 3),
    ("casket", "item/amethyst_casket_empty", "Шкатулка аметистів", "down_north", 0),
    ("casket_charged", "item/amethyst_casket_charged", "Шкатулка аметистів", "down_south", 3),
    ("casket_radiant", "item/amethyst_casket_radiant", "Шкатулка аметистів", "down_west", 6),
    ("concentrator", "block/concentrator", "Концентраційна станція", "up_east", 5),
    ("infuser", "block/infuser", "Наповнювальна станція", "up_north", 4),
    ("lightning_catcher", "block/lightning_catcher", "Ловець Блискавок", "up_south", 3),
    # Менгір відродження з ядра QuestNPC (модель для Bedrock: руни намальовані на камені)
    ("menhir", "@" + os.path.join(os.path.dirname(ROOT), "..", "tools", "menhir", "menhir_bedrock_model.json"), "Менгір відродження", "up_west", 7),
]


# Меблі на підставному блоці командного ланцюга (стани jigsaw зайняті, structure_block зайняв QuestTP);
# repeating_command_block[conditional=true,facing=...] гравці не мають, адміни ставлять рідко. Так само в Bedrock.FAKE
STRUCT = [("spell_table", "block/spell_table", "Стіл Заклинача", "down", 3)]

# Вівтар 2×2: Bedrock не малює блок більший за ~1×1, тож модель ріжемо на 4 чверті (кожна - свій стан jigsaw).
# Модель вівтаря - 16 одиниць на 2 блоки (на Java дисплей ×2), тож чверть = 8×8 одиниць, розтягнута ×2.
BIG = [("ritual_altar", "block/ritual_altar", "Ритуальний Вівтар", ["west_up", "east_up", "north_up", "south_up"], 3)]
UVAX = {  # грань -> (вісь u, напрям), (вісь v, напрям) у координатах Java-моделі
    "north": ((0, -1), (1, -1)), "south": ((0, 1), (1, -1)), "east": ((2, -1), (1, -1)),
    "west": ((2, 1), (1, -1)), "up": ((0, 1), (2, 1)), "down": ((0, 1), (2, -1))}


def clip_uv(uv, ax_u, ax_v, f, t, nf, nt):
    u0, v0, u1, v1 = uv
    out = [u0, v0, u1, v1]
    for (axis, sgn), (i0, i1) in ((ax_u, (0, 2)), (ax_v, (1, 3))):
        a, b = f[axis], t[axis]
        if b - a <= 0 or (nf[axis] == a and nt[axis] == b):
            continue
        lo, hi = uv[i0], uv[i1]
        if sgn > 0:
            out[i0] = lo + (nf[axis] - a) / (b - a) * (hi - lo)
            out[i1] = lo + (nt[axis] - a) / (b - a) * (hi - lo)
        else:
            out[i0] = lo + (b - nt[axis]) / (b - a) * (hi - lo)
            out[i1] = lo + (b - nf[axis]) / (b - a) * (hi - lo)
    return [round(x, 4) for x in out]


def split_big(model, qx, qz):
    """Чверть моделі 2×2: елементи без повороту обрізаються по межі чверті, з поворотом - ідуть туди, де їхній центр."""
    x0, z0 = qx * 8, qz * 8
    els = []
    for e in model["elements"]:
        f, t = e["from"], e["to"]
        if "rotation" in e and max(t[0] - f[0], t[2] - f[2]) > 6:
            # велике повернуте тіло не влазить у чверть: на Bedrock воно рівне й ріжеться, як решта
            e = {k: v for k, v in e.items() if k != "rotation"}
        if "rotation" in e:
            cx, cz = (f[0] + t[0]) / 2, (f[2] + t[2]) / 2
            if (cx >= 8) != bool(qx) or (cz >= 8) != bool(qz):
                continue
            nf, nt = list(f), list(t)
        else:
            lo_x, hi_x = (-99, 8) if qx == 0 else (8, 99)
            lo_z, hi_z = (-99, 8) if qz == 0 else (8, 99)
            nf = [max(f[0], lo_x), f[1], max(f[2], lo_z)]
            nt = [min(t[0], hi_x), t[1], min(t[2], hi_z)]
            if nt[0] - nf[0] <= 0.001 or nt[2] - nf[2] <= 0.001:
                continue
        faces = {}
        for name, fc in e["faces"].items():
            # внутрішні грані на розрізі не потрібні
            if (name == "east" and nt[0] < t[0]) or (name == "west" and nf[0] > f[0]) \
                    or (name == "south" and nt[2] < t[2]) or (name == "north" and nf[2] > f[2]):
                continue
            fc2 = dict(fc)
            if "rotation" not in e:
                fc2["uv"] = clip_uv(fc["uv"], *UVAX[name], f, t, nf, nt)
            faces[name] = fc2
        sc = lambda v: [round((v[0] - x0) * 2, 4), round(v[1] * 2, 4), round((v[2] - z0) * 2, 4)]
        e2 = {"from": sc(nf), "to": sc(nt), "faces": faces}
        if "rotation" in e:
            r = dict(e["rotation"]); r["origin"] = sc(r["origin"]); e2["rotation"] = r
        els.append(e2)
    return {"textures": model["textures"], "elements": els}


# Java-предмет, на якому живе модель questmagic (як у MagicItems / Wisteria)
def magic_base(mid):
    if mid.startswith(("focus_", "stylus", "thunder_stylus")):
        return "minecraft:stick"
    if mid in ("lady_sword", "valk_spear"):
        return "minecraft:iron_sword"
    if mid == "wisteria_sapling":
        return "minecraft:cherry_sapling"
    if mid.startswith("guide_"):
        return "minecraft:book"
    return "minecraft:paper"


def magic_items():
    out = []
    for f in sorted(os.listdir(os.path.join(MAGIC, "items"))):
        mid = f[:-5]
        ref = json.load(open(os.path.join(MAGIC, "items", f)))["model"]["model"]
        ns, path = ref.split(":")
        model = json.load(open(os.path.join(ROOT, "resourcepack", "assets", ns, "models", path + ".json")))
        out.append((mid, magic_base(mid), model))
    return out


MAGIC_TITLES = {"parchment": "Пергамент заклинання", "pouch": "Сумочка компонентів", "pouch_full": "Сумочка компонентів",
                "stylus": "Стилус Заклинача", "thunder_stylus": "Громовий стилус", "wisteria_petals": "Пелюстки гліцинії",
                "wisteria_sapling": "Саджанець гліцинії", "wisteria_cluster": "Грона гліцинії",
                "lady_sword": "Меч Дівчати Трояндового Куща",
                "valk_spear": "Спис Валькірії",
                "guide_spell": "Книга Заклинача", "guide_glyph": "Нотатки Різьбяра Гліфів",
                "guide_ritual": "Введення в Ритуалістику"}


def conv_cube(el, mat_of):
    f, t = el["from"], el["to"]
    size = [round(t[i] - f[i], 4) for i in range(3)]
    cube = {"origin": [round(-(t[0] - 8), 4), round(f[1], 4), round(f[2] - 8, 4)], "size": size, "uv": {}}
    for face, fc in el["faces"].items():
        u0, v0, u1, v1 = fc["uv"]
        uv = ({"uv": [u1, v1], "uv_size": [round(u0 - u1, 4), round(v0 - v1, 4)]} if face in ("up", "down")
              else {"uv": [u0, v0], "uv_size": [round(u1 - u0, 4), round(v1 - v0, 4)]})
        uv["material_instance"] = mat_of(fc["texture"])
        cube["uv"][face] = uv
    if "rotation" in el:
        r = el["rotation"]
        o = r["origin"]
        a = r["angle"]
        cube["pivot"] = [round(-(o[0] - 8), 4), round(o[1], 4), round(o[2] - 8, 4)]
        cube["rotation"] = {"x": [-a, 0, 0], "y": [0, -a, 0], "z": [0, 0, a]}[r["axis"]]
    return cube


def tex_path(ref):
    ns, path = ref.split(":")
    if ns == "questnpc":
        return os.path.join(os.path.dirname(os.path.dirname(ROOT)), "resourcepack", "assets", ns, "textures", path + ".png")
    return os.path.join(ROOT, "resourcepack", "assets", ns, "textures", path + ".png")


def icon(model, out, size=64, fit=False):
    texs = {k: np.asarray(Image.open(tex_path(v)).convert("RGBA")).astype(np.float32)
            for k, v in model["textures"].items() if not v.startswith("#")}
    big = render(model, None, size=size * 4, yaw=40, pitch=26, scale=size * 4 / 30, center_y=8, texs=texs, bg=(255, 0, 255))
    arr = np.asarray(big).copy()
    mask = ~((arr[..., 0] > 150) & (arr[..., 2] > 150) & (arr[..., 1] < 60))
    arr[~mask] = 0
    im = Image.fromarray(np.dstack([arr, (mask * 255).astype(np.uint8)]), "RGBA")
    if fit and im.getbbox():
        # тонкі предмети (фокуси) займають крихту кадру: обрізати й вписати в квадрат
        im = im.crop(im.getbbox())
        side = max(im.size)
        sq = Image.new("RGBA", (side, side), (0, 0, 0, 0))
        sq.paste(im, ((side - im.width) // 2, (side - im.height) // 2))
        im = sq
    im.resize((size, size), Image.LANCZOS).save(out)


def main():
    shutil.rmtree(OUT, ignore_errors=True)
    for d in ("models/blocks", "textures/blocks", "textures/items"):
        os.makedirs(os.path.join(RP, d))
    terrain, items_tex = {}, {}
    blocks_overrides = {}

    def mi(tex, lit=False):
        return {"texture": tex, "render_method": "alpha_test", "face_dimming": not lit, "ambient_occlusion": not lit}

    todo = [(fid, json.load(open(mpath[1:] if mpath.startswith("@") else os.path.join(NS, "models", mpath + ".json"))),
             title, state, light) for fid, mpath, title, state, light in FURNITURE]
    for fid, mpath, title, states, light in BIG:
        whole = json.load(open(os.path.join(NS, "models", mpath + ".json")))
        icon(whole, os.path.join(RP, "textures", "items", fid + ".png"))
        items_tex["questglyphs." + fid] = {"textures": ["textures/items/" + fid]}
        for i, (qx, qz) in enumerate(((0, 0), (1, 0), (0, 1), (1, 1))):
            todo.append((f"{fid}_{qx}{qz}", split_big(whole, qx, qz), title, states[i], light))
    todo += [(fid, json.load(open(os.path.join(NS, "models", mpath + ".json"))), title, "struct:" + state, light)
             for fid, mpath, title, state, light in STRUCT]
    struct_overrides = {}
    for fid, m, title, state, light in todo:
        mats = {}
        for key, ref in m["textures"].items():
            if key == "particle":
                continue
            tname = ref.split("/")[-1]
            dst = os.path.join(RP, "textures", "blocks", tname + ".png")
            if not os.path.exists(dst):
                shutil.copy(tex_path(ref), dst)
            terrain["questglyphs." + tname] = {"textures": "textures/blocks/" + tname}
            mats[key] = "questglyphs." + tname
        cubes = [conv_cube(e, lambda t: t.lstrip("#")) for e in m["elements"]]
        geo = {"format_version": "1.16.0", "minecraft:geometry": [{
            "description": {"identifier": "geometry.questglyphs." + fid, "texture_width": 16, "texture_height": 16,
                            "visible_bounds_width": 2, "visible_bounds_height": 2.5, "visible_bounds_offset": [0, 1, 0]},
            "bones": [{"name": "root", "pivot": [0, 0, 0], "cubes": cubes}]}]}
        json.dump(geo, open(os.path.join(RP, "models", "blocks", fid + ".geo.json"), "w"), indent=1)
        inst = {"*": mi(next(iter(mats.values())))}
        for key, tex in mats.items():
            inst[key] = mi(tex, key in ("crystal", "rune", "rune_stone") and light > 0)
        target = struct_overrides if state.startswith("struct:") else blocks_overrides
        key = "conditional=true,facing=" + state[7:] if state.startswith("struct:") else "orientation=" + state
        target[key] = {
            "display_name": title, "geometry": "geometry.questglyphs." + fid,
            "material_instances": inst, "light_emission": light, "light_dampening": 0}
        icon(m, os.path.join(RP, "textures", "items", fid + ".png"))
        items_tex["questglyphs." + fid] = {"textures": ["textures/items/" + fid]}

    # іконки гліфів і аметистів - ті самі текстури, що на Java
    for fid, _, _ in FLOWS:
        for lvl in (1, 2, 3):
            n = f"glyph_{fid}_{lvl}"
            shutil.copy(os.path.join(NS, "textures", "item", n + ".png"), os.path.join(RP, "textures", "items", n + ".png"))
            items_tex["questglyphs." + n] = {"textures": ["textures/items/" + n]}
    for n in ("charged_amethyst", "charged_amethyst_conc", "charged_amethyst_inf", "radiant_amethyst"):
        shutil.copy(os.path.join(NS, "textures", "item", n + ".png"), os.path.join(RP, "textures", "items", n + ".png"))
        items_tex["questglyphs." + n] = {"textures": ["textures/items/" + n]}

    # усі предмети магії (questmagic): пласкі - тією ж текстурою, об'ємні (фокуси) - відрендереною іконкою
    for mid, base, model in magic_items():
        out = os.path.join(RP, "textures", "items", "qm_" + mid + ".png")
        if model.get("parent", "").startswith("minecraft:item/"):
            shutil.copy(tex_path(model["textures"]["layer0"]), out)
        else:
            icon(model, out, fit=True)
        items_tex["questmagic." + mid] = {"textures": ["textures/items/qm_" + mid]}

    # грона гліцинії: на Java це ItemDisplay, а Bedrock-гравцям аддон шле підставну нитку-розтяжку (рідкісні стани) у повітря
    # під листям; тут він малюється двома схрещеними площинами (верх і низ грона, звичайне й світне)
    shutil.copy(os.path.join(MAGIC, "textures", "item", "wisteria_cluster.png"), os.path.join(RP, "textures", "blocks", "wisteria_cluster.png"))
    terrain["questmagic.wisteria_cluster"] = {"textures": "textures/blocks/wisteria_cluster"}
    for half, v0 in (("upper", 0), ("lower", 8)):
        cubes = []
        for ang in (45, -45):
            cubes.append({"origin": [-8, 0, 0], "size": [16, 16, 0], "pivot": [0, 8, 0], "rotation": [0, ang, 0],
                          "uv": {f: {"uv": [0, v0], "uv_size": [8, 8], "material_instance": "*"} for f in ("north", "south")}})
        geo = {"format_version": "1.16.0", "minecraft:geometry": [{
            "description": {"identifier": "geometry.questmagic.wisteria_" + half, "texture_width": 16, "texture_height": 16,
                            "visible_bounds_width": 2, "visible_bounds_height": 2, "visible_bounds_offset": [0, 0.5, 0]},
            "bones": [{"name": "root", "pivot": [0, 0, 0], "cubes": cubes}]}]}
        json.dump(geo, open(os.path.join(RP, "models", "blocks", "wisteria_" + half + ".geo.json"), "w"), indent=1)
    empty = {"origin": [0, 0, 0], "size": [0, 0, 0]}
    cluster_overrides = {}
    for state, half, glow in zip(CLUSTER_STATES, ("upper", "lower", "upper", "lower"), (False, False, True, True)):
        cluster_overrides[state] = {
            "display_name": "Грона гліцинії", "geometry": "geometry.questmagic.wisteria_" + half,
            "material_instances": {"*": {"texture": "questmagic.wisteria_cluster", "render_method": "alpha_test",
                                         "face_dimming": False, "ambient_occlusion": False}},
            "light_emission": 9 if glow else 0, "light_dampening": 0,
            "collision_box": empty, "selection_box": empty}

    json.dump({"resource_pack_name": "questglyphs", "texture_name": "atlas.terrain", "padding": 8, "num_mip_levels": 4,
               "texture_data": terrain}, open(os.path.join(RP, "textures", "terrain_texture.json"), "w"), indent=2)
    json.dump({"resource_pack_name": "questglyphs", "texture_name": "atlas.items", "texture_data": items_tex},
              open(os.path.join(RP, "textures", "item_texture.json"), "w"), indent=2)
    ns = uuid.UUID("3b7d2a91-5c4e-4f1a-8e2d-9a6b1c0d7f22")
    json.dump({"format_version": 2, "header": {"name": "QuestGlyphs", "description": "Гліфи, аметисти, шкатулка й станції QuestGlyphs для Bedrock (Geyser)",
               "uuid": str(uuid.uuid5(ns, "header")), "version": [1, 0, 16], "min_engine_version": [1, 21, 0]},
               "modules": [{"type": "resources", "uuid": str(uuid.uuid5(ns, "module")), "version": [1, 0, 16]}]},
              open(os.path.join(RP, "manifest.json"), "w"), indent=2, ensure_ascii=False)
    Image.open(os.path.join(RP, "textures", "items", "concentrator.png")).resize((128, 128), Image.LANCZOS).save(os.path.join(RP, "pack_icon.png"))
    with zipfile.ZipFile(os.path.join(OUT, "QuestGlyphs-Bedrock.mcpack"), "w", zipfile.ZIP_DEFLATED) as z:
        for base, _, files in os.walk(RP):
            for f in files:
                p = os.path.join(base, f)
                z.write(p, os.path.relpath(p, RP))

    # ---- мапінги Geyser
    first = FURNITURE[0]
    blocks = {"minecraft:jigsaw": {
        "name": "questglyphs_furniture", "display_name": "Меблі QuestGlyphs",
        "only_override_states": True, "included_in_creative_inventory": False,
        **{k: v for k, v in blocks_overrides["orientation=" + first[3]].items() if k != "display_name"},
        "state_overrides": blocks_overrides}}
    first_st = next(iter(struct_overrides.values()))
    blocks["minecraft:repeating_command_block"] = {
        "name": "questglyphs_furniture2", "display_name": "Меблі QuestGlyphs",
        "only_override_states": True, "included_in_creative_inventory": False,
        **{k: v for k, v in first_st.items() if k != "display_name"},
        "state_overrides": struct_overrides}
    first_cl = cluster_overrides[CLUSTER_STATES[0]]
    blocks["minecraft:tripwire"] = {
        "name": "questmagic_wisteria_cluster", "display_name": "Грона гліцинії",
        "only_override_states": True, "included_in_creative_inventory": False,
        **{k: v for k, v in first_cl.items() if k != "display_name"},
        "state_overrides": cluster_overrides}
    os.makedirs(os.path.join(OUT, "custom_mappings"), exist_ok=True)
    json.dump({"format_version": 1, "blocks": blocks}, open(os.path.join(OUT, "custom_mappings", "questglyphs_blocks.json"), "w"),
              indent=2, ensure_ascii=False)

    def d(model, name, icon_name, **opts):
        return {"type": "definition", "model": "questglyphs:" + model, "bedrock_identifier": "questglyphs:" + model,
                "display_name": name, "bedrock_options": {"icon": "questglyphs." + icon_name, "allow_offhand": True, **opts}}
    paper = [d(fid, title, fid) for fid, _, title, _, _ in FURNITURE if fid != "menhir"]
    paper += [d(fid, title, fid) for fid, _, title, _, _ in BIG + STRUCT]
    seal_titles = dict(("seal_" + sid, t) for sid, t in SEALS)
    by_base = {"minecraft:paper": paper, "minecraft:stick": [], "minecraft:cherry_sapling": [], "minecraft:iron_sword": [], "minecraft:book": []}
    for mid, base, _ in magic_items():
        title = seal_titles.get(mid) or MAGIC_TITLES.get(mid) or mid.replace("_", " ")
        by_base[base].append({"type": "definition", "model": "questmagic:" + mid, "bedrock_identifier": "questmagic:" + mid,
                              "display_name": title, "bedrock_options": {"icon": "questmagic." + mid, "allow_offhand": True,
                                                                          **({"display_handheld": True} if base in ("minecraft:stick", "minecraft:iron_sword") else {})}})
    roman = {1: "I", 2: "II", 3: "III"}
    echo = [d(f"glyph_{fid}_{l}", f"Гліф: {title} {roman[l]}", f"glyph_{fid}_{l}") for fid, title, _ in FLOWS for l in (1, 2, 3)]
    shard = [d("charged_amethyst", "Заряджений аметист", "charged_amethyst"),
             d("charged_amethyst_conc", "Заряджений аметист", "charged_amethyst_conc"),
             d("charged_amethyst_inf", "Заряджений аметист", "charged_amethyst_inf"),
             d("radiant_amethyst", "Сяючий аметист", "radiant_amethyst")]
    json.dump({"format_version": 2, "items": {"minecraft:paper": paper, "minecraft:stick": by_base["minecraft:stick"],
                                           "minecraft:cherry_sapling": by_base["minecraft:cherry_sapling"],
                                           "minecraft:iron_sword": by_base["minecraft:iron_sword"],
                                           "minecraft:book": by_base["minecraft:book"],
                                           "minecraft:echo_shard": echo, "minecraft:amethyst_shard": shard}},
              open(os.path.join(OUT, "custom_mappings", "questglyphs_items.json"), "w"), indent=2, ensure_ascii=False)
    print("built", OUT)


if __name__ == "__main__":
    main()
