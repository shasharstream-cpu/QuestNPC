"""Анімації Валькірії (animkit). python3 valk_anims.py <вхід.bbmodel> <вихід.bbmodel>
Поза спокою: спис у правій руці збоку, щит у лівій перед собою (передпліччя вперед), крила напіврозкриті."""
import sys, json, math
sys.path.insert(0, __import__("os").path.dirname(__file__))
from animkit import *
Z = (0, 0, 0)
def K(*p): return keys(list(p))
X = lambda f: (lambda t: (f(t), 0.0, 0.0))
def wings(fl, fr=None):
    """крила: fl(t) -> (x, y, z) для лівого; правому віддзеркалюємо Y і Z."""
    fr = fr or (lambda t: (lambda v: (v[0], -v[1], -v[2]))(fl(t)))
    return {"wing_l": {"rotation": fl}, "wing_r": {"rotation": fr}}

# ---------- спокій: дихає, крила повільно дихають разом із нею, коса і стрічка живуть
L = 4.0
idle = {
    "body": {"rotation": wave(1.2, L, axis=0)},
    "head": {"rotation": add(noise(10, L, 0.7, axis=1), noise(3, L, 1.9, axis=0))},
    "arm_r": {"rotation": wave(1.5, L, 0.3)},
    "arm_l": {"rotation": wave(1.5, L, 0.6)},
    "spear": {"rotation": lag(wave(1.5, L, axis=2), 0.3, L)},
    "root": {"position": lambda t: (0, 0.12 * math.cos(2 * math.pi * t / L), 0)},
    **wings(lambda t: (0, 3 * math.sin(2 * math.pi * t / L), 5 * math.sin(2 * math.pi * t / L - 0.6))),
}
# ---------- хода: крок з коліном, щит тримає перед собою, спис ритмічно погойдується
W = 1.0
P = lambda t: 2 * math.pi * t / W
walk = {
    "leg_l": {"rotation": X(lambda t: 24 * math.sin(P(t)))},
    "leg_r": {"rotation": X(lambda t: -24 * math.sin(P(t)))},
    "shin_l": {"rotation": X(lambda t: -22 * max(0, -math.sin(P(t) + 0.6)) - 4)},
    "shin_r": {"rotation": X(lambda t: -22 * max(0, math.sin(P(t) + 0.6)) - 4)},
    "body": {"rotation": lambda t: (-3 + 1.2 * math.cos(2 * P(t)), 4 * math.sin(P(t)), 1.5 * math.sin(P(t)))},
    "head": {"rotation": lambda t: (2 - 1.2 * math.cos(2 * P(t) - 0.5), -4 * math.sin(P(t)), 0)},
    "root": {"position": lambda t: (0, -0.35 * (1 - math.cos(2 * P(t))), 0)},
    "arm_r": {"rotation": X(lambda t: -10 * math.sin(P(t) - 0.3))},
    "fore_r": {"rotation": X(lambda t: 6 * math.sin(P(t) - 0.6))},
    "spear": {"rotation": X(lambda t: 4 * math.sin(P(t) - 0.9))},
    "arm_l": {"rotation": X(lambda t: 3 * math.sin(P(t)))},
    **wings(lambda t: (0, 10, -6 + 3 * math.sin(2 * P(t) - 1.0))),
}
# ---------- випад списом: опускає спис, відводить руку - короткий різкий випад з коліном уперед - повернення
thrust_arm = K((0, Z), (0.22, (40, 0, -6), "in"), (0.32, (82, 0, -6), "out"), (0.48, (80, 0, -6)), (0.8, Z))
attack = {
    "arm_r": {"rotation": thrust_arm},
    "fore_r": {"rotation": K((0, Z), (0.22, (-8, 0, 0), "in"), (0.32, (-38, 0, 0), "out"), (0.48, (-36, 0, 0)), (0.8, Z))},
    "spear": {"rotation": K((0, Z), (0.22, (-132, 0, -16)), (0.32, (-136, 0, -16), "out"), (0.48, (-134, 0, -16)), (0.8, Z))},
    "body": {"rotation": K((0, Z), (0.22, (4, 22, 0), "in"), (0.32, (-10, -26, 0), "out"), (0.48, (-9, -24, 0)), (0.8, Z))},
    "head": {"rotation": K((0, Z), (0.22, (-2, -18, 0)), (0.32, (6, 24, 0), "out"), (0.48, (6, 22, 0)), (0.8, Z))},
    "leg_l": {"rotation": K((0, Z), (0.22, (8, 0, 0)), (0.32, (34, 0, 0), "out"), (0.48, (32, 0, 0)), (0.8, Z))},
    "shin_l": {"rotation": K((0, Z), (0.32, (-30, 0, 0), "out"), (0.48, (-28, 0, 0)), (0.8, Z))},
    "leg_r": {"rotation": K((0, Z), (0.32, (-26, 0, 0), "out"), (0.48, (-24, 0, 0)), (0.8, Z))},
    "shin_r": {"rotation": K((0, Z), (0.32, (-18, 0, 0), "out"), (0.48, (-16, 0, 0)), (0.8, Z))},
    "root": {"position": K((0, Z), (0.22, (0, -0.4, 1.0)), (0.32, (0, -1.6, -3.0), "out"), (0.48, (0, -1.5, -2.8)), (0.8, Z))},
    **wings(lambda t: lag(K((0, Z), (0.22, (0, 14, 10)), (0.32, (0, -16, -8), "out"), (0.8, Z)), 0.05)(t)),
}
# ---------- блок щитом: щит піднімається перед обличчям (сума плеча і передпліччя стала - щит дивиться вперед)
block = {
    "arm_l": {"rotation": K((0, Z), (0.15, (78, -8, -8), "out"), (0.5, (78, -8, -8)), (0.7, Z))},
    "fore_l": {"rotation": K((0, Z), (0.15, (-78, 0, 0), "out"), (0.5, (-78, 0, 0)), (0.7, Z))},
    "body": {"rotation": K((0, Z), (0.15, (-6, 10, 0), "out"), (0.5, (-6, 10, 0)), (0.7, Z))},
    "head": {"rotation": K((0, Z), (0.15, (-6, -8, 0)), (0.5, (-6, -8, 0)), (0.7, Z))},
    "shin_l": {"rotation": K((0, Z), (0.15, (-12, 0, 0)), (0.5, (-12, 0, 0)), (0.7, Z))},
    "shin_r": {"rotation": K((0, Z), (0.15, (-12, 0, 0)), (0.5, (-12, 0, 0)), (0.7, Z))},
    "root": {"position": K((0, Z), (0.15, (0, -0.8, 0)), (0.5, (0, -0.8, 0)), (0.7, Z))},
    **wings(K((0, Z), (0.15, (0, 18, -10)), (0.5, (0, 18, -10)), (0.7, Z))),
}
# ---------- удар щитом: різкий поштовх щитом уперед усім корпусом
bash = {
    "arm_l": {"rotation": K((0, Z), (0.2, (30, 20, 0), "in"), (0.3, (60, -10, -6), "out"), (0.45, (58, -10, -6)), (0.75, Z))},
    "fore_l": {"rotation": K((0, Z), (0.2, (-20, 0, 0), "in"), (0.3, (-58, 0, 0), "out"), (0.45, (-56, 0, 0)), (0.75, Z))},
    "body": {"rotation": K((0, Z), (0.2, (4, -18, 0), "in"), (0.3, (-12, 20, 0), "out"), (0.45, (-10, 18, 0)), (0.75, Z))},
    "root": {"position": K((0, Z), (0.2, (0, -0.4, 1.2)), (0.3, (0, -1.0, -3.4), "out"), (0.45, (0, -1.0, -3.2)), (0.75, Z))},
    "leg_r": {"rotation": K((0, Z), (0.3, (28, 0, 0), "out"), (0.45, (26, 0, 0)), (0.75, Z))},
    "shin_r": {"rotation": K((0, Z), (0.3, (-24, 0, 0), "out"), (0.45, (-22, 0, 0)), (0.75, Z))},
    "leg_l": {"rotation": K((0, Z), (0.3, (-20, 0, 0), "out"), (0.75, Z))},
    **wings(lag(K((0, Z), (0.2, (0, -10, 12)), (0.3, (0, 16, -10), "out"), (0.75, Z)), 0.05)),
}
# ---------- піке: змах крилами вгору - крила складаються назад, спис вістрям униз - приземлення з присіданням
dive = {
    **wings(K((0, Z), (0.25, (0, -10, 40), "out"), (0.45, (0, 8, -20), "in"), (0.6, (0, 30, -30)), (0.95, (0, 30, -30)),
              (1.05, (0, -6, 30), "out"), (1.4, Z))),
    "arm_r": {"rotation": K((0, Z), (0.45, (120, 0, -10)), (0.95, (125, 0, -10)), (1.05, (40, 0, -6), "out"), (1.4, Z))},
    "fore_r": {"rotation": K((0, Z), (0.45, (-30, 0, 0)), (0.95, (-30, 0, 0)), (1.05, (-10, 0, 0)), (1.4, Z))},
    "spear": {"rotation": K((0, Z), (0.45, (110, 0, -16)), (0.95, (110, 0, -16)), (1.05, (-20, 0, -10)), (1.4, Z))},
    "body": {"rotation": K((0, Z), (0.25, (8, 0, 0)), (0.6, (-24, 0, 0)), (0.95, (-26, 0, 0)), (1.05, (-14, 0, 0), "out"), (1.4, Z))},
    "leg_l": {"rotation": K((0, Z), (0.6, (-10, 0, 0)), (0.95, (-14, 0, 0)), (1.05, (30, 0, 0), "out"), (1.4, Z))},
    "leg_r": {"rotation": K((0, Z), (0.6, (-18, 0, 0)), (0.95, (-20, 0, 0)), (1.05, (30, 0, 0), "out"), (1.4, Z))},
    "shin_l": {"rotation": K((0, Z), (0.6, (-20, 0, 0)), (0.95, (-22, 0, 0)), (1.05, (-55, 0, 0), "out"), (1.4, Z))},
    "shin_r": {"rotation": K((0, Z), (0.6, (-28, 0, 0)), (0.95, (-30, 0, 0)), (1.05, (-55, 0, 0), "out"), (1.4, Z))},
    "root": {"position": K((0, Z), (0.25, (0, 2, 0)), (1.0, (0, 0, 0)), (1.05, (0, -4.5, 0), "out"), (1.4, Z))},
}
# ---------- спалах: спис угору до неба, крила розкриті, голова закинута - блискавка
flash = {
    "arm_r": {"rotation": K((0, Z), (0.35, (165, 0, -12)), (0.75, (170, 0, -12)), (1.1, Z))},
    "fore_r": {"rotation": K((0, Z), (0.35, (-34, 0, 0)), (0.75, (-34, 0, 0)), (1.1, Z))},
    "spear": {"rotation": K((0, Z), (0.35, (-131, 0, -16)), (0.75, (-131, 0, -16)), (1.1, Z))},
    "head": {"rotation": K((0, Z), (0.35, (22, 0, 0)), (0.75, (24, 0, 0)), (1.1, Z))},
    "body": {"rotation": K((0, Z), (0.35, (8, 0, 0)), (0.75, (8, 0, 0)), (1.1, Z))},
    "root": {"position": K((0, Z), (0.35, (0, 1.0, 0)), (0.75, (0, 1.0, 0)), (1.1, Z))},
    **wings(K((0, Z), (0.35, (0, -18, 30), "out"), (0.75, (0, -20, 34)), (1.1, Z))),
}
# ---------- друге дихання: б'є списом об землю, крила здіймаються, сонце розгорається
rage = {
    "arm_r": {"rotation": K((0, Z), (0.4, (60, 0, -6)), (0.55, (10, 0, -6), "out"), (1.3, (10, 0, -6)), (1.6, Z))},
    "spear": {"rotation": K((0, Z), (0.4, (-30, 0, 0)), (0.55, (0, 0, 0), "out"), (1.6, Z))},
    "root": {"position": K((0, Z), (0.4, (0, 1.2, 0)), (0.55, (0, -1.4, 0), "out"), (1.3, (0, -0.6, 0)), (1.6, Z))},
    "head": {"rotation": K((0, Z), (0.4, (-12, 0, 0)), (0.7, (26, 0, 0)), (1.3, (24, 0, 0)), (1.6, Z))},
    "body": {"rotation": K((0, Z), (0.4, (-10, 0, 0)), (0.7, (10, 0, 0)), (1.3, (10, 0, 0)), (1.6, Z))},
    "shin_l": {"rotation": K((0, Z), (0.55, (-20, 0, 0), "out"), (1.3, (-8, 0, 0)), (1.6, Z))},
    "shin_r": {"rotation": K((0, Z), (0.55, (-20, 0, 0), "out"), (1.3, (-8, 0, 0)), (1.6, Z))},
    **wings(K((0, Z), (0.4, (0, 10, -10)), (0.7, (0, -22, 44), "out"), (1.3, (0, -22, 46)), (1.6, Z))),
}
# ---------- прибуття з неба і відліт (зникнення)
arrive = {
    "root": {"position": K((0, (0, 60, 0)), (1.0, (0, 2, 0), "out"), (1.15, (0, -2.5, 0)), (1.5, Z))},
    "shin_l": {"rotation": K((0, (-20, 0, 0)), (1.0, (-20, 0, 0)), (1.15, (-45, 0, 0), "out"), (1.5, Z))},
    "shin_r": {"rotation": K((0, (-30, 0, 0)), (1.0, (-30, 0, 0)), (1.15, (-45, 0, 0), "out"), (1.5, Z))},
    "leg_l": {"rotation": K((0, Z), (1.0, Z), (1.15, (24, 0, 0), "out"), (1.5, Z))},
    "leg_r": {"rotation": K((0, Z), (1.0, Z), (1.15, (24, 0, 0), "out"), (1.5, Z))},
    **wings(lambda t: (0, -8, 34 * math.sin(2 * math.pi * t / 0.5)) if t < 1.0 else
            K((1.0, (0, -8, 0)), (1.15, (0, -14, 30), "out"), (1.5, Z))(t)),
}
vanish = {
    "root": {"position": K((0, Z), (0.3, (0, -1.5, 0)), (1.2, (0, 70, 0), "in")),
             "scale": K((0, (1, 1, 1)), (0.8, (1, 1, 1)), (1.2, (0.4, 0.4, 0.4), "in"))},
    "shin_l": {"rotation": K((0, Z), (0.3, (-40, 0, 0)), (0.5, (-10, 0, 0)))},
    "shin_r": {"rotation": K((0, Z), (0.3, (-40, 0, 0)), (0.5, (-20, 0, 0)))},
    **wings(lambda t: (0, -10, 30 * math.sin(2 * math.pi * t / 0.45))),
}
# ---------- політ (декорації над храмом): тіло лягає вперед, ноги тягнуться позаду, два змахи - ковзання.
# fly_r / fly_l - те саме з креном у бік центру кола (кружляє за / проти годинникової стрілки).
F = 1.6
def flap_env(t):
    return 0.5 - 0.5 * math.cos(2 * math.pi * t / F)
def fly_pose(bank):
    S = lambda ph, per=F: math.sin(2 * math.pi * per_t(ph, per))
    return {
        # майже горизонтально, як стріла; на змаху трохи підіймає груди, на ковзанні лягає нижче
        "root": {"rotation": lambda t: (-72 + 6 * flap_env(t) * math.sin(2 * math.pi * t / 0.4 - 1.0), 0, bank + 4 * math.sin(2 * math.pi * t / F)),
                 "position": lambda t: (0, 12 + 1.2 * math.sin(2 * math.pi * t / F - 1.0), 0)},
        "head": {"rotation": lambda t: (64 - 4 * math.sin(2 * math.pi * t / F - 1.2), -bank * 0.5, 0)},
        # ноги разом, витягнуті, одна трохи зігнута; хвилею запізнюються за тілом
        "leg_l": {"rotation": lambda t: (4 + 4 * math.sin(2 * math.pi * t / F - 2.0), 0, 1)},
        "leg_r": {"rotation": lambda t: (-2 + 4 * math.sin(2 * math.pi * t / F - 2.5), 0, -1)},
        "shin_l": {"rotation": lambda t: (-6 - 4 * max(0, math.sin(2 * math.pi * t / F - 2.8)), 0, 0)},
        "shin_r": {"rotation": lambda t: (-22 - 6 * max(0, math.sin(2 * math.pi * t / F - 3.2)), 0, 0)},
        # спис уперед, як у Валькірії, що веде за собою; щит притиснутий до тіла
        "arm_r": {"rotation": lambda t: (158 + 4 * math.sin(2 * math.pi * t / F - 1.5), 0, -8)},
        "fore_r": {"rotation": lambda t: (-30, 0, 0)},
        "spear": {"rotation": lambda t: (-120, 0, -16)},
        "arm_l": {"rotation": lambda t: (6 + 3 * math.sin(2 * math.pi * t / F - 1.8), 0, 10)},
        "fore_l": {"rotation": lambda t: (-50, 0, 0)},
        # крила: два могутні змахи, потім широко розкриті ковзають
        **wings(lambda t: (0, -18 + 12 * flap_env(t) * math.cos(2 * math.pi * t / 0.4),
                           6 + 46 * flap_env(t) * math.sin(2 * math.pi * t / 0.4))),
    }
fly = fly_pose(0)
fly_r = fly_pose(22)
fly_l = fly_pose(-22)
# ---------- зависання в повітрі (відлетіла від кола до гравця): стоїть у повітрі, крила широко б'ють
H = 1.4
def hover_pose(point):
    fl = lambda t: math.sin(2 * math.pi * t / 0.7)
    d = {
        "root": {"rotation": lambda t: (-12 + 3 * fl(t - 0.1), 0, 2 * math.sin(2 * math.pi * t / H)),
                 "position": lambda t: (0, 1.2 * fl(t - 0.25), 0)},
        "head": {"rotation": lambda t: (6 - 2 * fl(t), 3 * math.sin(2 * math.pi * t / H), 0)},
        "leg_l": {"rotation": lambda t: (8 + 4 * fl(t - 0.3), 0, 2)},
        "leg_r": {"rotation": lambda t: (-6 + 4 * fl(t - 0.35), 0, -2)},
        "shin_l": {"rotation": lambda t: (-14 - 6 * max(0, fl(t - 0.4)), 0, 0)},
        "shin_r": {"rotation": lambda t: (-30 - 6 * max(0, fl(t - 0.45)), 0, 0)},
        "arm_l": {"rotation": lambda t: (24 + 3 * fl(t - 0.2), 0, 8)},
        **wings(lambda t: (0, -14 + 8 * math.cos(2 * math.pi * t / 0.7), 8 + 42 * fl(t))),
    }
    if point:
        # спис вістрям на гравця: рука витягнута вперед, корпус трохи розвернутий у бік руки
        d["arm_r"] = {"rotation": lambda t: (95 + 2 * fl(t - 0.15), 6, -4)}
        d["fore_r"] = {"rotation": lambda t: (-5, 0, 0)}
        d["spear"] = {"rotation": lambda t: (180, 0, 0)}
        d["head"] = {"rotation": lambda t: (2 - 2 * fl(t), -8, 0)}
        d["root"]["rotation"] = lambda t: (-8 + 3 * fl(t - 0.1), -10, 2 * math.sin(2 * math.pi * t / H))
    else:
        d["arm_r"] = {"rotation": lambda t: (14 + 3 * fl(t - 0.2), 0, -6)}
    return d
hover = hover_pose(False)
point = hover_pose(True)
ANIMS = {"idle": (L, "loop", idle), "walk": (W, "loop", walk), "attack": (0.8, "once", attack),
         "block": (0.7, "once", block), "bash": (0.75, "once", bash), "dive": (1.4, "once", dive),
         "flash": (1.1, "once", flash), "rage": (1.6, "once", rage), "arrive": (1.5, "once", arrive),
         "vanish": (1.2, "hold", vanish),
         "fly": (F, "loop", fly), "fly_r": (F, "loop", fly_r), "fly_l": (F, "loop", fly_l),
         "hover": (H, "loop", hover), "point": (H, "loop", point)}
if __name__ == "__main__":
    bb = json.load(open(sys.argv[1], encoding="utf-8"))
    write_animations(bb, ANIMS)
    json.dump(bb, open(sys.argv[2], "w", encoding="utf-8"))
    print("ok", [a["name"] for a in bb["animations"]])
