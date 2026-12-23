"""Анімації Претендентів Танцю Валькірій (animkit). Кістки спільні: root, leg/shin, body, head, arm/fore + зброя.
python3 contender_anims.py <тека з .bbmodel>  - дописує анімації в кожен із п'яти файлів на місці.
Знаки «людські»: +X - кінцівка вперед/вгору, мінус на гомілці - коліно гнеться назад."""
import sys, json, math, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from animkit import *
from weaponkit import aim, vkeys, const_dir, edge_lead, check, world_dir, FWD, UP, BACK, DOWN
import numpy as np

Z = (0, 0, 0)
def K(*p): return keys(list(p))
X = lambda f: (lambda t: (f(t), 0.0, 0.0))


def hold(v):
    return lambda t: v


# ------------------------------------------------------------------ спільна основа
def base(guard):
    """guard: {кістка: (x, y, z)} - бойова стійка (зброя в руках), від неї відштовхуються всі рухи."""
    g = lambda b: guard.get(b, Z)
    L = 3.2
    idle = {
        "body": {"rotation": add(hold(g("body")), wave(1.6, L, axis=0))},
        "head": {"rotation": add(hold(g("head")), noise(9, L, 0.4, axis=1), noise(3, L, 1.3, axis=0))},
        "root": {"position": lambda t: (0, -0.15 + 0.15 * math.cos(2 * math.pi * t / L), 0)},
        "leg_l": {"rotation": hold(g("leg_l"))}, "leg_r": {"rotation": hold(g("leg_r"))},
        "shin_l": {"rotation": hold(g("shin_l"))}, "shin_r": {"rotation": hold(g("shin_r"))},
    }
    for b in ("arm_l", "arm_r", "fore_l", "fore_r"):
        idle[b] = {"rotation": add(hold(g(b)), wave(2.0, L, 0.5 if b.endswith("l") else 0.9))}
    W = 0.9
    P = lambda t: 2 * math.pi * t / W
    walk = {
        "leg_l": {"rotation": X(lambda t: g("leg_l")[0] + 26 * math.sin(P(t)))},
        "leg_r": {"rotation": X(lambda t: g("leg_r")[0] - 26 * math.sin(P(t)))},
        "shin_l": {"rotation": X(lambda t: -26 * max(0, -math.sin(P(t) + 0.6)) - 4)},
        "shin_r": {"rotation": X(lambda t: -26 * max(0, math.sin(P(t) + 0.6)) - 4)},
        "body": {"rotation": lambda t: (g("body")[0] + 4 + 1.2 * math.cos(2 * P(t)), g("body")[1] + 5 * math.sin(P(t)), 1.5 * math.sin(P(t)))},
        "head": {"rotation": lambda t: (g("head")[0] - 3 - 1.2 * math.cos(2 * P(t) - 0.5), g("head")[1] - 5 * math.sin(P(t)), 0)},
        "root": {"position": lambda t: (0, -0.4 * (1 - math.cos(2 * P(t))), 0)},
    }
    for b, sgn in (("arm_l", -1), ("arm_r", 1)):
        walk[b] = {"rotation": (lambda b, sgn: lambda t: (g(b)[0] + sgn * 12 * math.sin(P(t)), g(b)[1], g(b)[2]))(b, sgn)}
    for b in ("fore_l", "fore_r"):
        walk[b] = {"rotation": hold(g(b))}
    # поява: спускається з неба, приземляється в присід і випрямляється
    arrive = {
        "root": {"position": K((0, (0, 26, 0)), (0.7, (0, 0, 0), "in"), (0.85, (0, -2.2, 0), "out"), (1.5, Z))},
        "leg_l": {"rotation": K((0, (-20, 0, 0)), (0.7, (0, 0, 0)), (0.85, (38, 0, 0)), (1.5, g("leg_l")))},
        "leg_r": {"rotation": K((0, (10, 0, 0)), (0.7, (0, 0, 0)), (0.85, (38, 0, 0)), (1.5, g("leg_r")))},
        "shin_l": {"rotation": K((0, (-30, 0, 0)), (0.7, Z), (0.85, (-70, 0, 0)), (1.5, g("shin_l")))},
        "shin_r": {"rotation": K((0, (-10, 0, 0)), (0.7, Z), (0.85, (-70, 0, 0)), (1.5, g("shin_r")))},
        "body": {"rotation": K((0, (-10, 0, 0)), (0.7, Z), (0.85, (28, 0, 0)), (1.5, g("body")))},
        "arm_l": {"rotation": K((0, (-20, 0, 60)), (0.7, (-10, 0, 40)), (0.85, (20, 0, 20)), (1.5, g("arm_l")))},
        "arm_r": {"rotation": K((0, (-20, 0, -60)), (0.7, (-10, 0, -40)), (0.85, (20, 0, -20)), (1.5, g("arm_r")))},
        "head": {"rotation": K((0, (20, 0, 0)), (0.85, (-15, 0, 0)), (1.5, g("head")))},
    }
    # зникнення (кінець бою): осідає й тане вгору
    vanish = {
        "root": {"scale": K((0, (1, 1, 1)), (0.3, (1.1, 0.9, 1.1)), (1.0, (0.05, 1.6, 0.05), "in")),
                 "position": K((0, Z), (0.3, Z), (1.0, (0, 4, 0), "in"))},
        "head": {"rotation": K((0, g("head")), (0.4, (30, 0, 0)))},
    }
    return {"idle": (L, "loop", idle), "walk": (W, "loop", walk), "arrive": (1.5, "once", arrive), "vanish": (1.0, "hold", vanish)}


# ------------------------------------------------------------------ зброя
# Кожна зброя: кістка, ланцюг батьків, куди в моделі (у спокої) дивиться вістря/держак і лезо/лице.
SPECS = {
    "axe": (["body", "arm_r", "fore_r"], UP, FWD),          # сокира Хускарла: держак угору, лезо вперед
    "axe_r": (["body", "arm_r", "fore_r"], UP, FWD),
    "axe_l": (["body", "arm_l", "fore_l"], UP, FWD),
    "spear": (["body", "arm_r", "fore_r"], UP, FWD),        # спис: вістря вгору
    "shield": (["body", "arm_l", "fore_l"], FWD, UP),       # щит: лице вперед
    "bow": (["body", "arm_l", "fore_l"], FWD, UP),          # лук: стріла вперед, лук вертикально
    "lyre": (["body", "arm_l", "fore_l"], FWD, UP),         # ліра: лицем уперед
}


def arm_weapons(bones, dirs):
    """dirs: {кістка зброї: (dir_fn, up_fn)} - наводить зброю в кожному кадрі."""
    for w, (dfn, ufn) in dirs.items():
        chain, rd, ru = SPECS[w]
        bones[w] = {"rotation": aim(bones, chain, rd, ru, dfn, ufn)}
    return bones


def V(*v):
    return np.array(v, float)


def up_const(u):
    u = np.array(u, float)
    return lambda d: u


def K3(*p):
    """Ключі поз кістки: (час, (x, y, z)[, крива])."""
    return {"rotation": keys(list(p))}


def grip_report(name, bones, w, t):
    """Наскільки природний хват: кут між передпліччям і держаком (кулак тримає держак упоперек)."""
    chain = SPECS[w][0]
    fa = world_dir(bones, chain, (0, -1, 0), t)
    wd = world_dir(bones, chain + [w], SPECS[w][1], t)
    ang = math.degrees(math.acos(max(-1, min(1, float(np.dot(fa, wd))))))
    print(f"     хват {name}/{w} t={t:.2f}: кут передпліччя-зброя {ang:.0f}°")
    return ang


# ------------------------------------------------------------------ 1. Полеглий Хускарл: сокира в правій, щит у лівій
def huskarl():
    G = {"arm_r": (15, 0, 14), "fore_r": (70, 0, 0), "arm_l": (30, -25, -8), "fore_l": (70, 0, 0),
         "body": (4, 0, 0), "head": (-4, 0, 0), "leg_l": (10, 0, 0), "shin_l": (-12, 0, 0), "leg_r": (-6, 0, 0)}
    A = base(G)
    guard = {"axe": (const_dir(V(-0.15, 1, 0.3)), edge_lead()), "shield": (const_dir(V(0.15, 0, -1)), up_const(UP))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], guard)
    L = 0.95
    atk = {
        "arm_r": K3((0, G["arm_r"]), (0.32, (165, 0, 12), "in"), (0.44, (75, 0, 4), "out"), (0.56, (40, 0, 4)), (L, G["arm_r"])),
        "fore_r": K3((0, G["fore_r"]), (0.32, (40, 0, 0)), (0.44, (10, 0, 0), "out"), (0.56, (20, 0, 0)), (L, G["fore_r"])),
        "body": K3((0, G["body"]), (0.32, (-8, 20, 0)), (0.44, (18, -12, 0), "out"), (0.56, (20, -12, 0)), (L, G["body"])),
        "arm_l": K3((0, G["arm_l"]), (0.32, (40, -35, -8)), (0.44, (25, -10, -8)), (L, G["arm_l"])),
        "fore_l": K3((0, G["fore_l"]), (L, G["fore_l"])),
        "leg_l": K3((0, G["leg_l"]), (0.44, (28, 0, 0), "out"), (L, G["leg_l"])),
        "shin_l": K3((0, G["shin_l"]), (0.44, (-30, 0, 0), "out"), (L, G["shin_l"])),
        "root": {"position": K((0, Z), (0.44, (0, -1, -1), "out"), (L, Z))},
    }
    arm_weapons(atk, {"axe": (vkeys([(0, V(-0.15, 1, 0.3)), (0.32, V(0, 0.35, 1)), (0.44, V(0, -0.35, -1)),
                                     (0.56, V(0, -1, -0.35)), (L, V(-0.15, 1, 0.3))]), edge_lead()),
                      "shield": (const_dir(V(0.15, 0, -1)), up_const(UP))})
    A["attack"] = (L, "once", atk)
    blk = {"arm_l": K3((0, G["arm_l"]), (0.12, (60, -30, -6), "out"), (0.5, (60, -30, -6)), (0.8, G["arm_l"])),
           "fore_l": K3((0, G["fore_l"]), (0.12, (45, 0, 0), "out"), (0.5, (45, 0, 0)), (0.8, G["fore_l"])),
           "body": K3((0, G["body"]), (0.12, (10, 18, 0)), (0.5, (10, 18, 0)), (0.8, G["body"])),
           "arm_r": K3((0, G["arm_r"]), (0.8, G["arm_r"])), "fore_r": K3((0, G["fore_r"]), (0.8, G["fore_r"])),
           "root": {"position": K((0, Z), (0.12, (0, -1, 0)), (0.5, (0, -1, 0)), (0.8, Z))}}
    arm_weapons(blk, guard)
    A["block"] = (0.8, "once", blk)
    ch = {k: v for k, v in blk.items()}
    ch["leg_l"] = K3((0, G["leg_l"]), (0.2, (40, 0, 0)), (0.6, (30, 0, 0)), (0.9, G["leg_l"]))
    ch["leg_r"] = K3((0, G["leg_r"]), (0.2, (-30, 0, 0)), (0.6, (-25, 0, 0)), (0.9, G["leg_r"]))
    ch["body"] = K3((0, G["body"]), (0.2, (24, 12, 0)), (0.6, (20, 12, 0)), (0.9, G["body"]))
    arm_weapons(ch, guard)
    A["charge"] = (0.9, "once", ch)
    checks = [("удар сокирою", atk, "axe", 0.44, FWD), ("сокира в стійці", A["idle"][2], "axe", 0, UP), ("щит у блоці", blk, "shield", 0.3, FWD)]
    return "fallen_huscarl", A, checks


# ------------------------------------------------------------------ 2. Тінь Лучниці: лук у лівій
def archer():
    G = {"arm_l": (25, -5, -6), "fore_l": (20, 0, 0), "arm_r": (10, 0, 8), "fore_r": (25, 0, 0),
         "body": (2, 0, 0), "head": (-2, 0, 0), "leg_l": (8, 0, -3), "leg_r": (-8, 0, 3), "shin_l": (-8, 0, 0)}
    A = base(G)
    low = {"bow": (const_dir(V(0.2, -0.75, -0.65)), up_const(V(0.3, 0.6, -0.7)))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], low)
    aim_pose = {"arm_l": (90, 18, 0), "fore_l": (0, 0, 0), "arm_r": (95, -55, 0), "fore_r": (0, 105, 0),
                "body": (0, -30, 0), "head": (0, 28, 0)}

    def draw(L, rel):
        out = {}
        for b in set(G) | set(aim_pose):
            a0 = G.get(b, Z)
            out[b] = K3((0, a0), (0.3, aim_pose.get(b, a0)), (rel, aim_pose.get(b, a0)), (L, a0))
        out["fore_r"] = K3((0, G["fore_r"]), (0.3, aim_pose["fore_r"]), (rel - 0.05, (0, 110, 0)), (rel + 0.05, (0, 80, 0), "out"), (L, G["fore_r"]))
        arm_weapons(out, {"bow": (vkeys([(0, V(0.2, -0.75, -0.65)), (0.3, FWD), (rel + 0.1, FWD), (L, V(0.2, -0.75, -0.65))]),
                                  lambda d: np.array([0.0, 1.0, 0.0]) if d[2] < -0.9 else np.array([0.3, 0.6, -0.7]))})
        return out
    A["attack"] = (1.0, "once", draw(1.0, 0.6))
    A["shoot"] = (1.0, "once", draw(1.0, 0.55))
    dash = {"root": {"position": K((0, Z), (0.15, (0, 1.5, 3), "out"), (0.5, Z))},
            "body": K3((0, G["body"]), (0.15, (-25, 0, 0), "out"), (0.5, G["body"])),
            "leg_l": K3((0, G["leg_l"]), (0.15, (45, 0, 0)), (0.5, G["leg_l"])),
            "leg_r": K3((0, G["leg_r"]), (0.15, (-35, 0, 0)), (0.5, G["leg_r"])),
            "shin_l": K3((0, G["shin_l"]), (0.15, (-60, 0, 0)), (0.5, G["shin_l"])),
            "arm_l": K3((0, G["arm_l"]), (0.5, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (0.5, G["fore_l"]))}
    arm_weapons(dash, low)
    A["dash"] = (0.5, "once", dash)
    checks = [("стріла в цілі", A["shoot"][2], "bow", 0.5, FWD)]
    return "shadow_archer", A, checks


# ------------------------------------------------------------------ 3. Берсерк: дві сокири
def berserk():
    G = {"arm_r": (25, 0, 16), "fore_r": (75, 0, 0), "arm_l": (25, 0, -16), "fore_l": (75, 0, 0),
         "body": (12, 0, 0), "head": (-12, 0, 0), "leg_l": (20, 0, 0), "shin_l": (-24, 0, 0), "leg_r": (-10, 0, 0), "shin_r": (-14, 0, 0)}
    A = base(G)
    up_r, up_l = V(-0.35, 1, 0.15), V(0.35, 1, 0.15)
    guard = {"axe_r": (const_dir(up_r), edge_lead()), "axe_l": (const_dir(up_l), edge_lead())}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], guard)
    L = 1.0
    atk = {
        "arm_r": K3((0, G["arm_r"]), (0.25, (165, 0, 15), "in"), (0.36, (70, 0, 6), "out"), (0.5, (40, 0, 6)), (L, G["arm_r"])),
        "fore_r": K3((0, G["fore_r"]), (0.25, (40, 0, 0)), (0.36, (10, 0, 0), "out"), (L, G["fore_r"])),
        "arm_l": K3((0, G["arm_l"]), (0.36, (40, 0, -16)), (0.55, (165, 0, -15), "in"), (0.66, (70, 0, -6), "out"), (L, G["arm_l"])),
        "fore_l": K3((0, G["fore_l"]), (0.55, (40, 0, 0)), (0.66, (10, 0, 0), "out"), (L, G["fore_l"])),
        "body": K3((0, G["body"]), (0.25, (0, 18, 0)), (0.36, (22, -14, 0), "out"), (0.55, (6, -16, 0)), (0.66, (22, 14, 0), "out"), (L, G["body"])),
        "root": {"position": K((0, Z), (0.36, (0, -1, -1), "out"), (0.66, (0, -1, -2), "out"), (L, Z))},
    }
    arm_weapons(atk, {"axe_r": (vkeys([(0, up_r), (0.25, V(0, 0.35, 1)), (0.36, V(0, -0.35, -1)), (0.5, V(0, -1, -0.3)), (L, up_r)]), edge_lead()),
                      "axe_l": (vkeys([(0, up_l), (0.36, up_l), (0.55, V(0, 0.35, 1)), (0.66, V(0, -0.35, -1)), (0.8, V(0, -1, -0.3)), (L, up_l)]), edge_lead())})
    A["attack"] = (L, "once", atk)
    leap = {"root": {"position": K((0, Z), (0.2, (0, -2, 0)), (0.55, (0, 9, 0), "out"), (0.9, (0, 0, 0), "in"), (1.1, (0, -1.5, 0)), (1.5, Z))},
            "leg_l": K3((0, G["leg_l"]), (0.2, (45, 0, 0)), (0.55, (60, 0, 0)), (0.9, (20, 0, 0)), (1.1, (45, 0, 0)), (1.5, G["leg_l"])),
            "leg_r": K3((0, G["leg_r"]), (0.2, (40, 0, 0)), (0.55, (-20, 0, 0)), (0.9, (10, 0, 0)), (1.1, (40, 0, 0)), (1.5, G["leg_r"])),
            "shin_l": K3((0, G["shin_l"]), (0.2, (-80, 0, 0)), (0.55, (-90, 0, 0)), (0.9, (-20, 0, 0)), (1.1, (-80, 0, 0)), (1.5, G["shin_l"])),
            "shin_r": K3((0, G["shin_r"]), (0.2, (-80, 0, 0)), (0.55, (-40, 0, 0)), (0.9, (-20, 0, 0)), (1.1, (-80, 0, 0)), (1.5, G["shin_r"])),
            "arm_r": K3((0, G["arm_r"]), (0.55, (170, 0, 18)), (0.95, (60, 0, 8), "out"), (1.5, G["arm_r"])),
            "arm_l": K3((0, G["arm_l"]), (0.55, (170, 0, -18)), (0.95, (60, 0, -8), "out"), (1.5, G["arm_l"])),
            "fore_r": K3((0, G["fore_r"]), (0.55, (30, 0, 0)), (0.95, (10, 0, 0)), (1.5, G["fore_r"])),
            "fore_l": K3((0, G["fore_l"]), (0.55, (30, 0, 0)), (0.95, (10, 0, 0)), (1.5, G["fore_l"])),
            "body": K3((0, G["body"]), (0.2, (30, 0, 0)), (0.55, (-15, 0, 0)), (0.95, (35, 0, 0), "out"), (1.5, G["body"]))}
    arm_weapons(leap, {"axe_r": (vkeys([(0, up_r), (0.55, V(0, 0.4, 1)), (0.95, V(0, -0.5, -1)), (1.5, up_r)]), edge_lead()),
                       "axe_l": (vkeys([(0, up_l), (0.55, V(0, 0.4, 1)), (0.95, V(0, -0.5, -1)), (1.5, up_l)]), edge_lead())})
    A["leap"] = (1.5, "once", leap)
    rage = {"arm_r": K3((0, G["arm_r"]), (0.4, (30, 0, 75)), (1.2, (30, 0, 75)), (1.6, G["arm_r"])),
            "arm_l": K3((0, G["arm_l"]), (0.4, (30, 0, -75)), (1.2, (30, 0, -75)), (1.6, G["arm_l"])),
            "fore_r": K3((0, G["fore_r"]), (0.4, (60, 0, 0)), (1.2, (60, 0, 0)), (1.6, G["fore_r"])),
            "fore_l": K3((0, G["fore_l"]), (0.4, (60, 0, 0)), (1.2, (60, 0, 0)), (1.6, G["fore_l"])),
            "body": K3((0, G["body"]), (0.4, (-18, 0, 0)), (1.2, (-18, 0, 0)), (1.6, G["body"])),
            "head": K3((0, G["head"]), (0.4, (35, 0, 0)), (0.6, (30, 6, 0)), (0.8, (35, -6, 0)), (1.2, (35, 0, 0)), (1.6, G["head"]))}
    arm_weapons(rage, {"axe_r": (const_dir(V(-0.5, 1, 0)), edge_lead()), "axe_l": (const_dir(V(0.5, 1, 0)), edge_lead())})
    A["rage"] = (1.6, "once", rage)
    checks = [("права сокира б'є", atk, "axe_r", 0.36, FWD), ("ліва сокира б'є", atk, "axe_l", 0.66, FWD),
              ("сокири в стрибку", leap, "axe_r", 0.95, V(0, -0.5, -1))]
    return "berserker", A, checks


# ------------------------------------------------------------------ 4. Відступниця: спис у правій, щит у лівій
def renegade():
    G = {"arm_r": (10, 0, 12), "fore_r": (70, 0, 0), "arm_l": (30, -25, -8), "fore_l": (70, 0, 0),
         "body": (3, 0, 0), "head": (-3, 0, 0), "leg_l": (10, 0, 0), "shin_l": (-10, 0, 0), "leg_r": (-6, 0, 0)}
    A = base(G)
    sp_guard = V(0, 0.45, -1)
    guard = {"spear": (const_dir(sp_guard), up_const(UP)), "shield": (const_dir(V(0.15, 0, -1)), up_const(UP))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], guard)
    L = 0.8
    th = {"arm_r": K3((0, G["arm_r"]), (0.25, (-20, 0, 16), "in"), (0.35, (82, 0, 2), "out"), (0.5, (82, 0, 2)), (L, G["arm_r"])),
          "fore_r": K3((0, G["fore_r"]), (0.25, (95, 0, 0)), (0.35, (6, 0, 0), "out"), (0.5, (6, 0, 0)), (L, G["fore_r"])),
          "body": K3((0, G["body"]), (0.25, (-4, 22, 0)), (0.35, (14, -18, 0), "out"), (L, G["body"])),
          "leg_l": K3((0, G["leg_l"]), (0.35, (32, 0, 0), "out"), (L, G["leg_l"])),
          "shin_l": K3((0, G["shin_l"]), (0.35, (-32, 0, 0), "out"), (L, G["shin_l"])),
          "arm_l": K3((0, G["arm_l"]), (L, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (L, G["fore_l"])),
          "root": {"position": K((0, Z), (0.35, (0, -1, -2), "out"), (L, Z))}}
    arm_weapons(th, {"spear": (vkeys([(0, sp_guard), (0.25, V(0, 0.08, -1)), (0.35, V(0, -0.06, -1)), (0.5, V(0, -0.06, -1)), (L, sp_guard)]), up_const(UP)),
                     "shield": (const_dir(V(0.15, 0, -1)), up_const(UP))})
    A["attack"] = (L, "once", th)
    blk = {"arm_l": K3((0, G["arm_l"]), (0.12, (60, -30, -6), "out"), (0.5, (60, -30, -6)), (0.8, G["arm_l"])),
           "fore_l": K3((0, G["fore_l"]), (0.12, (45, 0, 0), "out"), (0.5, (45, 0, 0)), (0.8, G["fore_l"])),
           "body": K3((0, G["body"]), (0.12, (8, 15, 0)), (0.5, (8, 15, 0)), (0.8, G["body"])),
           "arm_r": K3((0, G["arm_r"]), (0.8, G["arm_r"])), "fore_r": K3((0, G["fore_r"]), (0.8, G["fore_r"]))}
    arm_weapons(blk, guard)
    A["block"] = (0.8, "once", blk)
    bash = {"arm_l": K3((0, G["arm_l"]), (0.2, (25, 30, -25), "in"), (0.3, (80, -30, -6), "out"), (0.8, G["arm_l"])),
            "fore_l": K3((0, G["fore_l"]), (0.2, (70, 0, 0)), (0.3, (20, 0, 0), "out"), (0.8, G["fore_l"])),
            "body": K3((0, G["body"]), (0.2, (0, -25, 0)), (0.3, (15, 25, 0), "out"), (0.8, G["body"])),
            "arm_r": K3((0, G["arm_r"]), (0.8, G["arm_r"])), "fore_r": K3((0, G["fore_r"]), (0.8, G["fore_r"])),
            "root": {"position": K((0, Z), (0.3, (0, -0.8, -2), "out"), (0.8, Z))}}
    arm_weapons(bash, {"spear": (const_dir(sp_guard), up_const(UP)),
                       "shield": (vkeys([(0, V(0.15, 0, -1)), (0.2, V(0.7, 0, -0.7)), (0.3, FWD), (0.8, V(0.15, 0, -1))]), up_const(UP))})
    A["bash"] = (0.8, "once", bash)
    checks = [("вістря списа в ударі", th, "spear", 0.35, FWD), ("спис у стійці", A["idle"][2], "spear", 0, sp_guard),
              ("щит у блоці", blk, "shield", 0.3, FWD)]
    return "renegade_maiden", A, checks


# ------------------------------------------------------------------ 5. Скальд-мрець: ліра в лівій
def skald():
    G = {"arm_l": (40, 30, 0), "fore_l": (55, 0, 0), "arm_r": (35, -30, 8), "fore_r": (45, 0, 0),
         "head": (-10, 0, 0), "body": (6, 0, 0)}
    A = base(G)
    ly = {"lyre": (const_dir(V(-0.2, 0.25, -1)), up_const(V(0, 1, 0.25)))}
    for n in ("idle", "walk", "arrive"):
        arm_weapons(A[n][2], ly)
    song = {"fore_r": {"rotation": add(hold(G["fore_r"]), wave(12, 0.25, axis=0))},
            "arm_r": {"rotation": add(hold(G["arm_r"]), wave(6, 0.5, axis=1))},
            "head": K3((0, G["head"]), (0.4, (20, 0, 8)), (1.0, (22, 0, -8)), (1.6, (20, 0, 8)), (2.0, G["head"])),
            "body": K3((0, G["body"]), (0.4, (-8, 0, 0)), (1.6, (-8, 0, 0)), (2.0, G["body"])),
            "arm_l": K3((0, G["arm_l"]), (2.0, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (2.0, G["fore_l"]))}
    arm_weapons(song, ly)
    A["song"] = (2.0, "once", song)
    hitL = {"arm_r": K3((0, G["arm_r"]), (0.25, (120, 0, -20), "in"), (0.38, (30, 0, 0), "out"), (0.8, G["arm_r"])),
            "fore_r": K3((0, G["fore_r"]), (0.25, (20, 0, 0)), (0.38, (10, 0, 0)), (0.8, G["fore_r"])),
            "body": K3((0, G["body"]), (0.25, (0, 15, 0)), (0.38, (14, -12, 0), "out"), (0.8, G["body"])),
            "arm_l": K3((0, G["arm_l"]), (0.8, G["arm_l"])), "fore_l": K3((0, G["fore_l"]), (0.8, G["fore_l"]))}
    arm_weapons(hitL, ly)
    A["attack"] = (0.8, "once", hitL)
    checks = [("ліра лицем уперед", A["idle"][2], "lyre", 0, V(-0.2, 0.25, -1))]
    return "dead_skald", A, checks


ALL = (huskarl, archer, berserk, renegade, skald)


def verify():
    bad = 0
    for fn in ALL:
        name, A, checks = fn()
        print(name)
        for title, bones, w, t, want in checks:
            chain = SPECS[w][0] + [w]
            ok, _ = check("  " + title, bones, chain, SPECS[w][1], t, want, 0.9)
            bad += 0 if ok else 1
            grip_report(name, bones, w, t)
    return bad


if __name__ == "__main__":
    if sys.argv[1] == "--check":
        sys.exit(1 if verify() else 0)
    d = sys.argv[1]
    if verify():
        sys.exit("є помилки в напрямку зброї - нічого не записано")
    for fn in ALL:
        name, A, _ = fn()
        p = os.path.join(d, name + ".bbmodel")
        bb = json.load(open(p, encoding="utf-8"))
        write_animations(bb, A)
        json.dump(bb, open(p, "w", encoding="utf-8"), ensure_ascii=False)
        print(name, [a["name"] for a in bb["animations"]])
