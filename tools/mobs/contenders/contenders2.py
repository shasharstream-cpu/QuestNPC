"""Претенденти для Танцю Валькірій, версія 2: моделі на modelkit (своя розмальовка кожної грані, деталі).
python3 contenders2.py <тека_виходу> [ім'я ...]  ->  <ім'я>.bbmodel, <ім'я>.png (аркуш ракурсів), contenders_sheet.png
Кістки в усіх однакові: root, leg_l/r > shin_l/r, body > head, arm_l/r > fore_l/r (+ зброя), тож анімації спільні."""
import json, math, os, sys
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "modelkit"))
from modelkit import Kit, render, turnaround, face_decal, px, rect, col, _font


def limb_leg(k, s, sd, x_in, x_out, z0, z1, mats):
    """Нога з двох кісток: стегно (leg) 6..12 і гомілка (shin) 0..6. mats: thigh, shin, boot, wrap/None."""
    L, S = "leg_" + sd, "shin_" + sd
    k.side(s, (x_in, 6, z0), (x_out, 12, z1), mats["thigh"], L)
    k.side(s, (x_in + 0.05, 0, z0 + 0.05), (x_out - 0.05, 6, z1 - 0.05), mats["shin"], S)
    return L, S


# ======================================================================= 1. Полеглий Хускарл
def huskarl():
    k = Kit("fallen_huscarl", 11, ppu=2)
    k.mat("ghost", "skin", "#8fb4c8", veins="#5d7f96")
    k.mat("ghost2", "skin", "#7a9fb6")
    k.mat("mail", "mail", "#8a929c", rust="#7a4a2e")
    k.mat("iron", "metal", "#a0a8b2", rust="#6e4430")
    k.mat("iron_d", "metal", "#5e646e", shine=18)
    k.mat("bronze", "metal", "#b08a4a", shine=40)
    k.mat("cloak", "torn", "#2f4a3a", c2="#1e3026", rag=4, holes=0.006)
    k.mat("cloak_in", "cloth", "#22382c")
    k.mat("tunic", "cloth", "#5a2a26", c2="#3e1c1a")
    k.mat("leather", "leather", "#5a3c24", stitch=True)
    k.mat("leather_d", "leather", "#3e2818")
    k.mat("wrap", "cloth", "#8a7a5e")
    k.mat("fur", "fur", "#6e5c48", c2="#a08a6c")
    k.mat("beard", "hair", "#d6e2ea", c2="#9fb2c0")
    k.mat("wood", "wood", "#7a5a38")
    k.mat("wood_d", "wood", "#4e3822")
    k.mat("paint_r", "wood", "#8e2a24")
    k.mat("paint_w", "wood", "#cfc6ae")
    k.mat("blade", "metal", "#d4dbe2", shine=60, scratch=0.04)
    k.mat("eyeglow", "glow", "#aef6ff")
    k.mat("rune", "glow", "#7fe8ff")
    H = k.humanoid(legh=12, torso=(9, 12, 5), arm=(4.2, 12, 4.2), stance=2.2)
    top = H["top"]
    # ---------------- ноги: штани, обмотки з перехресними ременями, хутряні чоботи
    for s, sd in ((1, "l"), (-1, "r")):
        L, S = "leg_" + sd, "shin_" + sd
        k.side(s, (0.1, 6, -2.2), (4.4, 12, 2.2), "tunic", L)
        k.side(s, (0.15, 1.6, -2.25), (4.35, 6, 2.25), "wrap", S)
        for j, yy in enumerate((2.2, 3.4, 4.6)):
            k.side(s, (0.05, yy, -2.35), (4.45, yy + 0.45, 2.35), "leather_d", S, rot=(0, 0, 12 if j % 2 else -12), origin=(s * 2.25, yy, 0))
        k.side(s, (-0.05, 0, -2.7), (4.55, 1.9, 2.4), "fur", S)
        k.side(s, (0.1, 0, -3.1), (4.4, 0.9, -2.6), "leather_d", S)
        k.side(s, (0.3, 5.6, -2.5), (4.2, 7.0, 2.5), "fur", S)                       # хутряна облямівка під коліном
    # ---------------- корпус: туніка, довга кольчуга, пояс, наплічна пелерина, плащ
    B = "body"
    k.cube((-4.5, 12, -2.5), (4.5, 24, 2.5), "mail", B)
    k.cube((-4.75, 7.0, -2.75), (4.75, 13.0, 2.75), "mail", B)                        # поли до колін
    k.cube((-4.85, 6.4, -2.85), (4.85, 7.2, 2.85), "tunic", B)                       # край туніки з-під кольчуги
    k.cube((-0.4, 7.0, -2.9), (0.4, 12.0, -2.75), "tunic", B)                          # розріз спереду
    k.belt(-4.5, 4.5, -2.5, 2.5, 13.0, 1.4, "leather", B, buckle="bronze")
    k.cube((2.2, 10.6, -3.4), (4.2, 13.0, -2.6), "leather_d", B)                       # калитка
    k.cube((2.4, 12.4, -3.5), (4.0, 13.1, -3.3), "bronze", B)
    k.cube((-4.6, 14.0, -2.9), (-3.4, 20.6, 2.9), "leather", B, rot=(0, 0, -30), origin=(0, 18, 0))  # перев'язь
    # пелерина з хутряним коміром
    k.cube((-5.0, 20.8, -3.0), (5.0, 24.4, 3.0), "cloak_in", B)
    k.tufts((0, 24.2, 0), (4.6, 0.4, 2.6), 22, (1.6, 1.8, 1.4), "fur", B)
    k.cube((-1.3, 22.6, -3.3), (1.3, 24.0, -3.0), "bronze", B, decal={"north": lambda img, r, p: rect(img, 1, 1, img.shape[1] - 1, img.shape[0] - 1, "#d8b060")})
    k.strips(-4.8, 4.8, 24.3, 3.0, [17, 19.5, 15, 18.5, 20, 16, 18], "cloak", B, thick=0.45, tilt=7, pivot_z=3.0, sway=3)
    # ---------------- голова: мертвецьке обличчя, сяйні очі, спангенхельм з «окулярами», борода з косами
    Hd = "head"
    k.cube((-4, top, -4), (4, top + 8, 4), "ghost", Hd,
           decal={"north": face_decal(eyes="#c8faff", sclera=None, eye_y=0.44, eye_dx=0.21, eye_w=3, glow=True, brow="#4a5a66")})
    k.box((-1.9, top + 4.5, -4.05), (2.0, 0.9, 0.2), "eyeglow", Hd)
    k.box((1.9, top + 4.5, -4.05), (2.0, 0.9, 0.2), "eyeglow", Hd)
    k.cube((-4.35, top + 5.0, -4.35), (4.35, top + 8.6, 4.35), "iron_d", Hd)           # купол
    k.cube((-3.5, top + 8.6, -3.5), (3.5, top + 9.5, 3.5), "iron_d", Hd)
    k.cube((-2.0, top + 9.5, -2.0), (2.0, top + 10.1, 2.0), "iron", Hd)
    k.cube((-4.5, top + 4.9, -4.5), (4.5, top + 5.8, 4.5), "iron", Hd)                  # обідок
    for a in (0, 90):                                                                    # ребра спангенхельма
        k.cube((-0.4, top + 5.4, -4.55), (0.4, top + 9.7, 4.55), "bronze", Hd, rot=(0, a, 0), origin=(0, top, 0))
    k.cube((-0.45, top + 2.4, -4.85), (0.45, top + 5.6, -4.45), "iron", Hd)            # наносник
    for s in (1, -1):                                                                     # «окуляри»
        k.side(s, (0.45, top + 3.6, -4.7), (3.4, top + 4.0, -4.4), "iron", Hd)
        k.side(s, (0.45, top + 5.0, -4.7), (3.4, top + 5.4, -4.4), "iron", Hd)
        k.side(s, (3.1, top + 3.6, -4.7), (3.5, top + 5.4, -4.4), "iron", Hd)
        k.side(s, (3.9, top + 1.4, -3.4), (4.6, top + 5.2, 3.4), "mail", Hd)            # кольчужна бармиця
    k.cube((-4.0, top + 0.6, 3.9), (4.0, top + 5.2, 4.6), "mail", Hd)
    k.rivets((-3.6, top + 5.35, -4.6), (3.6, top + 5.35, -4.6), 7, "bronze", Hd, size=0.45)
    k.beard(3.6, top + 3.0, -4.0, 7.0, "beard", Hd, braids=2, depth=1.3)
    k.cube((-2.6, top + 2.6, -4.6), (2.6, top + 3.3, -4.0), "beard", Hd)                # вуса
    for s in (1, -1):
        k.side(s, (1.4, top - 5.2, -5.4), (2.6, top - 4.4, -4.5), "bronze", Hd)        # кільця на косах
    # ---------------- руки: кольчужні рукави, наручі, рукавиці
    for s, sd in ((1, "l"), (-1, "r")):
        A, F = "arm_" + sd, "fore_" + sd
        cx = s * H["ax"]
        x0, x1 = cx - 2.1, cx + 2.1
        k.cube((x0, 16, -2.1), (x1, 23.5, 2.1), "ghost2", A)
        k.cube((x0 - 0.2, 17.0, -2.3), (x1 + 0.2, 24.0, 2.3), "mail", A)
        k.cube((x0 - 0.35, 22.0, -2.5), (x1 + 0.35, 24.4, 2.5), "fur", A)             # хутро на плечі
        k.cube((x0, 10.5, -2.1), (x1, 16, 2.1), "ghost2", F)
        k.cube((x0 - 0.25, 11.6, -2.35), (x1 + 0.25, 15.4, 2.35), "leather", F)        # наруч
        for yy in (12.2, 13.6, 15.0):
            k.cube((x0 - 0.35, yy, -2.45), (x1 + 0.35, yy + 0.35, 2.45), "iron", F)
        k.cube((x0 - 0.1, 9.6, -2.2), (x1 + 0.1, 11.6, 2.2), "leather_d", F)            # рукавиця
    # ---------------- кругла тарча (ліва): дошки, фарба секторами, обід, умбон, заклепки
    k.group("shield", (H["ax"], 11, -2.4), parent="fore_l")
    cx, cy, zf = H["ax"], 13.0, -3.0
    R = 7.0
    for i in range(10):
        yb = cy - R + i * 1.4
        yt = yb + 1.4
        ym = (yb + yt) / 2 - cy
        hw = math.sqrt(max(0.5, R * R - ym * ym))
        k.cube((cx - hw, yb, zf - 0.7), (cx + hw, yt, zf), "paint_r" if (i // 2) % 2 == 0 else "paint_w", "shield")
    for i in range(10):                                                                    # обід
        a = math.radians(i * 36)
        k.box((cx + math.cos(a) * (R - 0.2), cy + math.sin(a) * (R - 0.2), zf - 0.45), (1.2, 4.6, 1.0), "leather_d", "shield",
              rot=(0, 0, i * 36), origin=(cx + math.cos(a) * (R - 0.2), cy + math.sin(a) * (R - 0.2), zf - 0.45))
    k.box((cx, cy, zf - 1.1), (3.0, 3.0, 0.9), "iron", "shield")
    k.box((cx, cy, zf - 1.7), (1.8, 1.8, 0.6), "iron", "shield")
    for i in range(6):
        a = math.radians(i * 60 + 30)
        k.box((cx + math.cos(a) * 4.5, cy + math.sin(a) * 4.5, zf - 0.8), (0.6, 0.6, 0.3), "bronze", "shield")
    k.cube((cx - 0.3, cy - 6.5, zf - 0.85), (cx + 0.3, cy + 6.0, zf - 0.7), "leather_d", "shield", rot=(0, 0, 28), origin=(cx, cy, zf))  # тріщина
    # ---------------- данська сокира (права)
    k.group("axe", (-H["ax"], 10.6, 0), parent="fore_r")
    ax = -H["ax"]
    k.cube((ax - 0.5, -3, -0.5), (ax + 0.5, 24, 0.5), "wood", "axe")
    k.cube((ax - 0.6, 9.0, -0.6), (ax + 0.6, 12.4, 0.6), "leather", "axe")
    k.cube((ax - 0.6, -3.8, -0.6), (ax + 0.6, -2.6, 0.6), "iron", "axe")
    k.cube((ax - 0.75, 19.4, -0.75), (ax + 0.75, 24.6, 0.75), "iron", "axe")            # обух
    k.cube((ax - 0.25, 18.4, -4.6), (ax + 0.25, 25.4, -0.7), "blade", "axe")             # лезо (вперед)
    k.cube((ax - 0.3, 17.0, -5.4), (ax + 0.3, 26.6, -4.4), "blade", "axe")
    k.cube((ax - 0.32, 17.6, -5.8), (ax + 0.32, 26.0, -5.3), "iron", "axe")
    k.cube((ax - 0.28, 21.4, -3.6), (ax + 0.28, 22.6, -1.6), "rune", "axe")              # руна на лезі
    pose = {"arm_r": (125, 0, 22), "fore_r": (45, 0, 0), "axe": (-50, 0, 0), "arm_l": (35, -10, -8), "fore_l": (55, 0, 0), "shield": (-85, 0, 0),
            "head": (-6, 14, 0), "body": (6, -12, 0), "leg_l": (22, 0, 0), "shin_l": (-24, 0, 0), "leg_r": (-16, 0, 0), "shin_r": (-10, 0, 0)}
    return k, pose, "Полеглий Хускарл", "сокира, тарча, стіна щитів"



# ======================================================================= 2. Тінь Лучниці
def archer():
    k = Kit("shadow_archer", 12, ppu=2)
    k.mat("skin", "skin", "#aab4cc")
    k.mat("hood", "cloth", "#2e2840", c2="#1e1a2a")
    k.mat("hood_in", "flat", "#0e0c14", n=2)
    k.mat("cloak", "torn", "#2a2438", c2="#1a1624", rag=5, holes=0.01)
    k.mat("smoke", "glow", "#4a3e66", alpha=150)
    k.mat("leather", "leather", "#4a3434", stitch=True)
    k.mat("leather_d", "leather", "#2a1e1e")
    k.mat("pants", "cloth", "#2a2632")
    k.mat("mask", "leather", "#18141e")
    k.mat("silver", "metal", "#b8bcc8", shine=50)
    k.mat("bow", "wood", "#5e3e26")
    k.mat("bow_d", "wood", "#3a2416")
    k.mat("string", "flat", "#d8d0c8", n=2, bevel=0)
    k.mat("arrow", "wood", "#8a6a48")
    k.mat("fletch", "feather", "#5a3e7a", c2="#2a1e3a")
    k.mat("tip", "metal", "#c8ccd8")
    k.mat("hair", "hair", "#1e1a26", c2="#3a3048")
    k.mat("eyeglow", "glow", "#d6a8ff")
    H = k.humanoid(legh=12, torso=(7, 12, 3.6), arm=(3, 12, 3), stance=1.8)
    top = H["top"]
    for s, sd in ((1, "l"), (-1, "r")):
        L, S = "leg_" + sd, "shin_" + sd
        k.side(s, (0.1, 6, -1.8), (3.6, 12, 1.8), "pants", L)
        k.side(s, (0.05, 0, -2.0), (3.65, 6.4, 2.0), "leather_d", S)                    # високі чоботи
        k.side(s, (-0.05, 5.6, -2.15), (3.75, 6.8, 2.15), "leather", S)
        for yy in (1.6, 3.0, 4.4):
            k.side(s, (0.0, yy, -2.1), (3.7, yy + 0.35, 2.1), "silver", S)
        k.side(s, (0.4, 0, -2.6), (3.3, 1.0, -2.0), "leather_d", S)
        k.side(s, (0.6, 9.0, -2.05), (3.0, 11.4, -1.75), "leather", L)                # набедрений ремінь з ножем
    B = "body"
    k.cube((-3.5, 12, -1.8), (3.5, 24, 1.8), "pants", B)
    k.cube((-3.7, 13.0, -2.05), (3.7, 20.5, 2.05), "leather", B)                         # корсет
    for yy in (14.2, 16.0, 17.8, 19.6):
        k.cube((-0.9, yy, -2.2), (0.9, yy + 0.3, -2.05), "silver", B)                     # шнурівка
    k.cube((-3.8, 20.5, -2.1), (3.8, 24.3, 2.1), "hood", B)
    k.belt(-3.5, 3.5, -1.8, 1.8, 12.0, 1.1, "leather_d", B, buckle="silver")
    k.cube((-0.35, 12.2, -2.3), (0.35, 24.2, -2.1), "leather_d", B, rot=(0, 0, 38), origin=(0, 18, -2.2))   # ремінь сагайдака
    # димний плащ: рвані смуги до землі, внизу розсіюється
    k.strips(-3.9, 3.9, 24.2, 1.95, [20, 23, 18, 22.5, 19.5, 23.5, 21], "cloak", B, thick=0.4, tilt=6, sway=3)
    k.strips(-3.6, 3.6, 4.0, 2.4, [3.5, 4.5, 3.0, 4.0, 4.6, 3.2], "smoke", B, thick=0.6, tilt=10, sway=8)
    # сагайдак за спиною, стріли з фіолетовим пір'ям
    k.group("quiver", (0, 19, 2.6), (0, 0, -22), parent=B)
    k.cube((-1.3, 13.5, 2.0), (1.3, 22.0, 4.4), "leather", "quiver")
    k.cube((-1.45, 21.2, 1.9), (1.45, 22.2, 4.55), "silver", "quiver")
    k.cube((-1.45, 14.4, 1.9), (1.45, 15.0, 4.55), "silver", "quiver")
    for j in range(5):
        x, z = -0.8 + (j % 3) * 0.8, 2.6 + (j // 3) * 1.0
        k.cube((x - 0.15, 21.6, z - 0.15), (x + 0.15, 25.0 + (j % 2) * 0.6, z + 0.15), "arrow", "quiver")
        k.cube((x - 0.4, 23.6 + (j % 2) * 0.6, z - 0.08), (x + 0.4, 25.2 + (j % 2) * 0.6, z + 0.08), "fletch", "quiver")
    # голова: каптур з відкритим обличчям, маска на ніс і рот, сяйні очі
    Hd = "head"
    k.cube((-3.6, top, -3.6), (3.6, top + 7.2, 3.6), "skin", Hd,
           decal={"north": face_decal(eyes="#e4c8ff", sclera=None, eye_y=0.42, eye_dx=0.2, eye_w=3, glow=True, brow="#1e1a26")})
    k.box((-1.6, top + 4.05, -3.65), (1.8, 0.7, 0.15), "eyeglow", Hd)
    k.box((1.6, top + 4.05, -3.65), (1.8, 0.7, 0.15), "eyeglow", Hd)
    k.cube((-3.7, top - 0.3, -3.95), (3.7, top + 3.3, -3.4), "mask", Hd)
    k.cube((-3.75, top + 2.9, -4.0), (3.75, top + 3.3, -3.9), "silver", Hd)
    k.cube((-3.6, top + 5.4, -3.75), (3.6, top + 7.3, -3.5), "hair", Hd)                  # пасмо на лобі
    k.cube((-4.3, top - 0.6, -3.3), (4.3, top + 8.4, 4.3), "hood", Hd)
    k.cube((-4.4, top + 6.6, -4.6), (4.4, top + 8.7, -3.2), "hood", Hd)                  # козирок
    k.cube((-4.0, top + 6.5, -4.4), (4.0, top + 6.7, -3.3), "hood_in", Hd)
    for s in (1, -1):
        k.side(s, (3.5, top - 0.6, -4.6), (4.45, top + 8.6, -3.2), "hood", Hd)
        k.side(s, (3.3, top - 0.4, -4.5), (3.55, top + 6.6, -3.3), "hood_in", Hd)
    k.cube((-1.2, top + 5.4, 4.0), (1.2, top + 8.2, 8.0), "hood", Hd, rot=(-28, 0, 0), origin=(0, top + 8, 4))   # гостряк каптура
    k.cube((-2.8, top - 3.0, -3.5), (2.8, top + 0.2, 3.4), "hood", Hd)                    # пелерина каптура на шию
    for s, sd in ((1, "l"), (-1, "r")):
        A, F = "arm_" + sd, "fore_" + sd
        cx = s * H["ax"]
        x0, x1 = cx - 1.5, cx + 1.5
        k.cube((x0, 16, -1.5), (x1, 23.6, 1.5), "pants", A)
        k.cube((x0 - 0.2, 20.6, -1.7), (x1 + 0.2, 24.2, 1.7), "hood", A)
        k.cube((x0, 10.4, -1.5), (x1, 16, 1.5), "skin", F)
        k.cube((x0 - 0.2, 10.6, -1.7), (x1 + 0.2, 15.2, 1.7), "leather", F)              # наручі
        for yy in (11.4, 13.6):
            k.cube((x0 - 0.3, yy, -1.8), (x1 + 0.3, yy + 0.35, 1.8), "silver", F)
        k.cube((x0 - 0.05, 9.4, -1.55), (x1 + 0.05, 10.6, 1.55), "leather_d", F)
    # довгий лук: вигнуті плечі, рукоять, тятива; стріла на тятиві
    ax = H["ax"]
    k.group("bow", (ax, 10.0, 0), parent="fore_l")
    for i in range(11):
        t = (i - 5) / 5
        yy = 10.0 + t * 12.5
        bend = 2.4 * (1 - t * t)
        k.box((ax, yy, -1.2 - bend), (0.8, 2.6, 0.9), "bow" if abs(i - 5) > 1 else "bow_d", "bow",
              rot=(-26 * t, 0, 0), origin=(ax, yy, -1.2 - bend))
    k.box((ax, 10.0, -3.55), (1.0, 2.6, 1.1), "leather_d", "bow")
    k.box((ax, 22.6, -1.2), (0.9, 0.9, 0.9), "silver", "bow")
    k.box((ax, -2.6, -1.2), (0.9, 0.9, 0.9), "silver", "bow")
    k.cube((ax - 0.06, -2.4, -1.06), (ax + 0.06, 22.4, -0.94), "string", "bow")
    k.cube((ax - 0.12, 9.9, -14.0), (ax + 0.12, 10.1, -1.0), "arrow", "bow", hide=())
    k.cube((ax - 0.3, 9.7, -15.2), (ax + 0.3, 10.3, -14.0), "tip", "bow")
    k.cube((ax - 0.05, 9.6, -3.2), (ax + 0.05, 10.6, -1.0), "fletch", "bow")
    pose = {"arm_l": (90, -10, 0), "fore_l": (0, 0, 0), "bow": (-90, 0, 0), "arm_r": (90, 0, 0), "fore_r": (0, 0, 0),
            "head": (0, 26, 0), "body": (0, -28, 0), "leg_l": (14, 0, -4), "shin_l": (-6, 0, 0), "leg_r": (-12, 0, 4), "shin_r": (-10, 0, 0)}
    return k, pose, "Тінь Лучниці", "залпи, відскок у дим"


# ======================================================================= 3. Берсерк
def _woad(img, rnd, ppu):
    """Синя боєва розмальовка: спіралі й смуги."""
    h, w = img.shape[:2]
    c = "#2e4e96"
    cx, cy = w * rnd.uniform(0.3, 0.7), h * rnd.uniform(0.3, 0.6)
    for t in np.linspace(0, 4 * math.pi, 90):
        r = 0.6 * t * ppu
        px(img, int(cx + math.cos(t) * r), int(cy + math.sin(t) * r), c)
    for x in range(w):
        if (x // ppu) % 3 == 0:
            px(img, x, int(h * 0.15) + (x % 2), c)


def berserk():
    k = Kit("berserker", 13, ppu=2)
    k.mat("skin", "skin", "#c9a07e", veins="#9a6e50")
    k.mat("skin_w", "skin", "#c49a78")
    k.mat("fur", "fur", "#4e4238", c2="#8a7a66")
    k.mat("fur_l", "fur", "#7a6a58", c2="#b8a88e")
    k.mat("pelt_in", "leather", "#6a4a34")
    k.mat("pants", "cloth", "#3e3226", c2="#2a2018")
    k.mat("strap", "leather", "#2e2218")
    k.mat("hair", "hair", "#b04a28", c2="#7a2a14")
    k.mat("bronze", "metal", "#b8843a", shine=50)
    k.mat("axe", "metal", "#b8c0c8", shine=55, scratch=0.05)
    k.mat("blood", "flat", "#7a1414", n=10)
    k.mat("wood", "wood", "#6a4a2e")
    k.mat("tooth", "bone", "#ece4d0")
    k.mat("nose", "flat", "#1e1a18", n=3)
    k.mat("eye", "glow", "#ffcf40")
    k.mat("woad", "flat", "#2e4e96", n=6)
    H = k.humanoid(legh=12, torso=(10, 12, 5.4), arm=(4.6, 12, 4.6), stance=2.4)
    top = H["top"]
    for s, sd in ((1, "l"), (-1, "r")):
        L, S = "leg_" + sd, "shin_" + sd
        k.side(s, (0.1, 6, -2.5), (4.7, 12, 2.5), "pants", L)
        k.side(s, (0.15, 0.0, -2.5), (4.65, 6, 2.5), "pants", S)
        k.side(s, (-0.15, 0, -2.85), (4.95, 4.2, 2.75), "fur_l", S)                      # хутряні обмотки
        for yy in (1.2, 2.8):
            k.side(s, (-0.25, yy, -2.95), (5.05, yy + 0.4, 2.85), "strap", S)
        k.side(s, (0.3, 0, -3.3), (4.5, 0.8, -2.8), "strap", S)
    B = "body"
    k.cube((-5, 12, -2.7), (5, 24, 2.7), "skin", B, decal={"north": _woad, "south": _woad})
    k.cube((-5.05, 19.4, -2.8), (5.05, 19.6, -2.7), "skin_w", B)                          # тінь грудей
    for s in (1, -1):                                                                     # пресові «кубики»
        for j in range(3):
            k.side(s, (0.25, 13.4 + j * 1.8, -2.85), (2.4, 14.9 + j * 1.8, -2.7), "skin_w", B)
    k.cube((-0.5, 12.3, -3.0), (0.5, 24.0, -2.75), "strap", B, rot=(0, 0, 42), origin=(0, 18, -2.8))
    k.cube((-0.5, 12.3, -3.0), (0.5, 24.0, -2.75), "strap", B, rot=(0, 0, -42), origin=(0, 18, -2.8))
    k.box((0, 18.0, -3.05), (1.4, 1.4, 0.4), "bronze", B)
    k.belt(-5, 5, -2.7, 2.7, 11.8, 1.6, "strap", B, buckle="bronze")
    k.strips(-5.2, 5.2, 12.2, -3.0, [5.5, 6.5, 5.0, 6.8, 5.8, 6.2, 5.2], "fur", B, thick=0.7, tilt=5)   # хутряна спідниця
    k.strips(-5.2, 5.2, 12.2, 2.4, [6.0, 5.4, 6.6, 5.2, 6.4, 5.6, 6.0], "fur", B, thick=0.7, tilt=5)
    for s in (1, -1):
        k.side(s, (4.6, 6.4, -2.6), (5.4, 12.2, 2.6), "fur", B)
    # вовча шкура: по плечах і спині, задні лапи звисають
    k.cube((-5.8, 21.6, -3.1), (5.8, 25.2, 3.4), "fur", B)
    k.tufts((0, 25.0, 0.4), (5.2, 0.5, 2.8), 26, (1.8, 2.0, 1.6), "fur", B)
    k.strips(-5.2, 5.2, 25.0, 3.4, [14, 15.5, 16, 15, 13.5], "fur", B, thick=0.9, tilt=6, sway=2)
    for s in (1, -1):
        k.side(s, (2.4, 7.0, 3.6), (4.2, 10.4, 4.6), "fur_l", B, rot=(-8, 0, 0), origin=(3, 10.4, 4))
        k.side(s, (2.5, 6.4, 3.2), (4.1, 7.2, 4.6), "tooth", B)                          # кігті
    # голова: руда грива й борода з косами, вовчий череп-каптур
    Hd = "head"
    k.cube((-4, top, -4), (4, top + 8, 4), "skin", Hd,
           decal={"north": face_decal(eyes="#ffcf40", sclera="#f0e8d8", eye_y=0.42, eye_dx=0.22, eye_w=3, brow="#7a2a14",
                                      paint=lambda img, r, p: [px(img, x, int(img.shape[0] * 0.38) + d, "#2e4e96") for x in range(2, img.shape[1] - 2) for d in range(p)])})
    k.beard(3.8, top + 3.0, -4.0, 6.5, "hair", Hd, braids=2, depth=1.4)
    k.cube((-2.8, top + 2.4, -4.5), (2.8, top + 3.2, -4.0), "hair", Hd)
    for s in (1, -1):
        k.side(s, (1.5, top - 4.9, -5.6), (2.9, top - 4.0, -4.6), "bronze", Hd)
    k.cube((-4.3, top + 1.0, 2.6), (4.3, top + 8.4, 4.4), "hair", Hd)
    k.braid((0, top + 1.2, 4.2), 7, 1.6, 0.8, ("hair", "hair"), Hd)
    # вовк: верх голови, морда над чолом, вуха, ікла
    k.cube((-4.6, top + 6.0, -4.7), (4.6, top + 9.8, 4.7), "fur", Hd)
    k.cube((-2.6, top + 6.2, -9.2), (2.6, top + 9.2, -4.5), "fur_l", Hd)
    k.cube((-2.2, top + 8.4, -9.0), (2.2, top + 9.6, -5.0), "fur", Hd)
    k.cube((-1.1, top + 8.0, -9.6), (1.1, top + 9.2, -9.1), "nose", Hd)
    k.cube((-2.4, top + 5.6, -8.8), (2.4, top + 6.3, -5.0), "pelt_in", Hd)               # нижня щелепа
    for x in (-1.9, -0.7, 0.7, 1.9):
        k.box((x, top + 6.0, -8.4 + abs(x) * 0.2), (0.45, 1.1 if abs(x) > 1 else 0.7, 0.45), "tooth", Hd)
    for s in (1, -1):
        k.side(s, (1.6, top + 9.4, -2.6), (3.8, top + 12.4, -1.0), "fur", Hd, rot=(-10, 0, -14), origin=(2.7, top + 9.6, -1.8))
        k.side(s, (2.0, top + 9.6, -2.7), (3.4, top + 11.6, -2.55), "pelt_in", Hd, rot=(-10, 0, -14), origin=(2.7, top + 9.6, -1.8))
        k.side(s, (1.6, top + 8.4, -7.0), (2.4, top + 9.0, -6.2), "eye", Hd)             # скляні очі вовка
        k.side(s, (4.2, top - 2.0, -3.6), (5.0, top + 7.0, 3.6), "fur", Hd)
    k.cube((-4.7, top - 3.0, 3.8), (4.7, top + 7.0, 5.0), "fur", Hd)
    for s, sd in ((1, "l"), (-1, "r")):
        A, F = "arm_" + sd, "fore_" + sd
        cx = s * H["ax"]
        x0, x1 = cx - 2.3, cx + 2.3
        k.cube((x0, 16, -2.3), (x1, 23.8, 2.3), "skin", A, decal={"north": _woad})
        k.cube((x0 - 0.15, 18.4, -2.45), (x1 + 0.15, 19.2, 2.45), "bronze", A)           # браслет на біцепсі
        k.cube((x0, 10.3, -2.3), (x1, 16, 2.3), "skin", F)
        k.cube((x0 - 0.3, 10.4, -2.6), (x1 + 0.3, 13.6, 2.6), "strap", F)
        k.cube((x0 - 0.35, 13.0, -2.65), (x1 + 0.35, 13.6, 2.65), "bronze", F)
        g = k.group("axe_" + sd, (cx, 10.6, 0), parent=F)
        k.cube((cx - 0.45, 5.0, -0.45), (cx + 0.45, 20.0, 0.45), "wood", g)
        k.cube((cx - 0.55, 9.2, -0.55), (cx + 0.55, 12.2, 0.55), "strap", g)
        k.cube((cx - 0.6, 17.6, -0.6), (cx + 0.6, 20.4, 0.6), "axe", g)
        k.cube((cx - 0.25, 16.6, -4.4), (cx + 0.25, 21.0, -0.6), "axe", g)                # бородата сокира
        k.cube((cx - 0.3, 14.6, -5.0), (cx + 0.3, 21.6, -4.1), "axe", g)
        k.cube((cx - 0.32, 15.0, -4.6), (cx + 0.32, 16.8, -3.0), "blood", g)
    pose = {"arm_r": (160, 0, 18), "fore_r": (30, 0, 0), "axe_r": (-20, 0, 0), "arm_l": (40, 0, -40), "fore_l": (60, 0, 0),
            "axe_l": (-60, 0, 0), "body": (14, 0, 0), "head": (-16, 0, 0),
            "leg_l": (34, 0, 0), "shin_l": (-40, 0, 0), "leg_r": (-24, 0, 0), "shin_r": (-18, 0, 0)}
    return k, pose, "Берсерк", "стрибок, шал нижче половини здоров'я"


# ======================================================================= 4. Відступниця
def renegade():
    k = Kit("renegade_maiden", 14, ppu=2)
    k.mat("steel", "metal", "#5a5e6a", rust="#6a4a2a", scratch=0.05)
    k.mat("steel_d", "metal", "#34363e", shine=16)
    k.mat("gold", "metal", "#8a7a44", shine=30)                                           # потьмяніле золото
    k.mat("mail", "mail", "#6a707c")
    k.mat("tunic", "cloth", "#1e2a4e", c2="#121a32")
    k.mat("cloak", "torn", "#26325e", c2="#161e3a", rag=6, holes=0.012)
    k.mat("skin", "skin", "#dac8be")
    k.mat("hair", "hair", "#d8d4cc", c2="#9a968e")
    k.mat("leather", "leather", "#3a2a20", stitch=True)
    k.mat("wood", "wood", "#4a3624")
    k.mat("blade", "metal", "#a8b0bc", shine=50)
    k.mat("bone", "bone", "#cfc6b0")
    k.mat("bone_d", "bone", "#8e8470")
    k.mat("feather", "feather", "#6a6a70", c2="#3a3a40")
    k.mat("char", "flat", "#1a1a1e", n=5)
    k.mat("ribbon", "cloth", "#5a1a22")
    k.mat("shield", "wood", "#3a3e48", grain="x")
    k.mat("ember", "glow", "#ff8a4a")
    H = k.humanoid(legh=12, torso=(8, 12, 4), arm=(4, 12, 4), stance=2.0)
    top = H["top"]
    for s, sd in ((1, "l"), (-1, "r")):
        L, S = "leg_" + sd, "shin_" + sd
        k.side(s, (0.1, 6, -2), (3.9, 12, 2), "tunic", L)
        k.side(s, (0.1, 0, -2), (3.9, 6, 2), "tunic", S)
        k.side(s, (0.25, 1.8, -2.5), (3.75, 5.8, 2.1), "steel", S)                       # поножі
        k.side(s, (0.5, 5.2, -2.85), (3.5, 7.4, -1.9), "steel_d", S)                     # наколінник
        k.side(s, (0.0, 0, -2.8), (4.0, 1.9, 2.2), "leather", S)
        k.side(s, (0.15, 7.6, -2.3), (3.85, 11.2, 2.3), "mail", L)
    B = "body"
    k.cube((-4, 12, -2), (4, 24, 2), "tunic", B)
    k.cube((-4.3, 16.8, -2.5), (4.3, 23.4, 2.5), "steel", B)                              # кіраса
    k.cube((-4.4, 23.0, -2.62), (4.4, 23.7, 2.62), "gold", B)
    k.cube((-4.4, 16.6, -2.62), (4.4, 17.2, 2.62), "gold", B)
    k.box((0, 20.4, -2.7), (2.6, 2.6, 0.3), "gold", B)                                    # сонце на грудях...
    k.box((0, 20.4, -2.85), (3.6, 0.45, 0.2), "char", B, rot=(0, 0, 40))                  # ...перекреслене
    k.box((0, 20.4, -2.85), (3.6, 0.45, 0.2), "char", B, rot=(0, 0, -40))
    k.plates(-4.2, 4.2, -2.2, 2.2, 16.6, 3, 1.4, "steel_d", B, trim="gold", flare=0.15, thick=0.2)
    k.belt(-4, 4, -2, 2, 12.4, 1.2, "leather", B, buckle="gold")
    k.strips(-4.2, 4.2, 12.6, -2.6, [5, 6.2, 4.4, 6.0, 5.4], "cloak", B, thick=0.35, tilt=4)    # рвана туніка спереду
    # рваний плащ на одному плечі
    k.strips(-4.4, 4.4, 24.2, 2.2, [16, 19, 13, 18, 20.5, 14], "cloak", B, thick=0.45, tilt=9, sway=4)
    for s in (1, -1):
        k.plates(s * 4.0 if s > 0 else -6.6, 6.6 if s > 0 else -4.0, -2.6, 2.6, 25.4, 3, 1.3, "steel", B, trim="gold", flare=0.2, thick=0.1)
    # КРИЛА БЕЗ ПІР'Я: кістяний каркас як рука (плече, передпліччя, пальці), обпалені залишки пер, жаринки
    def bone(g, p0, p1, t, mat="bone"):
        """Кістка від p0 до p1 (у площині XY, ліва сторона), товщина t; повертає кінець."""
        dx, dy = p1[0] - p0[0], p1[1] - p0[1]
        ln, ang = math.hypot(dx, dy), math.degrees(math.atan2(dy, dx))
        for s_ in (1, -1):
            k.side(s_, (p0[0], p0[1] - t / 2, p0[2] - t / 2), (p0[0] + ln, p0[1] + t / 2, p0[2] + t / 2), mat, g[s_],
                   rot=(0, 0, ang), origin=(p0[0], p0[1], p0[2]))
        return p1
    gw = {}
    for s, sd in ((1, "l"), (-1, "r")):
        gw[s] = k.group("wing_" + sd, (s * 2.0, 21.5, 2.6), (12, s * -22, 0), parent=B)
        k.side(s, (1.0, 20.4, 2.0), (3.0, 22.6, 3.4), "steel_d", gw[s])                      # кріплення до броні
    sh = (2.0, 21.5, 3.0)
    el = bone(gw, sh, (7.5, 27.5, 3.0), 1.1)                                                  # плечова
    k.both((el[0] - 0.7, el[1] - 0.7, 2.3), (el[0] + 0.7, el[1] + 0.7, 3.7), "bone_d", gw[1], gw[-1])
    wr = bone(gw, el, (15.5, 25.0, 3.0), 0.9)                                                 # передпліччя
    k.both((wr[0] - 0.6, wr[1] - 0.6, 2.4), (wr[0] + 0.6, wr[1] + 0.6, 3.6), "bone_d", gw[1], gw[-1])
    bone(gw, wr, (19.5, 27.0, 3.0), 0.6)                                                      # «великий палець»
    for j, (ex, ey) in enumerate(((20.0, 18.5), (17.0, 15.0), (13.8, 13.5), (10.8, 15.5))):  # пальці донизу
        bone(gw, (wr[0], wr[1], 3.0), (ex, ey, 3.0), 0.7 if j else 0.8)
        if j in (0, 2):                                                                       # уцілілі обпалені пера
            k.both((ex - 0.7, ey - 4.6, 2.75), (ex + 0.7, ey + 0.4, 3.25), "feather", gw[1], gw[-1],
                   rot=(0, 0, 8), origin=(ex, ey, 3.0))
            k.both((ex - 0.6, ey - 5.2, 2.8), (ex + 0.6, ey - 4.4, 3.2), "char", gw[1], gw[-1], rot=(0, 0, 8), origin=(ex, ey, 3.0))
        if j == 1:
            k.both((ex - 0.4, ey - 0.4, 2.6), (ex + 0.4, ey + 0.4, 3.4), "ember", gw[1], gw[-1])
    for (x, y, ln) in ((5.0, 24.2, 3.4), (6.6, 25.8, 5.0), (9.8, 26.6, 4.2), (12.4, 25.9, 6.0), (14.2, 25.3, 3.0)):  # обскубані пера на кістці
        k.both((x - 0.6, y - ln, 3.2), (x + 0.6, y, 3.6), "feather", gw[1], gw[-1], rot=(0, 0, -8), origin=(x, y, 3.4))
        k.both((x - 0.5, y - ln - 0.6, 3.25), (x + 0.5, y - ln + 0.2, 3.55), "char", gw[1], gw[-1], rot=(0, 0, -8), origin=(x, y, 3.4))
    Hd = "head"
    k.cube((-4, top, -4), (4, top + 8, 4), "skin", Hd,
           decal={"north": face_decal(eyes="#8ac8ff", sclera="#eeeef2", eye_y=0.46, eye_dx=0.21, eye_w=3, brow="#9a968e",
                                      mouth="#8a5a5a", scar=1)})
    k.cube((-4.4, top + 5.6, -4.5), (4.4, top + 9.0, 4.4), "steel", Hd)                  # шолом валькірії
    k.cube((-4.5, top + 5.3, -4.6), (4.5, top + 6.0, 4.5), "gold", Hd)
    k.cube((-0.45, top + 6.0, -4.75), (0.45, top + 9.6, 3.8), "gold", Hd)
    k.cube((-0.4, top + 3.0, -4.75), (0.4, top + 5.6, -4.4), "steel_d", Hd)
    for s in (1, -1):
        k.side(s, (3.6, top + 1.8, -4.4), (4.6, top + 5.6, -1.4), "steel", Hd)
        k.side(s, (4.3, top + 6.2, -0.8), (5.6, top + 7.6, 0.6), "steel_d", Hd)            # зламані основи крилець
        k.side(s, (5.4, top + 6.6, -0.5), (6.1, top + 7.4, 0.3), "char", Hd)
    k.cube((-4.3, top - 2.4, 3.3), (4.3, top + 5.8, 4.5), "hair", Hd)
    for s in (1, -1):
        k.side(s, (3.0, top - 1.0, -3.6), (4.3, top + 5.6, -2.4), "hair", Hd)
    k.braid((0, top + 0.6, 4.2), 8, 1.7, 0.85, ("hair", "hair"), Hd)
    k.cube((-1.0, top - 12.6, 5.4), (1.0, top - 11.4, 7.6), "ribbon", Hd)
    for s, sd in ((1, "l"), (-1, "r")):
        A, F = "arm_" + sd, "fore_" + sd
        cx = s * H["ax"]
        x0, x1 = cx - 2, cx + 2
        k.cube((x0, 16, -2), (x1, 23.6, 2), "mail", A)
        k.cube((x0, 10.4, -2), (x1, 16, 2), "tunic", F)
        k.cube((x0 - 0.25, 11.0, -2.25), (x1 + 0.25, 15.6, 2.25), "steel", F)
        k.cube((x0 - 0.3, 15.2, -2.3), (x1 + 0.3, 15.8, 2.3), "gold", F)
        k.cube((x0 - 0.05, 9.4, -2.05), (x1 + 0.05, 11.0, 2.05), "leather", F)
    ax = H["ax"]
    k.group("spear", (-ax, 10.2, 0), parent="fore_r")
    k.cube((-ax - 0.4, -4, -0.4), (-ax + 0.4, 28, 0.4), "wood", "spear")
    k.cube((-ax - 0.55, 26.6, -0.55), (-ax + 0.55, 28.4, 0.55), "gold", "spear")
    k.cube((-ax - 0.9, 28.4, -0.2), (-ax + 0.9, 32.0, 0.2), "blade", "spear")
    k.cube((-ax - 0.5, 32.0, -0.16), (-ax + 0.5, 33.6, 0.16), "blade", "spear")
    k.cube((-ax - 0.12, 28.4, -0.28), (-ax + 0.12, 33.0, 0.28), "steel_d", "spear")
    k.cube((-ax - 0.05, 21.0, 0.4), (-ax + 0.05, 26.4, 4.6), "cloak", "spear")            # обірваний прапорець
    k.group("shield", (ax, 11, -2.4), parent="fore_l")
    for i in range(8):
        yb = 6.0 + i * 1.6
        ym = yb + 0.8 - 12.4
        hw = 5.6 * math.sqrt(max(0.15, 1 - (ym / 6.8) ** 2))
        k.cube((ax - hw, yb, -3.2), (ax + hw, yb + 1.6, -2.5), "shield", "shield")
    k.box((ax, 12.4, -3.6), (2.6, 2.6, 0.8), "gold", "shield")
    k.box((ax, 12.4, -3.25), (0.5, 12, 0.2), "char", "shield", rot=(0, 0, 26))             # тріщина
    pose = {"arm_r": (35, 0, 10), "fore_r": (45, 0, 0), "spear": (10, 0, 0), "arm_l": (8, 0, -14), "fore_l": (20, 0, 0), "shield": (0, 0, 0),
            "head": (-8, -14, 0), "leg_l": (10, 0, 0), "shin_l": (-12, 0, 0), "leg_r": (-8, 0, 0)}
    return k, pose, "Відступниця", "спис і щит, крила без пір'я"


# ======================================================================= 5. Скальд-мрець
def _runes(img, rnd, ppu):
    h, w = img.shape[:2]
    for i in range(3):
        x = int(w * (0.2 + 0.3 * i))
        y = int(h * rnd.uniform(0.2, 0.7))
        for d in range(3 * ppu):
            px(img, x, y + d, "#8affd0")
        for d in range(ppu * 2):
            px(img, x + d, y + d, "#8affd0")


def skald():
    k = Kit("dead_skald", 15, ppu=2)
    k.mat("skin", "skin", "#a6ae9e", veins="#6e7a6a")
    k.mat("bone", "bone", "#d8d2bc")
    k.mat("robe", "cloth", "#6a2a2a", c2="#4a1c1c")
    k.mat("robe_t", "torn", "#5a2424", c2="#3a1616", rag=3, holes=0.008)
    k.mat("trim", "metal", "#b08a3a", shine=30)
    k.mat("beard", "hair", "#c8ccc8", c2="#8a908a")
    k.mat("fur", "fur", "#6e5a44", c2="#9a8468")
    k.mat("wood", "wood", "#8a6a44")
    k.mat("wood_d", "wood", "#5a4028")
    k.mat("string", "flat", "#e8e0c8", n=2, bevel=0)
    k.mat("rune", "glow", "#8affd0")
    k.mat("horn", "bone", "#d0c09a")
    k.mat("leather", "leather", "#3e2c20", stitch=True)
    k.mat("eyeglow", "glow", "#8affc8")
    H = k.humanoid(legh=12, torso=(8.4, 12, 4.6), arm=(4, 12, 4), stance=2.0)
    top = H["top"]
    for s, sd in ((1, "l"), (-1, "r")):
        L, S = "leg_" + sd, "shin_" + sd
        k.side(s, (0.1, 6, -2), (3.9, 12, 2), "robe", L)
        k.side(s, (0.1, 0, -2), (3.9, 6, 2), "robe", S)
        k.side(s, (-0.05, 0, -2.5), (4.05, 1.4, 2.2), "leather", S)
    B = "body"
    k.cube((-4.2, 12, -2.3), (4.2, 24, 2.3), "robe", B)
    # мантія до землі: полотнища спереду й ззаду, рвані
    k.strips(-4.6, 4.6, 13.0, -2.7, [12.6, 12.0, 12.8, 12.4, 12.9], "robe_t", B, thick=0.4, tilt=3, sway=1.5)
    k.strips(-4.6, 4.6, 13.0, 2.4, [12.4, 12.9, 12.2, 12.8, 12.5], "robe_t", B, thick=0.4, tilt=4, sway=1.5)
    for s in (1, -1):
        k.side(s, (4.25, 0.6, -2.6), (4.75, 13.0, 2.6), "robe_t", B)
    k.cube((-0.6, 1.0, -3.2), (0.6, 23.6, -2.9), "trim", B)
    k.belt(-4.2, 4.2, -2.3, 2.3, 12.6, 1.4, "leather", B, buckle="trim")
    k.cube((-4.4, 14.0, -2.75), (4.4, 22.0, -2.45), "robe", B, decal={"north": _runes})
    k.cube((-5.2, 20.6, -3.1), (5.2, 24.6, 3.1), "fur", B)                               # хутряний комір
    k.tufts((0, 24.4, 0), (4.8, 0.5, 2.7), 22, (1.6, 1.8, 1.4), "fur", B)
    # ріг на ремені й мішечок
    k.group("horn", (3.8, 12.0, -2.4), (0, 0, 28), parent=B)
    for j in range(5):
        r = 1.0 - j * 0.15
        k.box((3.8 + j * 0.5, 12.0 - j * 1.1, -2.6), (r * 1.6, 1.3, r * 1.6), "horn", "horn", rot=(0, 0, j * 6))
    k.box((3.8, 12.6, -2.6), (1.8, 0.4, 1.8), "trim", "horn")
    k.cube((-4.2, 10.0, -3.2), (-2.2, 12.6, -2.3), "leather", B)
    Hd = "head"
    k.cube((-3.8, top, -3.8), (3.8, top + 7.6, 3.8), "skin", Hd,
           decal={"north": face_decal(eyes="#b6ffe0", sclera=None, eye_y=0.44, eye_dx=0.21, eye_w=3, glow=True, brow="#c8ccc8",
                                      extra=lambda img, r, p: [px(img, x, y, "#d8d2bc") for x in range(3, 8) for y in range(5, 8)])})
    k.box((-1.6, top + 4.1, -3.85), (1.8, 0.8, 0.15), "eyeglow", Hd)
    k.box((1.6, top + 4.1, -3.85), (1.8, 0.8, 0.15), "eyeglow", Hd)
    k.beard(3.6, top + 3.0, -3.8, 9.5, "beard", Hd, braids=1, depth=1.2)
    k.cube((-3.0, top + 2.4, -4.3), (3.0, top + 3.2, -3.8), "beard", Hd)
    k.cube((-0.9, top - 10.4, -5.6), (0.9, top - 9.6, -4.6), "trim", Hd)
    k.cube((-4.2, top - 2.0, 3.0), (4.2, top + 6.4, 4.4), "beard", Hd)
    for s in (1, -1):
        k.side(s, (3.6, top - 1.0, -3.0), (4.4, top + 6.0, 3.2), "beard", Hd)
    k.cube((-4.3, top + 6.0, -4.3), (4.3, top + 8.6, 4.3), "fur", Hd)                    # хутряна шапка
    k.cube((-3.4, top + 8.6, -3.4), (3.4, top + 10.0, 3.4), "robe", Hd)
    k.cube((-0.5, top + 10.0, -0.5), (0.5, top + 10.8, 0.5), "trim", Hd)
    for s, sd in ((1, "l"), (-1, "r")):
        A, F = "arm_" + sd, "fore_" + sd
        cx = s * H["ax"]
        x0, x1 = cx - 2, cx + 2
        k.cube((x0, 16, -2), (x1, 23.6, 2), "robe", A)
        k.cube((x0 - 0.4, 10.6, -2.4), (x1 + 0.4, 16.2, 2.4), "robe", F)                  # широкий рукав
        k.strips(x0 - 0.4, x1 + 0.4, 11.0, -2.5, [1.6, 2.4, 1.2], "robe_t", F, thick=0.3, tilt=2, sway=2)
        k.cube((x0 + 0.6, 8.6, -1.4), (x1 - 0.6, 10.6, 1.4), "skin", F)                   # кістлява кисть
        k.cube((x0 + 0.8, 8.0, -1.6), (x0 + 1.4, 9.4, -0.9), "bone", F)
        k.cube((x1 - 1.4, 8.0, -1.6), (x1 - 0.8, 9.4, -0.9), "bone", F)
    ax = H["ax"]
    k.group("lyre", (ax, 9.6, -2.0), parent="fore_l")
    k.cube((ax - 2.6, 6.0, -3.4), (ax + 2.6, 8.6, -2.2), "wood", "lyre")
    k.cube((ax - 2.8, 8.6, -3.4), (ax - 1.6, 17.0, -2.2), "wood", "lyre", rot=(0, 0, -8), origin=(ax - 2.2, 8.6, -2.8))
    k.cube((ax + 1.6, 8.6, -3.4), (ax + 2.8, 17.0, -2.2), "wood", "lyre", rot=(0, 0, 8), origin=(ax + 2.2, 8.6, -2.8))
    k.cube((ax - 3.6, 16.2, -3.4), (ax + 3.6, 17.4, -2.2), "wood_d", "lyre")
    for j in range(5):
        x = ax - 1.4 + j * 0.7
        k.cube((x - 0.06, 8.6, -2.86), (x + 0.06, 16.2, -2.74), "string", "lyre")
    k.box((ax, 7.3, -3.5), (1.4, 1.4, 0.2), "rune", "lyre")
    pose = {"arm_l": (40, 30, 0), "fore_l": (40, 0, 0), "lyre": (-40, 0, 0), "arm_r": (50, -40, 8), "fore_r": (40, 0, 0),
            "head": (-18, 8, 0), "body": (-4, 0, 0)}
    return k, pose, "Скальд-мрець", "пісні лікують, тіні-відлуння"


BIG_YAW = {"renegade_maiden": 30, "dead_skald": -24}
BUILDERS = {"fallen_huscarl": huskarl, "shadow_archer": archer, "berserker": berserk, "renegade_maiden": renegade, "dead_skald": skald}

if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "."
    only = set(sys.argv[2:])
    os.makedirs(out, exist_ok=True)
    cards = []
    for name, fn in BUILDERS.items():
        if only and name not in only:
            continue
        k, pose, title, sub = fn()
        yaw = BIG_YAW.get(name, -32)
        bb = k.build()
        json.dump(bb, open(os.path.join(out, name + ".bbmodel"), "w"), ensure_ascii=False)
        sheet = turnaround(bb, pose, title, sub, size=360, scale=8.0, center_y=16, big_yaw=yaw)
        sheet.save(os.path.join(out, name + ".png"))
        print(name, len(bb["elements"]), "cubes", bb["resolution"])
        cards.append((render(bb, pose, yaw=yaw, size=460, scale=9.0, center_y=16), title, sub))
    if len(cards) > 1:
        W, Hh = 460, 560
        sheet = Image.new("RGB", (W * len(cards), Hh), (28, 29, 40))
        d = ImageDraw.Draw(sheet)
        f1, f2 = _font(28, True), _font(19)
        for i, (img, title, sub) in enumerate(cards):
            sheet.paste(img, (i * W, 0))
            d.text((i * W + (W - d.textlength(title, font=f1)) / 2, 474), title, fill=(255, 224, 138), font=f1)
            d.text((i * W + (W - d.textlength(sub, font=f2)) / 2, 516), sub, fill=(190, 196, 214), font=f2)
        sheet.save(os.path.join(out, "contenders_sheet.png"))
