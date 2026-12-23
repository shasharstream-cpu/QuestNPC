"""Анімації Претендентів Танцю Валькірій (animkit). Кістки спільні: root, leg/shin, body, head, arm/fore + зброя.
python3 contender_anims.py <тека з .bbmodel>  - дописує анімації в кожен із п'яти файлів на місці.
Знаки «людські»: +X - кінцівка вперед/вгору, мінус на гомілці - коліно гнеться назад."""
import sys, json, math, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from animkit import *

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
    for b, v in guard.items():
        if b not in idle:
            idle[b] = {"rotation": add(hold(v), lag(wave(2, L, axis=2), 0.3, L))}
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
    for b, v in guard.items():
        if b not in walk:
            walk[b] = {"rotation": add(hold(v), lag(wave(4, W, axis=0), 0.15, W))}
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


def swing(arm, fore, weapon, guard, up, down, t_up=0.3, t_hit=0.42, length=0.9, body=(14, -18, 0), extra=None):
    """Удар зверху вниз: замах (up), удар (down), повернення до стійки."""
    g = lambda b: guard.get(b, Z)
    a = {
        arm: {"rotation": K((0, g(arm)), (t_up, up[0], "in"), (t_hit, down[0], "out"), (length, g(arm)))},
        fore: {"rotation": K((0, g(fore)), (t_up, up[1]), (t_hit, down[1], "out"), (length, g(fore)))},
        "body": {"rotation": K((0, g("body")), (t_up, (g("body")[0] - 6, -body[1], 0)), (t_hit, (g("body")[0] + body[0], body[1], 0), "out"), (length, g("body")))},
        "root": {"position": K((0, Z), (t_hit, (0, -0.8, 0), "out"), (length, Z))},
    }
    if weapon:
        a[weapon] = {"rotation": K((0, g(weapon)), (t_up, up[2]), (t_hit, down[2], "out"), (length, g(weapon)))}
    if extra:
        a.update(extra)
    return a


# ------------------------------------------------------------------ 1. Полеглий Хускарл: сокира в правій, щит у лівій
def huskarl():
    G = {"arm_r": (20, 0, 8), "fore_r": (45, 0, 0), "axe": (-45, 0, 0), "arm_l": (25, -10, -6), "fore_l": (55, 0, 0),
         "shield": (-75, 0, 0), "body": (4, 0, 0), "head": (-4, 0, 0), "leg_l": (10, 0, 0), "shin_l": (-12, 0, 0), "leg_r": (-6, 0, 0)}
    A = base(G)
    A["attack"] = (0.9, "once", swing("arm_r", "fore_r", "axe", G, ((150, 0, 20), (30, 0, 0), (-10, 0, 0)), ((30, 0, 0), (20, 0, 0), (-60, 0, 0))))
    blk = {"arm_l": {"rotation": K((0, G["arm_l"]), (0.12, (55, -25, -10), "out"), (0.5, (55, -25, -10)), (0.8, G["arm_l"]))},
           "fore_l": {"rotation": K((0, G["fore_l"]), (0.12, (35, 0, 0), "out"), (0.5, (35, 0, 0)), (0.8, G["fore_l"]))},
           "shield": {"rotation": K((0, G["shield"]), (0.12, (-88, 0, 0), "out"), (0.5, (-88, 0, 0)), (0.8, G["shield"]))},
           "body": {"rotation": K((0, G["body"]), (0.12, (10, 18, 0)), (0.5, (10, 18, 0)), (0.8, G["body"]))},
           "root": {"position": K((0, Z), (0.12, (0, -1, 0)), (0.5, (0, -1, 0)), (0.8, Z))}}
    A["block"] = (0.8, "once", blk)
    ch = dict(blk)
    ch["leg_l"] = {"rotation": K((0, G["leg_l"]), (0.2, (40, 0, 0)), (0.6, (30, 0, 0)), (0.9, G["leg_l"]))}
    ch["leg_r"] = {"rotation": K((0, G["leg_r"]), (0.2, (-30, 0, 0)), (0.6, (-25, 0, 0)), (0.9, G["leg_r"]))}
    ch["body"] = {"rotation": K((0, G["body"]), (0.2, (24, 12, 0)), (0.6, (20, 12, 0)), (0.9, G["body"]))}
    A["charge"] = (0.9, "once", ch)
    return "fallen_huscarl", A


# ------------------------------------------------------------------ 2. Тінь Лучниці: лук у лівій
def archer():
    G = {"arm_l": (35, -10, 0), "fore_l": (25, 0, 0), "bow": (-55, 0, -10), "arm_r": (10, 0, -6), "fore_r": (20, 0, 0),
         "body": (2, 0, 0), "head": (-2, 0, 0), "leg_l": (8, 0, -3), "leg_r": (-8, 0, 3), "shin_l": (-8, 0, 0)}
    A = base(G)
    aim = {"arm_l": (90, -10, 0), "fore_l": (0, 0, 0), "bow": (-90, 0, 0), "arm_r": (90, 0, 0), "fore_r": (0, 0, 0),
           "body": (0, -28, 0), "head": (0, 26, 0)}
    def draw(L, hold_t):
        out = {}
        for b in set(G) | set(aim):
            out[b] = {"rotation": K((0, G.get(b, Z)), (0.3, aim.get(b, G.get(b, Z))), (hold_t, aim.get(b, G.get(b, Z))), (L, G.get(b, Z)))}
        out["fore_r"] = {"rotation": K((0, G["fore_r"]), (0.3, (0, 0, 0)), (hold_t - 0.05, (10, 0, 0)), (hold_t + 0.05, (-15, 0, 0), "out"), (L, G["fore_r"]))}
        return out
    A["attack"] = (1.0, "once", draw(1.0, 0.6))
    A["shoot"] = (1.0, "once", draw(1.0, 0.55))
    dash = {"root": {"position": K((0, Z), (0.15, (0, 1.5, 3), "out"), (0.5, Z))},
            "body": {"rotation": K((0, G["body"]), (0.15, (-25, 0, 0), "out"), (0.5, G["body"]))},
            "leg_l": {"rotation": K((0, G["leg_l"]), (0.15, (45, 0, 0)), (0.5, G["leg_l"]))},
            "leg_r": {"rotation": K((0, G["leg_r"]), (0.15, (-35, 0, 0)), (0.5, G["leg_r"]))},
            "shin_l": {"rotation": K((0, G["shin_l"]), (0.15, (-60, 0, 0)), (0.5, G["shin_l"]))}}
    A["dash"] = (0.5, "once", dash)
    return "shadow_archer", A


# ------------------------------------------------------------------ 3. Берсерк: дві сокири
def berserk():
    G = {"arm_r": (30, 0, 18), "fore_r": (50, 0, 0), "axe_r": (-40, 0, 0), "arm_l": (30, 0, -18), "fore_l": (50, 0, 0),
         "axe_l": (-40, 0, 0), "body": (12, 0, 0), "head": (-12, 0, 0), "leg_l": (20, 0, 0), "shin_l": (-24, 0, 0),
         "leg_r": (-10, 0, 0), "shin_r": (-14, 0, 0)}
    A = base(G)
    ex = {"arm_l": {"rotation": K((0, G["arm_l"]), (0.45, (140, 0, -20), "in"), (0.58, (20, 0, -10), "out"), (1.0, G["arm_l"]))},
          "fore_l": {"rotation": K((0, G["fore_l"]), (0.45, (30, 0, 0)), (0.58, (20, 0, 0)), (1.0, G["fore_l"]))},
          "axe_l": {"rotation": K((0, G["axe_l"]), (0.45, (-10, 0, 0)), (0.58, (-70, 0, 0), "out"), (1.0, G["axe_l"]))}}
    A["attack"] = (1.0, "once", swing("arm_r", "fore_r", "axe_r", G, ((150, 0, 25), (30, 0, 0), (-10, 0, 0)), ((25, 0, 10), (20, 0, 0), (-70, 0, 0)),
                                     t_up=0.25, t_hit=0.36, length=1.0, extra=ex))
    leap = {"root": {"position": K((0, Z), (0.2, (0, -2, 0)), (0.55, (0, 9, 0), "out"), (0.9, (0, 0, 0), "in"), (1.1, (0, -1.5, 0)), (1.5, Z))},
            "leg_l": {"rotation": K((0, G["leg_l"]), (0.2, (45, 0, 0)), (0.55, (60, 0, 0)), (0.9, (20, 0, 0)), (1.1, (45, 0, 0)), (1.5, G["leg_l"]))},
            "leg_r": {"rotation": K((0, G["leg_r"]), (0.2, (40, 0, 0)), (0.55, (-20, 0, 0)), (0.9, (10, 0, 0)), (1.1, (40, 0, 0)), (1.5, G["leg_r"]))},
            "shin_l": {"rotation": K((0, G["shin_l"]), (0.2, (-80, 0, 0)), (0.55, (-90, 0, 0)), (0.9, (-20, 0, 0)), (1.1, (-80, 0, 0)), (1.5, G["shin_l"]))},
            "shin_r": {"rotation": K((0, G["shin_r"]), (0.2, (-80, 0, 0)), (0.55, (-40, 0, 0)), (0.9, (-20, 0, 0)), (1.1, (-80, 0, 0)), (1.5, G["shin_r"]))},
            "arm_r": {"rotation": K((0, G["arm_r"]), (0.55, (170, 0, 20)), (0.95, (30, 0, 10), "out"), (1.5, G["arm_r"]))},
            "arm_l": {"rotation": K((0, G["arm_l"]), (0.55, (170, 0, -20)), (0.95, (30, 0, -10), "out"), (1.5, G["arm_l"]))},
            "body": {"rotation": K((0, G["body"]), (0.2, (30, 0, 0)), (0.55, (-15, 0, 0)), (0.95, (35, 0, 0), "out"), (1.5, G["body"]))}}
    A["leap"] = (1.5, "once", leap)
    rage = {"arm_r": {"rotation": K((0, G["arm_r"]), (0.4, (10, 0, 70)), (1.2, (10, 0, 70)), (1.6, G["arm_r"]))},
            "arm_l": {"rotation": K((0, G["arm_l"]), (0.4, (10, 0, -70)), (1.2, (10, 0, -70)), (1.6, G["arm_l"]))},
            "body": {"rotation": K((0, G["body"]), (0.4, (-18, 0, 0)), (1.2, (-18, 0, 0)), (1.6, G["body"]))},
            "head": {"rotation": K((0, G["head"]), (0.4, (35, 0, 0)), (0.6, (30, 6, 0)), (0.8, (35, -6, 0)), (1.2, (35, 0, 0)), (1.6, G["head"]))}}
    A["rage"] = (1.6, "once", rage)
    return "berserker", A


# ------------------------------------------------------------------ 4. Відступниця: спис у правій, щит у лівій
def renegade():
    G = {"arm_r": (25, 0, 8), "fore_r": (40, 0, 0), "spear": (10, 0, 0), "arm_l": (25, -10, -8), "fore_l": (50, 0, 0),
         "shield": (-70, 0, 0), "body": (3, 0, 0), "head": (-3, 0, 0), "leg_l": (10, 0, 0), "shin_l": (-10, 0, 0), "leg_r": (-6, 0, 0)}
    A = base(G)
    thrust = {"arm_r": {"rotation": K((0, G["arm_r"]), (0.25, (50, 0, 20), "in"), (0.35, (85, 0, 4), "out"), (0.8, G["arm_r"]))},
              "fore_r": {"rotation": K((0, G["fore_r"]), (0.25, (70, 0, 0)), (0.35, (5, 0, 0), "out"), (0.8, G["fore_r"]))},
              "spear": {"rotation": K((0, G["spear"]), (0.25, (-30, 0, 0)), (0.35, (0, 0, 0), "out"), (0.8, G["spear"]))},
              "body": {"rotation": K((0, G["body"]), (0.25, (-4, 20, 0)), (0.35, (14, -15, 0), "out"), (0.8, G["body"]))},
              "leg_l": {"rotation": K((0, G["leg_l"]), (0.35, (30, 0, 0), "out"), (0.8, G["leg_l"]))},
              "shin_l": {"rotation": K((0, G["shin_l"]), (0.35, (-30, 0, 0), "out"), (0.8, G["shin_l"]))},
              "root": {"position": K((0, Z), (0.35, (0, -1, -2), "out"), (0.8, Z))}}
    A["attack"] = (0.8, "once", thrust)
    blk = {"arm_l": {"rotation": K((0, G["arm_l"]), (0.12, (55, -25, -10), "out"), (0.5, (55, -25, -10)), (0.8, G["arm_l"]))},
           "fore_l": {"rotation": K((0, G["fore_l"]), (0.12, (35, 0, 0), "out"), (0.5, (35, 0, 0)), (0.8, G["fore_l"]))},
           "shield": {"rotation": K((0, G["shield"]), (0.12, (-88, 0, 0), "out"), (0.5, (-88, 0, 0)), (0.8, G["shield"]))},
           "body": {"rotation": K((0, G["body"]), (0.12, (8, 15, 0)), (0.5, (8, 15, 0)), (0.8, G["body"]))}}
    A["block"] = (0.8, "once", blk)
    bash = {"arm_l": {"rotation": K((0, G["arm_l"]), (0.2, (20, 30, -20), "in"), (0.3, (80, -30, -10), "out"), (0.8, G["arm_l"]))},
            "fore_l": {"rotation": K((0, G["fore_l"]), (0.2, (60, 0, 0)), (0.3, (10, 0, 0), "out"), (0.8, G["fore_l"]))},
            "shield": {"rotation": K((0, G["shield"]), (0.2, (-80, 0, 0)), (0.3, (-90, 0, 0)), (0.8, G["shield"]))},
            "body": {"rotation": K((0, G["body"]), (0.2, (0, -25, 0)), (0.3, (15, 25, 0), "out"), (0.8, G["body"]))},
            "root": {"position": K((0, Z), (0.3, (0, -0.8, -2), "out"), (0.8, Z))}}
    A["bash"] = (0.8, "once", bash)
    return "renegade_maiden", A


# ------------------------------------------------------------------ 5. Скальд-мрець: ліра в лівій
def skald():
    G = {"arm_l": (40, 30, 0), "fore_l": (40, 0, 0), "lyre": (-40, 0, 0), "arm_r": (35, -30, 8), "fore_r": (35, 0, 0),
         "head": (-10, 0, 0), "body": (6, 0, 0)}
    A = base(G)
    # грає: права рука щипає струни, голова похитується
    L = 2.0
    song = {"fore_r": {"rotation": add(hold(G["fore_r"]), wave(12, 0.25, axis=0))},
            "arm_r": {"rotation": add(hold(G["arm_r"]), wave(6, 0.5, axis=1))},
            "head": {"rotation": K((0, G["head"]), (0.4, (20, 0, 8)), (1.0, (22, 0, -8)), (1.6, (20, 0, 8)), (2.0, G["head"]))},
            "body": {"rotation": K((0, G["body"]), (0.4, (-8, 0, 0)), (1.6, (-8, 0, 0)), (2.0, G["body"]))},
            "lyre": {"rotation": add(hold(G["lyre"]), wave(5, 1.0, axis=2))}}
    A["song"] = (L, "once", song)
    hitL = {"arm_r": {"rotation": K((0, G["arm_r"]), (0.25, (120, 0, -20), "in"), (0.38, (30, 0, 0), "out"), (0.8, G["arm_r"]))},
            "fore_r": {"rotation": K((0, G["fore_r"]), (0.25, (20, 0, 0)), (0.38, (10, 0, 0)), (0.8, G["fore_r"]))},
            "body": {"rotation": K((0, G["body"]), (0.25, (0, 15, 0)), (0.38, (14, -12, 0), "out"), (0.8, G["body"]))}}
    A["attack"] = (0.8, "once", hitL)
    return "dead_skald", A


ALL = (huskarl, archer, berserk, renegade, skald)

if __name__ == "__main__":
    d = sys.argv[1]
    for fn in ALL:
        name, A = fn()
        p = os.path.join(d, name + ".bbmodel")
        bb = json.load(open(p, encoding="utf-8"))
        write_animations(bb, A)
        json.dump(bb, open(p, "w", encoding="utf-8"), ensure_ascii=False)
        print(name, [a["name"] for a in bb["animations"]])
