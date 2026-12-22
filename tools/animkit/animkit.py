"""animkit - інструмент для анімацій мобів BetterModel / GeyserModelEngine.

Навіщо. Blockbench, BetterModel і Bedrock рахують поворот в анімаціях по X і Y з протилежним знаком,
ніж звичайна математика (і ніж поза спокою в тій самій моделі). Якщо про це забути, коліна і лікті гнуться
навпаки. Тут усе пишеться «по-людськи», а знаки виправляються при записі:
  +X  - кінцівка йде вперед (у бік обличчя моделі, -Z); коліно гнеться назад = мінус X на гомілці;
  +Y  - поворот проти годинникової, якщо дивитися згори;  +Z - нахил у бік -X.
Позиція - у пікселях моделі, +Y вгору.

Принципи (ті самі, що у Fresh Animations, але без їхніх файлів - лише ідеї):
  1. Криві, а не прямі: кожен рух іде з повільним стартом і фінішем (ease), а ривок удару - швидко на початку.
  2. Запікання: криві семплуються 20 разів на секунду в лінійні ключі - однаково плавно і на Java, і на Bedrock,
     без сюрпризів від різних реалізацій catmullrom.
  3. Перекривання дій: корпус починає, рука запізнюється, меч ще трохи; коса й поли плаща - наздоганяють (lag).
  4. Підготовка -> удар -> проходження -> повернення: замах повільний, удар 0.1-0.15 с, перелёт за ціль, спокійний вихід.
  5. Вага: при ударі і приземленні тіло присідає, коліна гнуться, ноги лишаються на землі (crouch()).
  6. Жива поза: подих, легкий шум голови з кількох синусоїд різної частоти - модель ніколи не стоїть як манекен.

Використання: див. lady_anims.py. Перевірка: preview() малює кадри з ГОТОВОГО .bbmodel за правилами гри,
тобто що на прев'ю - те й у грі.
"""
import json, math, uuid, base64, io
import numpy as np
from PIL import Image

FPS = 20

# ---------------------------------------------------------------- криві
def ease(t):            # повільно-швидко-повільно
    t = min(1.0, max(0.0, t)); return 0.5 - 0.5 * math.cos(math.pi * t)
def ease_out(t):        # різкий старт, м'яке гальмування - для ударів
    t = min(1.0, max(0.0, t)); return 1 - (1 - t) ** 3
def ease_in(t):         # м'який старт, різкий кінець - для замаху перед ударом
    t = min(1.0, max(0.0, t)); return t ** 2.2
def lin(t):
    return min(1.0, max(0.0, t))
EASES = {"ease": ease, "out": ease_out, "in": ease_in, "lin": lin}

def keys(points):
    """points: [(час, значення[, тип_кривої_до_цієї_точки]), ...]; значення - число або (x, y, z).
    Повертає f(t) -> (x, y, z)."""
    pts = []
    for p in points:
        v = p[1] if isinstance(p[1], (tuple, list)) else (p[1], 0.0, 0.0)
        pts.append((p[0], tuple(float(a) for a in v), p[2] if len(p) > 2 else "ease"))
    def f(t):
        if t <= pts[0][0]: return pts[0][1]
        for (t0, v0, _), (t1, v1, e) in zip(pts, pts[1:]):
            if t0 <= t <= t1:
                k = EASES[e]((t - t0) / (t1 - t0) if t1 > t0 else 1)
                return tuple(a + (b - a) * k for a, b in zip(v0, v1))
        return pts[-1][1]
    return f

def lag(f, delay, length=None):
    """Те саме, що f, але із запізненням (коса, плащ, лоза). Для петлі - по колу."""
    def g(t):
        u = t - delay
        if length: u %= length
        return f(max(0.0, u))
    return g

def add(*fs):
    def g(t):
        out = [0.0, 0.0, 0.0]
        for f in fs:
            v = f(t)
            for i in range(3): out[i] += v[i]
        return tuple(out)
    return g

def const(x=0, y=0, z=0):
    return lambda t: (x, y, z)

def wave(amp, period, phase=0.0, axis=0, offset=0.0):
    """Синус уздовж осі: amp градусів, period секунд."""
    def g(t):
        v = [0.0, 0.0, 0.0]; v[axis] = offset + amp * math.sin(2 * math.pi * t / period + phase); return tuple(v)
    return g

def noise(amp, period, seed=0.0, axis=1):
    """«Живий» шум: дві синусоїди некратних частот - голова роздивляється, а не хитається метрономом."""
    def g(t):
        a = 2 * math.pi * t / period
        v = [0.0, 0.0, 0.0]; v[axis] = amp * (0.7 * math.sin(a + seed) + 0.3 * math.sin(a * 2.37 + seed * 1.7)); return tuple(v)
    return g

def crouch(angle, thigh, shin):
    """Присід, при якому стопа лишається під стегном: стегно +a, гомілка -2a, корпус опускається."""
    a = math.radians(angle)
    drop = thigh * (1 - math.cos(a)) + shin * (1 - math.cos(a))
    return angle, -2 * angle, -drop

# ---------------------------------------------------------------- запис у .bbmodel
def _kf(ch, t, v, interp="linear"):
    x, y, z = v
    if ch == "rotation":
        x, y = -x, -y          # правило Blockbench / BetterModel / Bedrock
    elif ch == "position":
        x = -x
    r = lambda a: str(round(a, 3))
    return {"channel": ch, "data_points": [{"x": r(x), "y": r(y), "z": r(z)}], "uuid": str(uuid.uuid4()),
            "time": round(t, 4), "color": -1, "interpolation": interp}

def bake(f, length, ch="rotation", tol=0.15):
    """Семплує криву 20 к/с, викидає ключі, які лінійна інтерполяція й так відтворить з точністю tol."""
    n = max(1, round(length * FPS))
    s = [(i / FPS if i < n else length, f(i / FPS if i < n else length)) for i in range(n + 1)]
    keep = [s[0]]
    for i in range(1, len(s) - 1):
        (ta, va), (tb, vb), (tc, vc) = keep[-1], s[i], s[i + 1]
        k = (tb - ta) / (tc - ta)
        if max(abs(va[j] + (vc[j] - va[j]) * k - vb[j]) for j in range(3)) > tol:
            keep.append(s[i])
    keep.append(s[-1])
    return [_kf(ch, t, v) for t, v in keep]

def write_animations(bb, anims):
    """anims: {назва: (довжина, "loop"/"once"/"hold", {кістка: {"rotation": f, "position": f}})}.
    Замінює однойменні анімації в bb (dict з .bbmodel)."""
    gid = {g["name"]: g["uuid"] for g in bb["groups"]} if "groups" in bb else _outliner_ids(bb)
    out = [a for a in bb.get("animations", []) if a["name"] not in anims]
    for name, (length, loop, bones) in anims.items():
        animators = {}
        for bone, chans in bones.items():
            if bone not in gid: raise KeyError(f"немає кістки {bone}")
            kfs = []
            for ch, f in chans.items():
                kfs += bake(f, length, ch)
            animators[gid[bone]] = {"name": bone, "type": "bone", "keyframes": kfs}
        out.append({"uuid": str(uuid.uuid4()), "name": name, "loop": loop, "override": False, "length": length,
                    "snapping": FPS, "selected": False, "anim_time_update": "", "blend_weight": "", "start_delay": "",
                    "loop_delay": "", "animators": animators})
    bb["animations"] = out
    return bb

def _outliner_ids(bb):
    ids = {}
    def walk(n):
        if isinstance(n, dict):
            ids[n["name"]] = n["uuid"]
            for c in n.get("children", []): walk(c)
    for n in bb["outliner"]: walk(n)
    return ids

# ---------------------------------------------------------------- прев'ю з готового файлу, за правилами гри
def _rotm(r):
    x, y, z = [math.radians(v) for v in r]
    Rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    Ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    Rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return Rz @ Ry @ Rx
SH = {"north": 0.8, "south": 0.8, "east": 0.65, "west": 0.65, "up": 1.0, "down": 0.5}
FACES = {"north": ([1, 1, 0], [0, 1, 0], [0, 0, 0], [1, 0, 0]), "south": ([0, 1, 1], [1, 1, 1], [1, 0, 1], [0, 0, 1]),
         "east": ([1, 1, 1], [1, 1, 0], [1, 0, 0], [1, 0, 1]), "west": ([0, 1, 0], [0, 1, 1], [0, 0, 1], [0, 0, 0]),
         "up": ([0, 1, 0], [1, 1, 0], [1, 1, 1], [0, 1, 1]), "down": ([0, 0, 1], [1, 0, 1], [1, 0, 0], [0, 0, 0])}

class Model:
    def __init__(self, path_or_bb):
        bb = json.load(open(path_or_bb, encoding="utf-8")) if isinstance(path_or_bb, str) else path_or_bb
        self.bb = bb
        src = bb["textures"][0]["source"].split(",", 1)[1]
        self.tex = np.asarray(Image.open(io.BytesIO(base64.b64decode(src))).convert("RGBA")).astype(float)
        self.tw, self.th = bb["resolution"]["width"], bb["resolution"]["height"]
        self.el = {e["uuid"]: e for e in bb["elements"]}
        self.groups, self.chain = {}, {}
        def walk(n, chain):
            if isinstance(n, dict):
                self.groups[n["uuid"]] = n
                for c in n.get("children", []): walk(c, chain + [n])
            else:
                self.chain[n] = chain
        for n in bb["outliner"]: walk(n, [])

    def pose_at(self, anim_name, t):
        """Зсуви кісток з анімації в момент t, уже в «людських» знаках (навпаки до запису)."""
        an = [a for a in self.bb["animations"] if a["name"] == anim_name][0]
        out = {}
        for gid, a in an["animators"].items():
            rot = _interp([k for k in a["keyframes"] if k["channel"] == "rotation"], t)
            pos = _interp([k for k in a["keyframes"] if k["channel"] == "position"], t)
            out[gid] = ((-rot[0], -rot[1], rot[2]), (-pos[0], pos[1], pos[2]))
        return out

    def render(self, pose=None, yaw=-35, pitch=-10, size=420, scale=8, center_y=16, bg=(60, 64, 84)):
        pose = pose or {}
        img = np.zeros((size, size, 3)); img[:] = bg
        zb = np.full((size, size), 1e9)
        V = _rotm((pitch, 0, 0)) @ _rotm((0, yaw, 0))
        for uid, e in self.el.items():
            if uid not in self.chain: continue
            f, to = np.array(e["from"], float), np.array(e["to"], float)
            for fn, corners in FACES.items():
                face = e["faces"].get(fn)
                if not face or face.get("texture") is None: continue
                pts = []
                for c in corners:
                    p = f + (to - f) * np.array(c)
                    p = _rotm(e.get("rotation", (0, 0, 0))) @ (p - e["origin"]) + e["origin"]
                    for g in reversed(self.chain[uid]):
                        o = np.array(g["origin"], float)
                        r, d = pose.get(g["uuid"], ((0, 0, 0), (0, 0, 0)))
                        rr = [g.get("rotation", [0, 0, 0])[i] + r[i] for i in range(3)]
                        p = _rotm(rr) @ (p - o) + o + np.array(d)
                    p = V @ (p - np.array([0, center_y, 0]))
                    pts.append(np.array([size / 2 + p[0] * scale, size * 0.5 - p[1] * scale, p[2]]))
                u0, v0, u1, v1 = face["uv"]
                k = self.tex.shape[1] / self.tw
                uvs = [(u0 * k, v0 * k), (u1 * k, v0 * k), (u1 * k, v1 * k), (u0 * k, v1 * k)]
                for tri in ((0, 1, 2), (0, 2, 3)):
                    A, B, C = [pts[i] for i in tri]
                    area = (B[0] - A[0]) * (C[1] - A[1]) - (B[1] - A[1]) * (C[0] - A[0])
                    if abs(area) < 1e-6: continue
                    x0, x1 = int(min(A[0], B[0], C[0])), int(max(A[0], B[0], C[0]))
                    y0, y1 = int(min(A[1], B[1], C[1])), int(max(A[1], B[1], C[1]))
                    X, Y = np.meshgrid(np.arange(max(0, x0), min(size, x1 + 2)), np.arange(max(0, y0), min(size, y1 + 2)))
                    if X.size == 0: continue
                    Px, Py = X + .5, Y + .5
                    w0 = ((B[0] - Px) * (C[1] - Py) - (B[1] - Py) * (C[0] - Px)) / area
                    w1 = ((C[0] - Px) * (A[1] - Py) - (C[1] - Py) * (A[0] - Px)) / area
                    w2 = 1 - w0 - w1
                    m = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
                    if not m.any(): continue
                    z = w0 * A[2] + w1 * B[2] + w2 * C[2]
                    ua, ub, uc = [uvs[i] for i in tri]
                    uu = w0 * ua[0] + w1 * ub[0] + w2 * uc[0]; vv = w0 * ua[1] + w1 * ub[1] + w2 * uc[1]
                    ui = np.clip(uu.astype(int), 0, self.tex.shape[1] - 1); vi = np.clip(vv.astype(int), 0, self.tex.shape[0] - 1)
                    col = self.tex[vi, ui]
                    m &= col[..., 3] > 20
                    m &= z < zb[Y, X]
                    zb[Y[m], X[m]] = z[m]
                    img[Y[m], X[m]] = col[..., :3][m] * SH[fn]
        return Image.fromarray(img.clip(0, 255).astype(np.uint8))

def _interp(ks, t):
    if not ks: return (0.0, 0.0, 0.0)
    ks = sorted(ks, key=lambda k: k["time"])
    val = lambda k: tuple(float(k["data_points"][0][c]) for c in "xyz")
    if t <= ks[0]["time"]: return val(ks[0])
    for a, b in zip(ks, ks[1:]):
        if a["time"] <= t <= b["time"]:
            f = (t - a["time"]) / (b["time"] - a["time"]) if b["time"] > a["time"] else 0
            va, vb = val(a), val(b)
            return tuple(x + (y - x) * f for x, y in zip(va, vb))
    return val(ks[-1])

def preview(model, anim, frames=8, gif=None, **kw):
    """Кадри анімації з файлу. Повертає смугу кадрів; gif= - ще й анімація 20 к/с."""
    an = [a for a in model.bb["animations"] if a["name"] == anim][0]
    L = float(an["length"])
    shots = [model.render(model.pose_at(anim, L * i / max(1, frames - 1)), **kw) for i in range(frames)]
    w, h = shots[0].size
    strip = Image.new("RGB", (w * frames, h))
    for i, s in enumerate(shots): strip.paste(s, (w * i, 0))
    if gif:
        n = max(2, round(L * FPS))
        fr = [model.render(model.pose_at(anim, L * i / n), **kw) for i in range(n + 1)]
        fr[0].save(gif, save_all=True, append_images=fr[1:], duration=1000 // FPS, loop=0)
    return strip
