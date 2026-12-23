"""Концепти Претендентів для Танцю Валькірій: п'ять блокових моделей у стилі сервера, аркуш для обговорення.
python3 concepts.py <тека_виходу>  ->  contenders_sheet.png і <ім'я>.bbmodel (без анімацій, лише вигляд)."""
import base64, io, json, math, os, random, sys, uuid
import numpy as np
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "animkit"))
from animkit import Model

def hx(s): s = s.lstrip('#'); return np.array([int(s[i:i+2], 16) for i in (0, 2, 4)], float)
U = lambda: str(uuid.uuid4())

class Kit:
    """Мінімальний конструктор .bbmodel: текстура з плиток 16x16, групи-кістки, кубики."""
    def __init__(self, name, seed):
        self.name, self.rnd = name, random.Random(seed)
        self.T = np.zeros((128, 128, 4), np.uint8)
        self.mats, self.elements, self.groups = [], [], {}
    def n(self): return self.rnd.uniform(-1, 1)
    def paint(self, mat, fn):
        i = len(self.mats); self.mats.append(mat)
        sx, sy = (i % 8) * 16, (i // 8) * 16
        for y in range(16):
            for x in range(16):
                c = fn(x, y)
                a = c[3] if len(c) > 3 else 255
                self.T[sy + y, sx + x] = list(np.clip(np.array(c[:3], float), 0, 255).astype(int)) + [a]
    def flat(self, mat, col, noise=8, stripe=None):
        self.paint(mat, lambda x, y: hx(col) + noise * self.n() - (18 if stripe and stripe(x, y) else 0))
    def group(self, name, origin, rot=(0, 0, 0), parent=None):
        g = {"name": name, "origin": list(origin), "rotation": list(rot), "color": 0, "uuid": U(), "export": True,
             "mirror_uv": False, "isOpen": True, "locked": False, "visibility": True, "autouv": 0, "children": []}
        self.groups[name] = (g, parent)
        if parent: self.groups[parent][0]["children"].append(g)
        return name
    def cube(self, frm, to, mat, grp, rot=(0, 0, 0), origin=None):
        frm, to = list(frm), list(to)
        dx, dy, dz = to[0] - frm[0], to[1] - frm[1], to[2] - frm[2]
        i = self.mats.index(mat); sx, sy = (i % 8) * 16, (i // 8) * 16
        uv = lambda a, b: [sx, sy, sx + max(1, min(16, round(a))), sy + max(1, min(16, round(b)))]
        faces = {"north": uv(dx, dy), "south": uv(dx, dy), "east": uv(dz, dy), "west": uv(dz, dy), "up": uv(dx, dz), "down": uv(dx, dz)}
        e = {"name": f"{mat}{len(self.elements)}", "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
             "allow_mirror_modeling": True, "from": frm, "to": to, "autouv": 0, "color": 0,
             "origin": list(origin or [(frm[0] + to[0]) / 2, (frm[1] + to[1]) / 2, (frm[2] + to[2]) / 2]),
             "rotation": list(rot), "faces": {k: {"uv": v, "texture": 0} for k, v in faces.items()}, "type": "cube", "uuid": U()}
        self.elements.append(e); self.groups[grp][0]["children"].append(e["uuid"])
    def both(self, frm, to, mat, grp_l, grp_r=None, rot=(0, 0, 0), origin=None):
        """Кубик зліва і дзеркальний справа (X віддзеркалюється)."""
        self.cube(frm, to, mat, grp_l, rot, origin)
        o2 = None if origin is None else [-origin[0], origin[1], origin[2]]
        self.cube([-to[0], frm[1], frm[2]], [-frm[0], to[1], to[2]], mat, grp_r or grp_l, (rot[0], -rot[1], -rot[2]), o2)
    def bb(self):
        buf = io.BytesIO(); Image.fromarray(self.T, "RGBA").save(buf, "PNG")
        return {"meta": {"format_version": "4.10", "model_format": "free", "box_uv": False}, "name": self.name,
                "model_identifier": self.name, "resolution": {"width": 128, "height": 128}, "elements": self.elements,
                "outliner": [g for g, p in self.groups.values() if p is None],
                "textures": [{"name": self.name + ".png", "id": "0", "width": 128, "height": 128, "uv_width": 128, "uv_height": 128,
                              "uuid": U(), "source": "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()}],
                "animations": []}

def skeleton(k, legw=4.0, legh=12, torso=(8, 12, 4), arm=(4, 12, 4), head=8):
    """Кістки людини: root, leg_l/r, body, head, arm_l/r (лівий = +X)."""
    tw, th, td = torso
    k.group("root", (0, 0, 0))
    for s, sd in ((1, "l"), (-1, "r")):
        k.group("leg_" + sd, (s * legw / 2, legh, 0), parent="root")
    k.group("body", (0, legh, 0), parent="root")
    top = legh + th
    k.group("head", (0, top, 0), parent="body")
    for s, sd in ((1, "l"), (-1, "r")):
        k.group("arm_" + sd, (s * (tw / 2 + arm[0] / 2), top - 1.5, 0), parent="body")
    return top

# ======================================================================= 1. Полеглий Хускарл
def huskarl():
    k = Kit("fallen_huscarl", 11)
    k.flat("ghost", "#9fc4d8", 6); k.flat("ghost2", "#7aa2bc", 6)
    k.paint("eye", lambda x, y: hx("#aef6ff") + 10 * k.n())
    k.flat("mail", "#6c737c", 6, lambda x, y: (x + y % 2) % 2 == 0)
    k.flat("rust", "#7a4a2e", 10); k.flat("iron", "#9aa0a8", 8); k.flat("iron2", "#5a6068", 6)
    k.flat("cloak", "#2f4a3a", 8, lambda x, y: x % 4 == 0); k.flat("cloak2", "#1f3328", 6)
    k.flat("leather", "#5a3c24", 8, lambda x, y: y % 4 == 0); k.flat("wood", "#7a5a38", 8, lambda x, y: x % 3 == 0)
    k.flat("paint", "#9a2a26", 8); k.flat("beard", "#d8e6ee", 10, lambda x, y: x % 2 == 0)
    k.flat("axe", "#c8d0d8", 6)
    top = skeleton(k, torso=(9, 12, 5), arm=(4.2, 12, 4.2))
    for s, sd in ((1, "l"), (-1, "r")):
        L = "leg_" + sd
        x = sorted((s * 0.2, s * 4.2))
        k.cube((x[0], 0, -2.2), (x[1], 12, 2.2), "cloak2", L)
        k.cube((x[0] - 0.1, 0, -2.6), (x[1] + 0.1, 2.2, 2.4), "leather", L)
        k.cube((x[0] - 0.15, 2.2, -2.4), (x[1] + 0.15, 7.5, 2.4), "leather", L)       # обмотки
        for yy in (3.2, 4.6, 6.0):
            k.cube((x[0] - 0.2, yy, -2.5), (x[1] + 0.2, yy + 0.4, 2.5), "rust", L)
    B = "body"
    k.cube((-4.5, 12, -2.5), (4.5, 24, 2.5), "mail", B)
    k.cube((-4.7, 11, -2.7), (4.7, 13.5, 2.7), "mail", B)                              # поли кольчуги
    k.cube((-4.8, 13.6, -2.8), (4.8, 15, 2.8), "leather", B)
    k.cube((-1, 13.4, -3.0), (1, 15.2, -2.7), "iron", B)
    k.cube((-4.9, 21, -2.9), (4.9, 24.3, 2.9), "cloak", B)                             # наплічна накидка
    k.cube((-4.6, 8, 2.6), (4.6, 24, 3.3), "cloak", B, (6, 0, 0), (0, 24, 2.9))         # плащ ззаду
    k.cube((-4.6, 7, 2.9), (4.6, 8.4, 3.5), "cloak2", B, (6, 0, 0), (0, 24, 2.9))
    k.cube((-1.2, 22.8, -3.1), (1.2, 24.6, -2.8), "iron", B)                           # фібула
    H = "head"
    k.cube((-4, top, -4), (4, top + 8, 4), "ghost", H)
    k.cube((-2.6, top + 4.2, -4.1), (-0.9, top + 5.0, -4.0), "eye", H)
    k.cube((0.9, top + 4.2, -4.1), (2.6, top + 5.0, -4.0), "eye", H)
    k.cube((-4.3, top + 5.2, -4.4), (4.3, top + 9.2, 4.3), "iron2", H)                 # шолом-спангенхельм
    k.cube((-0.4, top + 5.4, -4.6), (0.4, top + 9.6, 4.5), "iron", H)
    k.cube((-0.5, top + 2.6, -4.7), (0.5, top + 5.4, -4.3), "iron", H)                 # наносник
    k.cube((-3.0, top + 4.0, -4.55), (3.0, top + 4.4, -4.35), "iron", H)                # «окуляри»
    k.cube((-0.6, top + 9.2, -0.6), (0.6, top + 10.0, 0.6), "iron", H)
    k.cube((-3.6, top - 3.5, -4.6), (3.6, top + 3.2, -3.9), "beard", H)                # борода
    k.cube((-1.6, top - 5.5, -4.5), (-0.4, top - 3.4, -3.9), "beard", H)
    k.cube((0.4, top - 5.5, -4.5), (1.6, top - 3.4, -3.9), "beard", H)
    k.cube((-1.6, top - 4.0, -4.55), (1.6, top - 3.6, -4.4), "rust", H)
    for s, sd in ((1, "l"), (-1, "r")):
        A = "arm_" + sd; cx = s * 6.6
        x = sorted((cx - 2.1, cx + 2.1))
        k.cube((x[0], top - 13.5, -2.1), (x[1], top - 1.5, 2.1), "ghost2", A)
        k.cube((x[0] - 0.15, top - 6, -2.25), (x[1] + 0.15, top - 0.8, 2.25), "mail", A)
        k.cube((x[0] - 0.3, top - 13.6, -2.4), (x[1] + 0.3, top - 10.6, 2.4), "leather", A)
    # кругла дерев'яний щит з умбоном у лівій
    k.group("shield", (6.6, top - 12, -2.5), parent="arm_l")
    for i in range(7):
        w = 6.5 * math.cos(math.asin((i - 3) / 3.6))
        k.cube((6.6 - w, top - 12 - 6.3 + i * 1.8, -4.0), (6.6 + w, top - 12 - 6.3 + i * 1.8 + 1.8, -3.2), "wood" if i % 3 else "paint", "shield")
    k.cube((5.3, top - 13.3, -4.6), (7.9, top - 10.7, -3.8), "iron", "shield")
    # данська сокира в правій
    k.group("axe", (-6.6, top - 12, 0), parent="arm_r")
    k.cube((-7.1, top - 20, -0.5), (-6.1, top - 2, 0.5), "wood", "axe")
    k.cube((-7.2, top - 5.5, -0.3), (-6.0, top + 1, 0.3), "axe", "axe")
    k.cube((-10.5, top - 4.5, -0.25), (-7.1, top + 0.5, 0.25), "axe", "axe")
    k.cube((-11.2, top - 5.5, -0.2), (-10.3, top + 1.5, 0.2), "iron", "axe")
    pose = {"arm_r": (-30, 0, 18), "arm_l": (-40, 25, -6), "axe": (-50, 0, 0), "head": (0, -10, 0), "leg_l": (-6, 0, 0), "leg_r": (8, 0, 0)}
    return k, pose, "Полеглий Хускарл", "сокира, круглий щит, стіна щитів"

# ======================================================================= 2. Тінь Лучниці
def archer():
    k = Kit("shadow_archer", 12)
    k.flat("skin", "#b9c2d6", 5); k.paint("eye", lambda x, y: hx("#d6a8ff") + 10 * k.n())
    k.flat("hood", "#2b2638", 8, lambda x, y: x % 4 == 0); k.flat("hood2", "#1c1826", 6)
    k.paint("smoke", lambda x, y: list(hx("#3e3552") + 10 * k.n()) + [int(200 - 9 * y)])
    k.flat("leather", "#4a3a3a", 8, lambda x, y: y % 3 == 0); k.flat("strap", "#2e2222", 6)
    k.flat("bow", "#6e4a2e", 8, lambda x, y: y % 4 == 0); k.flat("string", "#d8d0c8", 2)
    k.flat("arrow", "#8a6a48", 6); k.flat("fletch", "#6a4a8a", 8); k.flat("mask", "#141018", 4)
    k.flat("silver", "#b8bcc8", 6)
    top = skeleton(k, torso=(7, 12, 3.6), arm=(3, 12, 3))
    for s, sd in ((1, "l"), (-1, "r")):
        L = "leg_" + sd; x = sorted((s * 0.2, s * 3.6))
        k.cube((x[0], 0, -1.8), (x[1], 12, 1.8), "hood2", L)
        k.cube((x[0] - 0.1, 0, -2.2), (x[1] + 0.1, 5, 2.0), "leather", L)
    B = "body"
    k.cube((-3.5, 12, -1.8), (3.5, 24, 1.8), "leather", B)
    k.cube((-3.7, 16, -2.0), (3.7, 24.2, 2.0), "hood", B)
    k.cube((-0.4, 12, -2.1), (0.4, 24, 2.1), "strap", B, (0, 0, 35), (0, 18, 0))
    # димний розірваний плащ до землі
    for i, (x0, ln) in enumerate([(-3.8, 20), (-2.2, 23), (-0.6, 21), (1.0, 24), (2.4, 19)]):
        k.cube((x0, 24 - ln, 1.9), (x0 + 1.7, 24, 2.5 + 0.1 * i), "hood" if i % 2 else "hood2", B, (8, 0, 0), (0, 24, 2))
        k.cube((x0, 24 - ln - 4, 2.0), (x0 + 1.7, 24 - ln, 2.6), "smoke", B, (8, 0, 0), (0, 24, 2))
    # сагайдак
    k.cube((-2.6, 15, 2.6), (0.2, 24, 4.6), "leather", B, (0, 0, -20), (-1, 19, 3.6))
    for j in range(4):
        k.cube((-2.3 + j * 0.6, 23.5, 3.0 + (j % 2) * 0.6), (-1.9 + j * 0.6, 26.5, 3.4 + (j % 2) * 0.6), "fletch", B, (0, 0, -20), (-1, 19, 3.6))
    H = "head"
    k.cube((-3.6, top, -3.6), (3.6, top + 7.2, 3.6), "skin", H)
    k.cube((-2.4, top + 3.7, -3.7), (-0.8, top + 4.4, -3.6), "eye", H)
    k.cube((0.8, top + 3.7, -3.7), (2.4, top + 4.4, -3.6), "eye", H)
    k.cube((-3.7, top - 0.2, -3.9), (3.7, top + 3.4, -3.5), "mask", H)                  # маска на пів обличчя
    k.cube((-4.3, top - 0.5, -3.3), (4.3, top + 8.4, 4.3), "hood", H)                   # каптур: обличчя відкрите
    k.cube((-4.4, top + 6.0, -4.5), (4.4, top + 8.6, -3.2), "hood2", H)                 # козирок каптура
    k.cube((-4.4, top - 0.5, -4.5), (-3.5, top + 8.6, -3.2), "hood2", H)
    k.cube((3.5, top - 0.5, -4.5), (4.4, top + 8.6, -3.2), "hood2", H)
    k.cube((-1.0, top + 6.0, 4.0), (1.0, top + 8.4, 6.8), "hood2", H, (-25, 0, 0), (0, top + 8, 4))
    for s, sd in ((1, "l"), (-1, "r")):
        A = "arm_" + sd; cx = s * 5.0; x = sorted((cx - 1.5, cx + 1.5))
        k.cube((x[0], top - 13.5, -1.5), (x[1], top - 1.5, 1.5), "hood2", A)
        k.cube((x[0] - 0.15, top - 13.6, -1.7), (x[1] + 0.15, top - 9, 1.7), "leather", A)
        k.cube((x[0] - 0.2, top - 4.5, -1.7), (x[1] + 0.2, top - 1.2, 1.7), "hood", A)
    # довгий лук у лівій, стріла натягнута правою
    k.group("bow", (5, top - 12, -1), parent="arm_l")
    for i in range(9):
        yy = top - 12 - 12 + i * 3; bend = 1.8 * (1 - ((i - 4) / 4) ** 2)
        k.cube((4.5, yy, -1.6 - bend), (5.5, yy + 3, -0.8 - bend), "bow", "bow", (12 * (i - 4) / 4, 0, 0), (5, yy + 1.5, -1.2 - bend))
    k.cube((4.95, top - 24, -0.7), (5.05, top + 0.2, -0.6), "string", "bow")
    k.cube((4.5, top - 13, -1.0), (5.5, top - 11, -0.4), "silver", "bow")
    pose = {"arm_l": (-88, 10, 0), "arm_r": (-82, -40, 0), "head": (0, 20, 0), "body": (0, -20, 0), "leg_l": (-10, 0, -3), "leg_r": (12, 0, 4)}
    return k, pose, "Тінь Лучниці", "залпи, відскок у дим"

# ======================================================================= 3. Берсерк
def berserk():
    k = Kit("berserker", 13)
    k.flat("skin", "#c9a48a", 6); k.paint("woad", lambda x, y: hx("#c9a48a") + 6 * k.n() - (hx("#c9a48a") - hx("#3a5a9a")) * (0.8 if (x + 2 * y) % 6 < 2 else 0))
    k.flat("fur", "#5e5248", 18, lambda x, y: (x * 5 + y * 3) % 4 == 0); k.flat("fur2", "#8a7c6c", 16, lambda x, y: (x * 3 + y) % 3 == 0)
    k.flat("pants", "#4a3a2a", 8, lambda x, y: x % 4 == 0); k.flat("strap", "#2e2218", 6)
    k.flat("hair", "#b0482a", 10, lambda x, y: x % 2 == 0); k.paint("eye", lambda x, y: hx("#ffd040") + 10 * k.n())
    k.flat("axe", "#c0c6cc", 6); k.flat("wood", "#6a4a2e", 8); k.flat("tooth", "#ece4d0", 4); k.flat("nose", "#2a2420", 4)
    k.flat("blood", "#8a1a1a", 8)
    top = skeleton(k, torso=(9.5, 12, 5), arm=(4.5, 12, 4.5))
    for s, sd in ((1, "l"), (-1, "r")):
        L = "leg_" + sd; x = sorted((s * 0.2, s * 4.4))
        k.cube((x[0], 0, -2.3), (x[1], 12, 2.3), "pants", L)
        k.cube((x[0] - 0.2, 0, -2.6), (x[1] + 0.2, 4, 2.5), "fur2", L)
        k.cube((x[0] - 0.15, 4.5, -2.45), (x[1] + 0.15, 5.0, 2.45), "strap", L)
    B = "body"
    k.cube((-4.75, 12, -2.5), (4.75, 24, 2.5), "woad", B)
    k.cube((-5.0, 12, -2.7), (5.0, 14.2, 2.7), "strap", B)
    k.cube((-4.9, 9.5, -2.8), (4.9, 12.4, 2.8), "fur", B)                                # хутряна спідниця
    k.cube((-0.5, 12.5, -2.6), (0.5, 24, -2.4), "strap", B, (0, 0, 40), (0, 18, -2.5))
    # вовча шкура на плечах і спині
    k.cube((-5.6, 21, -3.0), (5.6, 25.5, 3.2), "fur", B)
    k.cube((-4.8, 10, 2.6), (4.8, 25, 3.8), "fur", B, (4, 0, 0), (0, 25, 3))
    k.both((3.0, 7.5, 2.8), (4.6, 10.5, 3.6), "fur2", B)                                # задні лапи шкури
    H = "head"
    k.cube((-4, top, -4), (4, top + 8, 4), "skin", H)
    k.cube((-2.6, top + 4.0, -4.1), (-0.8, top + 4.8, -4.0), "eye", H)
    k.cube((0.8, top + 4.0, -4.1), (2.6, top + 4.8, -4.0), "eye", H)
    k.cube((-2.8, top + 4.9, -4.15), (2.8, top + 5.5, -4.05), "woad", H)
    k.cube((-3.4, top - 3, -4.5), (3.4, top + 2.6, -3.9), "hair", H)                    # руда борода
    k.cube((-1.5, top - 5.5, -4.4), (-0.3, top - 2.8, -3.9), "hair", H)
    k.cube((0.3, top - 5.5, -4.4), (1.5, top - 2.8, -3.9), "hair", H)
    # голова вовка як каптур: верх, морда над лобом, вуха, ікла
    k.cube((-4.6, top + 6.2, -4.6), (4.6, top + 9.6, 4.6), "fur", H)
    k.cube((-2.4, top + 6.6, -8.6), (2.4, top + 9.2, -4.4), "fur2", H)
    k.cube((-1.0, top + 7.8, -9.0), (1.0, top + 9.0, -8.5), "nose", H)
    k.cube((-2.0, top + 6.2, -8.4), (-1.4, top + 7.0, -7.8), "tooth", H)
    k.cube((1.4, top + 6.2, -8.4), (2.0, top + 7.0, -7.8), "tooth", H)
    k.both((2.0, top + 9.4, -1.0), (3.8, top + 12.0, 0.4), "fur", H, rot=(0, 0, -12), origin=(2.9, top + 9.6, 0))
    k.cube((-4.7, top - 2, 3.8), (4.7, top + 7, 4.8), "fur", H)
    for s, sd in ((1, "l"), (-1, "r")):
        A = "arm_" + sd; cx = s * 7.0; x = sorted((cx - 2.25, cx + 2.25))
        k.cube((x[0], top - 13.5, -2.25), (x[1], top - 1.5, 2.25), "woad", A)
        k.cube((x[0] - 0.25, top - 13.6, -2.5), (x[1] + 0.25, top - 10.4, 2.5), "strap", A)
        g = k.group("axe_" + sd, (cx, top - 12, 0), parent=A)
        k.cube((cx - 0.4, top - 15, -0.4), (cx + 0.4, top - 3, 0.4), "wood", g)
        k.cube((cx - 0.25, top - 6, -3.6), (cx + 0.25, top - 2.6, -0.3), "axe", g)
        k.cube((cx - 0.3, top - 7, -4.0), (cx + 0.3, top - 1.6, -3.4), "axe", g)
        k.cube((cx - 0.3, top - 5, -1.8), (cx + 0.3, top - 4.2, -0.6), "blood", g)
    pose = {"arm_r": (-150, 0, 20), "arm_l": (-40, 0, -35), "axe_r": (-40, 0, 0), "body": (-12, 0, 0), "head": (14, 0, 0),
            "leg_l": (-24, 0, 0), "leg_r": (20, 0, 0)}
    return k, pose, "Берсерк", "стрибок, шал нижче половини"

# ======================================================================= 4. Відступниця
def renegade():
    k = Kit("renegade_maiden", 14)
    k.flat("steel", "#4a4e5a", 8, lambda x, y: y == 15); k.flat("steel2", "#2e3038", 6); k.flat("steel3", "#6a707e", 6)
    k.flat("tarnish", "#7a6a3a", 10); k.flat("tunic", "#1e2a4e", 6, lambda x, y: x % 4 == 0)
    k.paint("cloak", lambda x, y: hx("#24325e") + 8 * k.n() - (30 if (x * 7 + y * 3) % 11 == 0 else 0))
    k.flat("skin", "#d6c2b8", 4); k.paint("eye", lambda x, y: hx("#9ad0ff") + 10 * k.n())
    k.flat("hair", "#d8d4cc", 8, lambda x, y: x % 3 == 0); k.flat("wood", "#4a3624", 8); k.flat("blade", "#a8b0bc", 6)
    k.flat("shield", "#3a3e48", 8, lambda x, y: x % 4 == 0); k.flat("scar", "#1a1c22", 4); k.flat("leather", "#3a2a20", 8)
    k.flat("ribbon", "#5a1a22", 8)
    top = skeleton(k)
    for s, sd in ((1, "l"), (-1, "r")):
        L = "leg_" + sd; x = sorted((s * 0.1, s * 3.9))
        k.cube((x[0], 0, -2), (x[1], 12, 2), "tunic", L)
        k.cube((x[0] + 0.15, 2, -2.5), (x[1] - 0.15, 6.2, 2.1), "steel", L)
        k.cube((x[0] - 0.1, 0, -2.7), (x[1] + 0.1, 2, 2.2), "leather", L)
        k.cube((x[0] + 0.4, 5.6, -2.85), (x[1] - 0.4, 7.6, -1.9), "steel3", L)
    B = "body"
    k.cube((-4, 12, -2), (4, 24, 2), "tunic", B)
    k.cube((-4.3, 17.4, -2.5), (4.3, 23.4, 2.5), "steel", B)
    k.cube((-4.4, 23.0, -2.62), (4.4, 23.7, 2.62), "tarnish", B)
    k.cube((-1.1, 19.5, -2.85), (1.1, 21.7, -2.6), "tarnish", B)                       # сонце на грудях
    k.cube((-1.3, 20.4, -2.95), (1.3, 20.8, -2.8), "scar", B, (0, 0, 35), (0, 20.6, -2.9))  # перекреслене
    k.cube((-1.3, 20.4, -2.95), (1.3, 20.8, -2.8), "scar", B, (0, 0, -35), (0, 20.6, -2.9))
    k.cube((-4.5, 12.6, -2.6), (4.5, 14.0, 2.6), "leather", B)
    k.cube((-1.6, 6.0, -2.75), (1.6, 12.6, -2.35), "tunic", B)
    # порваний плащ замість крил: з плечей до колін, рвані краї
    for i, (x0, ln) in enumerate([(-4.4, 14), (-2.6, 17), (-0.8, 12), (1.0, 18), (2.8, 15)]):
        k.cube((x0, 24 - ln, 2.1), (x0 + 1.8, 24.4, 2.6 + 0.05 * i), "cloak", B, (10, 0, 0), (0, 24.4, 2.3))
    k.both((2.6, 23.2, -2.6), (5.4, 25.2, 2.6), "steel2", B)                            # наплічники
    H = "head"
    k.cube((-4, top, -4), (4, top + 8, 4), "skin", H)
    k.cube((-2.6, top + 3.8, -4.1), (-0.9, top + 4.6, -4.0), "eye", H)
    k.cube((0.9, top + 3.8, -4.1), (2.6, top + 4.6, -4.0), "eye", H)
    k.cube((1.2, top + 2.2, -4.12), (1.5, top + 5.4, -4.05), "scar", H)                # шрам через око
    k.cube((-4.4, top + 5.4, -4.5), (4.4, top + 9.0, 4.4), "steel", H)                  # шолом
    k.cube((-4.5, top + 5.2, -4.6), (4.5, top + 5.8, 4.5), "tarnish", H)
    k.both((4.3, top + 6.4, -0.6), (5.4, top + 7.6, 0.6), "steel2", H)                  # зламані основи крилець шолома
    k.cube((-4.2, top - 2, 3.4), (4.2, top + 6, 4.4), "hair", H)
    k.cube((-1.0, top - 12, 3.6), (1.0, top - 1.5, 5.0), "hair", H, (12, 0, 0), (0, top - 1, 4.2))  # коса
    k.cube((-1.1, top - 12.6, 3.7), (1.1, top - 11.6, 5.1), "ribbon", H, (12, 0, 0), (0, top - 1, 4.2))
    for s, sd in ((1, "l"), (-1, "r")):
        A = "arm_" + sd; cx = s * 6; x = sorted((cx - 2, cx + 2))
        k.cube((x[0], top - 13.5, -2), (x[1], top - 1.5, 2), "tunic", A)
        k.cube((x[0] - 0.2, top - 13.6, -2.3), (x[1] + 0.2, top - 9.5, 2.3), "steel", A)
    k.group("spear", (-6, top - 12, 0), parent="arm_r")
    k.cube((-6.4, top - 26, -0.4), (-5.6, top + 4, 0.4), "wood", "spear")
    k.cube((-6.6, top + 4, -0.3), (-5.4, top + 9, 0.3), "blade", "spear")
    k.cube((-6.1, top + 0.5, 0.4), (-5.9, top + 3.5, 3.2), "cloak", "spear", (0, 0, 0))   # обірваний прапорець
    k.group("shield", (6, top - 12, -2.5), parent="arm_l")
    for i in range(7):
        w = 5.5 * math.cos(math.asin((i - 3) / 3.6))
        k.cube((6 - w, top - 17.5 + i * 1.6, -4.0), (6 + w, top - 17.5 + i * 1.6 + 1.6, -3.2), "shield", "shield")
    k.cube((4.7, top - 13.0, -4.5), (7.3, top - 10.4, -3.8), "tarnish", "shield")
    k.cube((5.8, top - 18, -4.6), (6.2, top - 6, -4.1), "scar", "shield", (0, 0, 28), (6, top - 12, -4.3))  # тріщина
    pose = {"arm_r": (-20, 0, 8), "spear": (30, 0, 0), "arm_l": (-55, 20, 0), "head": (-6, -8, 0), "leg_l": (-4, 0, 0), "leg_r": (6, 0, 0)}
    return k, pose, "Відступниця", "спис і щит, як Валькірії, без крил"

# ======================================================================= 5. Скальд-мрець
def skald():
    k = Kit("dead_skald", 15)
    k.flat("bone", "#d8d2bc", 6); k.flat("skin", "#a8b0a0", 6); k.paint("eye", lambda x, y: hx("#8affc8") + 10 * k.n())
    k.flat("robe", "#6a2a2a", 8, lambda x, y: x % 4 == 0); k.flat("robe2", "#4a1c1c", 6); k.flat("trim", "#b08a3a", 8)
    k.flat("beard", "#c8ccc8", 10, lambda x, y: x % 2 == 0); k.flat("fur", "#6e5a44", 16, lambda x, y: (x * 3 + y) % 4 == 0)
    k.flat("wood", "#8a6a44", 8); k.flat("string", "#e8e0c8", 2); k.paint("rune", lambda x, y: hx("#7affd0") + 12 * k.n())
    k.flat("horn", "#d0c09a", 6, lambda x, y: y % 3 == 0); k.flat("leather", "#3e2c20", 6)
    top = skeleton(k, torso=(8, 12, 4.4))
    B = "body"
    # довга мантія до землі замість ніг
    for s, sd in ((1, "l"), (-1, "r")):
        L = "leg_" + sd; x = sorted((s * 0.1, s * 3.9))
        k.cube((x[0], 0, -2), (x[1], 12, 2), "robe2", L)
        k.cube((x[0] - 0.1, 0, -2.4), (x[1] + 0.1, 1.5, 2.1), "leather", L)
    k.cube((-4.4, 1.5, -2.6), (4.4, 24, 2.6), "robe", B)
    k.cube((-4.6, 1.2, -2.8), (4.6, 2.4, 2.8), "trim", B)
    k.cube((-0.6, 2, -2.85), (0.6, 22, -2.65), "trim", B)
    k.cube((-4.6, 12.6, -2.8), (4.6, 13.8, 2.8), "leather", B)
    k.cube((-5.0, 20.5, -3.0), (5.0, 24.6, 3.0), "fur", B)                              # хутряний комір
    for j, yy in enumerate((6, 9.5, 16)):                                               # руни, що світяться
        k.cube((-3.2 + j * 2.4, yy, -2.7), (-2.4 + j * 2.4, yy + 1.6, -2.6), "rune", B)
    # ріг при поясі
    k.cube((3.2, 9.0, -2.4), (4.6, 13.2, -0.8), "horn", B, (0, 0, 30), (4, 12.5, -1.6))
    H = "head"
    k.cube((-3.8, top, -3.8), (3.8, top + 7.6, 3.8), "skin", H)
    k.cube((-2.5, top + 3.6, -3.9), (-0.9, top + 4.6, -3.8), "eye", H)
    k.cube((0.9, top + 3.6, -3.9), (2.5, top + 4.6, -3.8), "eye", H)
    k.cube((-2.6, top + 3.4, -3.85), (-0.8, top + 4.8, -3.82), "bone", H)               # оголена вилиця навколо ока
    k.cube((-3.6, top - 6, -4.3), (3.6, top + 3.0, -3.7), "beard", H)                    # довга сива борода
    k.cube((-1.2, top - 8.5, -4.2), (1.2, top - 5.8, -3.8), "beard", H)
    k.cube((-1.4, top - 5.0, -4.35), (1.4, top - 4.4, -4.2), "trim", H)
    k.cube((-4.3, top + 6.2, -4.3), (4.3, top + 9.0, 4.3), "fur", H)                    # хутряна шапка
    k.cube((-3.4, top + 9.0, -3.4), (3.4, top + 10.4, 3.4), "robe", H)
    k.cube((-4.0, top - 1, 3.2), (4.0, top + 6.4, 4.2), "beard", H)
    for s, sd in ((1, "l"), (-1, "r")):
        A = "arm_" + sd; cx = s * 6; x = sorted((cx - 2, cx + 2))
        k.cube((x[0], top - 10, -2), (x[1], top - 1.5, 2), "robe", A)
        k.cube((x[0] - 0.4, top - 13.0, -2.4), (x[1] + 0.4, top - 9.5, 2.4), "robe2", A)   # широкий рукав
        k.cube((x[0] + 0.5, top - 14.5, -1.4), (x[1] - 0.5, top - 13, 1.4), "bone", A)    # кістлява кисть
    # ліра в лівій руці
    k.group("lyre", (6, top - 13, -2), parent="arm_l")
    k.cube((3.6, top - 16, -3.4), (8.4, top - 13.6, -2.4), "wood", "lyre")
    k.cube((3.6, top - 13.6, -3.4), (4.6, top - 6, -2.4), "wood", "lyre", (0, 0, -8), (4, top - 13, -2.9))
    k.cube((7.4, top - 13.6, -3.4), (8.4, top - 6, -2.4), "wood", "lyre", (0, 0, 8), (8, top - 13, -2.9))
    k.cube((3.2, top - 6.6, -3.4), (8.8, top - 5.6, -2.4), "wood", "lyre")
    for j in range(4):
        k.cube((4.9 + j * 0.8, top - 13.6, -2.95), (5.0 + j * 0.8, top - 6.6, -2.85), "string", "lyre")
    k.cube((5.4, top - 15.6, -3.55), (6.6, top - 14.2, -3.4), "rune", "lyre")
    pose = {"arm_l": (-70, 30, 0), "arm_r": (-60, -30, 10), "head": (16, 6, 0), "body": (6, 0, 0)}
    return k, pose, "Скальд-мрець", "пісні лікують, тіні-відлуння"

def render(k, pose, yaw):
    bb = k.bb()
    m = Model(bb)
    gid = {g["name"]: g["uuid"] for g in m.groups.values()}
    # pose у «людських» знаках: X: + = вперед / вгору (рука), Y: поворот, Z: убік
    p = {gid[n]: ((-r[0], -r[1], r[2]), (0, 0, 0)) for n, r in pose.items() if n in gid}
    return bb, m.render(p, yaw=yaw, pitch=-8, size=460, scale=9.5, center_y=17, bg=(44, 46, 60))

if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    os.makedirs(out, exist_ok=True)
    cards = []
    for fn, yaw in ((huskarl, -28), (archer, -55), (berserk, -25), (renegade, -30), (skald, -22)):
        k, pose, title, sub = fn()
        bb, img = render(k, pose, yaw)
        json.dump(bb, open(os.path.join(out, k.name + ".bbmodel"), "w"), ensure_ascii=False)
        cards.append((img, title, sub))
    W, H = 460, 560
    sheet = Image.new("RGB", (W * len(cards), H), (30, 31, 42))
    d = ImageDraw.Draw(sheet)
    try:
        f1 = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 30)
        f2 = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 20)
    except OSError:
        f1 = f2 = ImageFont.load_default()
    for i, (img, title, sub) in enumerate(cards):
        sheet.paste(img, (i * W, 0))
        tw = d.textlength(title, font=f1); d.text((i * W + (W - tw) / 2, 472), title, fill=(255, 224, 138), font=f1)
        sw = d.textlength(sub, font=f2); d.text((i * W + (W - sw) / 2, 515), sub, fill=(190, 196, 214), font=f2)
    sheet.save(os.path.join(out, "contenders_sheet.png"))
    print("ok", [c[1] for c in cards])
