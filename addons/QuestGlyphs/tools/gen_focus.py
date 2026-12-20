"""3D-моделі магічних фокусів (Суха Гілка, Мідний Кинджал у 4 стадіях окислення, Кремнієвий Ніж, Кістяний Скіпетр,
Амулет Блукача, Кадило Згарища, Ехо-Ліхтар, Око Краю на Жердині, Гримуар Заклинателя).
Пише textures/item/focus/*.png, models/item/focus_*.json і items/focus_*.json у resourcepack/assets/questmagic.
Запуск: python3 -B tools/gen_focus.py [превʼю.png]  (з addons/QuestGlyphs)."""
import json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QM = os.path.join(ROOT, "resourcepack", "assets", "questmagic")

def hx(s): s=s.lstrip('#'); return np.array([int(s[i:i+2],16) for i in (0,2,4)],np.float32)

def tex(base, var=18, seed=0, spots=None, grain=None, stripes=None):
    rnd = np.random.default_rng(seed)
    t = np.zeros((16,16,4),np.float32); t[...,3]=255
    b = hx(base)
    n = rnd.normal(0, var, (16,16,1))
    t[...,:3] = b + n
    if grain:  # vertical wood grain
        for x in range(16):
            t[:,x,:3] += (rnd.random()-0.5)*grain
    if stripes:
        c, every = stripes
        for y in range(0,16,every): t[y,:,:3] = hx(c) + rnd.normal(0,8,(16,1))
    if spots:
        for c, k in spots:
            for _ in range(k):
                x, y = rnd.integers(0,16,2); t[y,x,:3] = hx(c) + rnd.normal(0,10,3)
                if rnd.random()<.6 and x<15: t[y,x+1,:3] = hx(c) + rnd.normal(0,10,3)
    t[...,:3] = np.clip(t[...,:3],0,255)
    return t

T = {
 "dead": tex("#4a4038",14,1,grain=30,spots=[("#2b241f",14)]),
 "twig": tex("#5c5045",12,2,grain=20),
 "string": tex("#d8d2c4",10,3,stripes=("#a49c8c",3)),
 "leather": tex("#3b2418",12,4,stripes=("#24140c",3)),
 "copper": tex("#c8703f",16,5,spots=[("#e8a070",10),("#8d4a2a",10)]),
 "exposed": tex("#a8805e",14,37,spots=[("#c8703f",14),("#6fa88a",10)]),
 "weathered": tex("#6f9a78",14,38,spots=[("#a8805e",12),("#4f8a6e",12)]),
 "patina": tex("#5aa58a",14,6,spots=[("#c8703f",12),("#3f7f6a",14),("#8fd3b5",8)]),
 "copdark": tex("#6e3a22",10,7),
 "flint": tex("#3a3a3e",16,8,spots=[("#5a5a60",16),("#232327",12)]),
 "blood": tex("#5e1414",12,9,spots=[("#8a1f1f",10)]),
 "bone": tex("#d9d2b8",12,10,spots=[("#b8af92",14)]),
 "calcite": tex("#e4e4e0",10,11,spots=[("#bcbcb8",18)]),
 "amethyst": tex("#9a5cc6",22,12,spots=[("#d7a8ff",14),("#6a3a96",10)]),
 "stray": tex("#a9b9bf",12,13,spots=[("#7d8e96",14),("#cfe2e8",8)]),
 "socket": tex("#111418",4,14),
 "ice": tex("#8fb6f2",14,15,spots=[("#c8dcff",14),("#6e94d6",8)]),
 "icyglow": tex("#9ff4ff",10,16),
 "chain": tex("#3c4048",14,17,stripes=("#22252a",2)),
 "black": tex("#2a2426",12,18,spots=[("#3d3335",16),("#161214",10)]),
 "gold": tex("#e0b33a",18,19,spots=[("#fff07a",8),("#9a6c1a",8)]),
 "ember": tex("#ff8a1e",26,20,spots=[("#ffd34a",16),("#c4380c",10)]),
 "smoke": tex("#6a6670",12,21),
 "blaze": tex("#f2c23a",20,22,spots=[("#ffef8a",12),("#c47a10",10)]),
 "deep": tex("#3a3a44",12,23,spots=[("#2a2a32",16)]),
 "sculk": tex("#0d2a33",10,24,spots=[("#1f5a66",16),("#05141a",10)]),
 "sculkglow": tex("#2de0e8",18,25,spots=[("#b8fbff",14)]),
 "echo": tex("#0a3a44",12,26,spots=[("#1fb2b8",14),("#6cf2f2",6)]),
 "obsidian": tex("#1a1124",10,27,spots=[("#3b2160",14),("#0a0610",10)]),
 "purpur": tex("#a77ba7",12,28,spots=[("#c9a2c9",14),("#7d5a7d",10)]),
 "eye": tex("#2f8a6a",18,29,spots=[("#6fe0b0",14),("#1b5c46",12)]),
 "pupil": tex("#0b1f17",6,30),
 "chorus": tex("#8a5a9a",16,31,spots=[("#c792d6",10)]),
 "book": tex("#1d2b22",10,32,spots=[("#2c4234",14),("#0f1812",10)]),
 "pages": tex("#e8dfc2",8,33,stripes=("#b8ac8c",2)),
 "emerald": tex("#2cd36a",20,34,spots=[("#a8ffcc",12),("#128a3e",10)]),
 "fang": tex("#e8e4d4",10,35,spots=[("#a8a294",8)]),
 "bush": tex("#6b5a3a",14,36,grain=20),
}
EMIT = {"amethyst","icyglow","ember","sculkglow","emerald","blaze","eye"}

def box(f, t, tx, rot=None, emit=None, tint=1.0):
    faces = {}
    dx,dy,dz = [abs(t[i]-f[i]) for i in range(3)]
    dims = {"north":(dx,dy),"south":(dx,dy),"east":(dz,dy),"west":(dz,dy),"up":(dx,dz),"down":(dx,dz)}
    for k,(w,h) in dims.items():
        faces[k] = {"texture":"#"+tx, "uv":[0,0,min(16,max(w,1)),min(16,max(h,1))]}
    e = {"from":list(f),"to":list(t),"faces":faces,"_tint":tint}
    if rot: e["rotation"] = {"origin":rot[2], "axis":rot[0], "angle":rot[1]}
    if (emit if emit is not None else tx in EMIT): e["shade"] = False
    return e

def cbox(cx, y0, cz, w, h, d, tx, **k):
    return box((cx-w/2,y0,cz-d/2),(cx+w/2,y0+h,cz+d/2),tx,**k)

# ---------------- моделі ----------------
def dry_branch():
    E = [cbox(8,0,8,1.6,19,1.6,"dead")]
    for y in (3.5,6.0): E.append(cbox(8,y,8,2.1,0.8,2.1,"string"))
    E.append(cbox(8,5.2,8,2.0,0.4,2.0,"string"))
    E += [box((8,13,7.4),(12,14,8.6),"twig",rot=("z",22.5,[8,13,8])),
          box((4.5,15,7.5),(8,15.8,8.5),"twig",rot=("z",-22.5,[8,15,8])),
          box((8,17,7.6),(11,17.7,8.4),"twig",rot=("z",45,[8,17,8])),
          box((7.5,18.5,6),(8.4,22,7),"bush",rot=("x",-22.5,[8,18.5,8])),
          box((5,18.6,7.6),(8,19.3,8.4),"bush",rot=("z",-45,[8,18.6,8])),
          box((7.6,18.6,8.6),(8.4,21.5,9.4),"bush",rot=("x",22.5,[8,18.6,8])),
          cbox(8.6,9,9.2,0.7,2.2,0.7,"string"), cbox(8.6,8,9.2,1.1,1.1,1.1,"bone")]
    return E

def copper_dagger(mat):
    E = [cbox(8,-1.5,8,2.2,1.6,2.2,"copdark" if mat=="copper" else mat),
         cbox(8,0,8,1.4,5.2,1.4,"leather"),
         cbox(8,5.2,8,7,1.2,2.0,mat), cbox(3.8,5.0,8,1.2,1.8,1.6,mat), cbox(12.2,5.0,8,1.2,1.8,1.6,mat),
         cbox(8,5.5,9.1,1.3,0.9,0.4,"blood" if mat in ("weathered","patina") else "amethyst")]
    w = 3.2; y = 6.4
    for i in range(7):
        h = 1.8; E.append(cbox(8,y,8,w,h,0.8,mat)); E.append(cbox(8,y,8,0.5,h,0.9,"copdark"))
        y += h; w -= 0.42
    E.append(cbox(8,y,8,0.6,1.0,0.6,mat))
    return E

def flint_knife():
    E = [cbox(8,-1,8,1.8,6.2,1.8,"bone"), cbox(8,0.5,8,2.2,0.6,2.2,"string"), cbox(8,2.2,8,2.2,0.6,2.2,"string"),
         cbox(8,4.2,8,2.3,0.8,2.3,"leather"),
         cbox(8,5,8,4.4,3,1.6,"flint"),
         box((6.2,7.6,7.3),(10.2,11.6,8.7),"flint",rot=("z",22.5,[8,8,8])),
         box((7,10.5,7.4),(10,14.5,8.6),"flint",rot=("z",-22.5,[8,11,8])),
         box((7.4,13.4,7.5),(9.4,17,8.5),"flint",rot=("z",22.5,[8,14,8])),
         box((7.8,16,7.6),(9,18.6,8.4),"blood",rot=("z",-22.5,[8,16,8])),
         cbox(9.6,-1.5,8,0.5,3,0.5,"string"), cbox(9.6,-3.2,8,1.6,1.7,1.6,"bone"),
         cbox(9.6,-2.8,8.85,0.4,0.4,0.1,"socket"), cbox(10.2,-2.8,8.85,0.4,0.4,0.1,"socket")]
    return E

def bone_scepter():
    E = [cbox(8,-2,8,1.6,16,1.6,"bone")]
    for y in (-2,3,8): E.append(cbox(8,y,8,2.4,1.2,2.4,"bone"))
    E += [cbox(8,13,8,3.4,1.2,3.4,"bone")]
    for a,(ox,oz) in [(22.5,(1,0)),(-22.5,(-1,0))]:
        E.append(box((8+ox*1.4-0.5,13.5,7.5),(8+ox*1.4+0.5,20,8.5),"bone",rot=("z",-a,[8,13.5,8])))
    for a,(ox,oz) in [(22.5,(0,1)),(-22.5,(0,-1))]:
        E.append(box((7.5,13.5,8+oz*1.4-0.5),(8.5,20,8+oz*1.4+0.5),"bone",rot=("x",a,[8,13.5,8])))
    E += [cbox(8,14,8,5,5,5,"calcite"), cbox(8,15,8,5.4,3,3.6,"calcite"),
          cbox(8,15.2,10.3,3.4,2.8,0.6,"amethyst"),
          box((7.2,17,7.2),(8.8,22,8.8),"amethyst",rot=("z",22.5,[8,17,8])),
          box((7.4,17,7.4),(8.6,21,8.6),"amethyst",rot=("x",-22.5,[8,17,8])),
          box((6.4,18,7.5),(7.4,20.5,8.5),"amethyst",rot=("z",-22.5,[7,18,8])),
          cbox(8,23,8,0.9,0.9,0.9,"amethyst")]
    return E

def stray_amulet():
    E = []
    for i in range(6):
        E.append(box((5.2+i*0.45,15+i*1.2,7.6),(6.0+i*0.45,16.4+i*1.2,8.4),"chain",rot=("z",-22.5,[6,15+i*1.2,8])))
        E.append(box((10.0-i*0.45,15+i*1.2,7.6),(10.8-i*0.45,16.4+i*1.2,8.4),"chain",rot=("z",22.5,[10,15+i*1.2,8])))
    E += [cbox(8,13.6,8,3,1.2,2,"chain"),
          cbox(8,6.5,8,6,6,5,"stray"), cbox(8,4.2,8.6,4,2.4,3.6,"stray"),
          cbox(6.6,8.6,10.45,1.6,1.4,0.2,"socket"), cbox(9.4,8.6,10.45,1.6,1.4,0.2,"socket"),
          cbox(6.6,8.9,10.6,0.6,0.6,0.1,"icyglow"), cbox(9.4,8.9,10.6,0.6,0.6,0.1,"icyglow"),
          cbox(8,7.1,10.45,0.8,1,0.2,"socket")]
    for x in (6.6,7.6,8.4,9.4): E.append(cbox(x,4.2,10.45,0.5,0.9,0.2,"bone"))
    E += [cbox(8,12.4,8,6.6,0.8,5.4,"ice"),
          box((4,10,7.3),(5.4,14,8.7),"ice",rot=("z",22.5,[5,10,8])),
          box((10.6,10,7.3),(12,14,8.7),"ice",rot=("z",-22.5,[11,10,8])),
          cbox(6.4,1,8,1,3.2,1,"ice"), cbox(8,0,8,1.1,4.2,1.1,"ice"), cbox(9.6,1.6,8,0.9,2.6,0.9,"ice")]
    return E

def ash_censer():
    E = []
    for i in range(5): E.append(cbox(8,15+i*1.6,8,0.8 if i%2 else 1.2,1.6,1.2 if i%2 else 0.8,"chain"))
    E += [cbox(8,23,8,5,1,1,"blaze"), cbox(5.8,22,8,1,2,1,"blaze"), cbox(10.2,22,8,1,2,1,"blaze"),
          cbox(8,2,8,3,1.2,3,"black"), cbox(8,3,8,6,2,6,"black"), cbox(8,5,8,7.4,4.6,7.4,"black"),
          cbox(8,9.6,8,6,1.6,6,"black"), cbox(8,11.2,8,3.6,1.4,3.6,"black"), cbox(8,12.6,8,1.4,2.4,1.4,"gold"),
          cbox(8,5,8,7.8,0.8,7.8,"gold"), cbox(8,9.2,8,7.8,0.6,7.8,"gold")]
    for x in (5.8,8,10.2): E.append(cbox(x,6.2,11.72,1.0,2.4,0.1,"ember"))
    for z in (5.8,8,10.2): E.append(cbox(11.72,6.2,z,0.1,2.4,1.0,"ember"))
    E += [cbox(8,9.6,8,3.4,1.65,3.4,"ember"),
          cbox(10.5,13.5,9,1.6,1.6,1.6,"smoke"), cbox(11.6,15.6,9.5,2.2,2.2,2.2,"smoke"),
          cbox(10.4,18.4,10,1.4,1.4,1.4,"smoke")]
    return E

def echo_lantern():
    E = [cbox(8,0,8,7,1.2,7,"deep"), cbox(8,1.2,8,6,0.4,6,"sculk"), cbox(8,10,8,7,1.2,7,"deep"), cbox(8,11.2,8,4,1,4,"deep")]
    for x in (5,11):
        for z in (5,11): E.append(cbox(x,1.2,z,1,8.8,1,"deep"))
    E += [cbox(8,12.2,8,1,1.4,1,"chain"), cbox(8,13.6,8,3,0.8,0.8,"chain"),
          cbox(6.9,13.6,8,0.8,2.6,0.8,"chain"), cbox(9.1,13.6,8,0.8,2.6,0.8,"chain"), cbox(8,15.6,8,3,0.8,0.8,"chain"),
          cbox(8,1.6,8,3.6,2,3.6,"sculk"),
          box((6.8,3.4,7.2),(9.2,9.2,8.8),"echo",rot=("y",22.5,[8,6,8])),
          cbox(8,4.4,8,2.0,3.8,2.0,"sculkglow"),
          box((7.3,6,7.3),(8.7,9.6,8.7),"sculkglow",rot=("z",22.5,[8,6,8])),
          cbox(4.3,0.2,8,1.2,6,1.2,"sculk"), cbox(11.6,4,11.6,0.8,4,0.8,"sculk"),
          cbox(8,-1.2,4.4,4,1.2,1,"sculk"), cbox(11.7,8,5,0.6,0.6,0.6,"sculkglow"), cbox(4.3,6.4,8,0.8,0.8,0.8,"sculkglow")]
    return E

def ender_pole():
    E = []
    y = -6
    for i,tx in enumerate(["obsidian","purpur","obsidian","purpur","obsidian"]):
        E.append(cbox(8,y,8,1.6 if tx=="obsidian" else 2.0,4.2 if tx=="obsidian" else 1.2,1.6 if tx=="obsidian" else 2.0,tx))
        y += 4.2 if tx=="obsidian" else 1.2
    E += [cbox(8,y,8,3.6,1.2,3.6,"purpur")]
    for s in (-1,1):
        E.append(box((8+s*2-0.5,y,7.5),(8+s*2+0.5,y+6,8.5),"purpur",rot=("z",-s*22.5,[8+s*2,y,8])))
        E.append(box((7.5,y,8+s*2-0.5),(8.5,y+6,8+s*2+0.5),"purpur",rot=("x",s*22.5,[8,y,8+s*2])))
    ey = y+2.2
    E += [cbox(8,ey,8,4.6,4.6,4.6,"eye"), cbox(8,ey+0.8,8,5.4,3,3.4,"eye"), cbox(8,ey+0.8,8,3.4,3,5.4,"eye"),
          cbox(8,ey+0.9,10.75,0.9,2.8,0.1,"pupil"), cbox(8,ey+0.9,5.25,0.9,2.8,0.1,"pupil"),
          cbox(5.2,y-2.5,8,0.4,2.4,0.4,"chain"), cbox(5.2,y-4,8,1.4,1.4,1.4,"chorus"),
          cbox(10.8,y-1.8,8,0.4,1.8,0.4,"chain"), cbox(10.8,y-3,8,1.0,1.0,1.0,"chorus"),
          cbox(8,ey+5.4,8,0.8,0.8,0.8,"purpur")]
    return E

def grimoire():
    R = ("x",-22.5,[8,8,8])
    E = [box((3,2,6),(13,15,10),"book",rot=R), box((3.6,2.5,6.4),(13.6,14.5,9.6),"pages",rot=R),
         box((2.6,2,6),(3.6,15,10),"book",rot=R),
         box((7,7,9.95),(11,10,10.35),"gold",rot=R), box((8,7.6,10.3),(10,9.4,10.8),"emerald",rot=R),
         box((12,2,5.8),(13.4,3.4,10.2),"gold",rot=R), box((12,13.6,5.8),(13.4,15,10.2),"gold",rot=R),
         box((2.4,2,5.8),(3.8,3.4,10.2),"gold",rot=R), box((2.4,13.6,5.8),(3.8,15,10.2),"gold",rot=R),
         box((13,7.4,7.2),(14.6,9.6,8.8),"gold",rot=R)]
    for i,x in enumerate((4.5,6.5,8.5,10.5)):
        E.append(box((x,0.2,7.4),(x+1,2.2,8.6),"fang",rot=R))
        E.append(box((x+0.2,-0.6,7.6),(x+0.8,0.2,8.4),"fang",rot=R))
    E += [box((5,11,9.95),(6,13,10.3),"gold",rot=R), box((10,11,9.95),(11,13,10.3),"gold",rot=R),
          box((5,4,9.95),(11,5,10.3),"gold",rot=R)]
    return E


MODELS = {
    "wood": (dry_branch(), 4.5),
    "copper": (copper_dagger("copper"), 2.5),
    "copper_1": (copper_dagger("exposed"), 2.5),
    "copper_2": (copper_dagger("weathered"), 2.5),
    "copper_3": (copper_dagger("patina"), 2.5),
    "flint": (flint_knife(), 2.5),
    "amethyst": (bone_scepter(), 4.5),
    "frost": (stray_amulet(), 17.5),
    "ash": (ash_censer(), 20.5),
    "silence": (echo_lantern(), 15.5),
    "wanderer": (ender_pole(), 0.5),
    "master": (grimoire(), 8.0),
}


def rot_xyz(v, r):
    x, y, z = [math.radians(a) for a in r]
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    Rx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Rz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Rx @ Ry @ Rz @ np.array(v, float)


def disp(rot, scale, focus_pt):
    """Перенос, що ставить точку focus_pt моделі в центр (обертання і масштаб навколо 8,8,8)."""
    off = rot_xyz(np.array(focus_pt) - 8, rot) * scale
    t = [round(float(-o), 2) for o in off]
    t = [max(-80, min(80, a)) for a in t]
    return {"rotation": rot, "translation": t, "scale": [scale] * 3}


def bounds(els):
    lo = np.array([1e9] * 3); hi = -lo
    for e in els:
        lo = np.minimum(lo, e["from"]); hi = np.maximum(hi, e["to"])
    return lo, hi


def model_json(key, els, grip):
    lo, hi = bounds(els)
    c = (lo + hi) / 2
    h = float(max(hi - lo))
    gs = min(1.0, 15.0 / h)
    out = []
    used = set()
    for e in els:
        f, t = [max(-16, min(32, a)) for a in e["from"]], [max(-16, min(32, a)) for a in e["to"]]
        el = {"from": [round(a, 3) for a in f], "to": [round(a, 3) for a in t], "faces": {}}
        for k, fc in e["faces"].items():
            name = fc["texture"].lstrip("#")
            used.add(name)
            el["faces"][k] = {"texture": "#" + name, "uv": [round(a, 3) for a in fc["uv"]]}
        if "rotation" in e:
            el["rotation"] = e["rotation"]
        if e.get("shade") is False:
            el["shade"] = False
            el["light_emission"] = 12
        out.append(el)
    g = [8, grip, 8]
    return {
        "textures": {**{n: "questmagic:item/focus/" + n for n in sorted(used)}, "particle": "questmagic:item/focus/" + sorted(used)[0]},
        "gui_light": "front",
        "elements": out,
        "display": {
            "gui": disp([20, -35, -30], round(gs * 0.95, 3), list(c)),
            "ground": disp([0, 0, 0], round(gs * 0.5, 3), list(c)),
            "fixed": disp([0, 180, 0], round(gs * 0.9, 3), list(c)),
            "head": disp([0, 0, 0], 0.8, list(c)),
            "thirdperson_righthand": disp([0, 90, 0], 0.6, g),
            "thirdperson_lefthand": disp([0, -90, 0], 0.6, g),
            "firstperson_righthand": disp([0, -90, 15], 0.55, [g[0], g[1] + 3, g[2]]),
            "firstperson_lefthand": disp([0, 90, -15], 0.55, [g[0], g[1] + 3, g[2]]),
        },
    }


if __name__ == "__main__":
    os.makedirs(os.path.join(QM, "textures", "item", "focus"), exist_ok=True)
    for n, t in T.items():
        Image.fromarray(np.clip(t, 0, 255).astype(np.uint8), "RGBA").save(os.path.join(QM, "textures", "item", "focus", n + ".png"))
    for key, (els, grip) in MODELS.items():
        with open(os.path.join(QM, "models", "item", "focus_" + key + ".json"), "w", encoding="utf-8") as f:
            json.dump(model_json(key, els, grip), f, ensure_ascii=False)
        with open(os.path.join(QM, "items", "focus_" + key + ".json"), "w", encoding="utf-8") as f:
            json.dump({"model": {"type": "minecraft:model", "model": "questmagic:item/focus_" + key}}, f, ensure_ascii=False, indent=2)
    print("focus models:", len(MODELS))
