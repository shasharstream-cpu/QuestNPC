"""modelkit - конструктор красивих блокових моделей для BetterModel (.bbmodel), кодом.

Чим відрізняється від «кубик + плитка 16x16»:
  1. Кожна грань кожного кубика має СВОЮ ділянку текстури (автоматичне розкладання UV), тож її можна
     розмалювати з урахуванням розміру й напрямку: світліший верх, затінений низ, фаска по краях,
     потертості, волокна дерева вздовж держака, пасма хутра вниз, кільця кольчуги.
  2. Матеріал - це не колір, а стиль: metal, mail, cloth, leather, fur, hair, skin, wood, bone, glow, flat.
     Кожен стиль знає свій візерунок і як на ньому лягає світло.
  3. Готові деталі: віддзеркалення, ремінь із пряжкою, заклепки в ряд, пластини внапуск, рвана тканина
     смугами (з прозорими рваними краями), борода й коси, хутряні пасма, кінцівки з суглобами.
  4. Розмальовка поверх (decal): очі, шрами, руни, візерунки малюються прямо на потрібній грані.
  5. Рендер-ракурси для перевірки: справжнє світло від напрямку грані, контур, тінь на землі,
     згладжування. Аркуш «спереду / три чверті / збоку / ззаду» однією функцією.

Щільність: ppu пікселів текстури на одиницю моделі (1 = як ванільні моби, 2 = вдвічі детальніше).
Осі як у Blockbench: +Y вгору, обличчя дивиться на -Z (north), ліва сторона моделі = +X.
Пози в render()/turnaround(): +X кінцівка вперед (до обличчя), +Y поворот проти годинникової згори,
+Z нахил у бік -X (правої руки моделі). Це звичайна математика; animkit сам виправляє знаки для анімацій.
"""
import base64, io, json, math, random, uuid
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

U = lambda: str(uuid.uuid4())


def hx(s):
    s = s.lstrip("#")
    return np.array([int(s[i:i + 2], 16) for i in (0, 2, 4)], float)


def col(c):
    return hx(c) if isinstance(c, str) else np.array(c, float)


# =============================================================== стилі матеріалів
# Кожен стиль: f(w, h, face, rng, P) -> (rgb[h,w,3] float, alpha[h,w] float 0..255 або None)
# face: north/south/east/west (бічні, v = вниз по Y), up/down (горизонтальні).
# P: параметри матеріалу (c - основний колір, c2 - другий, grain - "y"/"x" напрям волокон, ...)

def _noise(rng, h, w, amp):
    return (rng.random((h, w)) * 2 - 1) * amp


def _smooth_noise(rng, h, w, amp, cell=3):
    gh, gw = h // cell + 2, w // cell + 2
    g = rng.random((gh, gw))
    yy = np.arange(h)[:, None] / cell
    xx = np.arange(w)[None, :] / cell
    y0, x0 = yy.astype(int), xx.astype(int)
    fy, fx = yy - y0, xx - x0
    a = g[y0, x0] * (1 - fx) + g[y0, x0 + 1] * fx
    b = g[y0 + 1, x0] * (1 - fx) + g[y0 + 1, x0 + 1] * fx
    return ((a * (1 - fy) + b * fy) * 2 - 1) * amp


def st_flat(w, h, face, rng, P):
    return np.broadcast_to(col(P["c"]), (h, w, 3)) + _noise(rng, h, w, P.get("n", 4))[..., None], None


def st_metal(w, h, face, rng, P):
    c = col(P["c"])
    img = np.broadcast_to(c, (h, w, 3)).copy()
    # шліфування вздовж довгої сторони, м'який відблиск-смуга, подряпини
    along_x = w >= h
    streak = _noise(rng, 1 if along_x else h, w if along_x else 1, 7)
    img += np.broadcast_to(streak, (h, w))[..., None]
    t = (np.arange(h)[:, None] / max(1, h - 1)) if face not in ("up", "down") else np.full((h, 1), 0.3)
    band = np.exp(-((t - 0.28) ** 2) / 0.02) * P.get("shine", 34)
    img += np.broadcast_to(band, (h, w))[..., None]
    for _ in range(int(w * h * P.get("scratch", 0.025))):
        x, y = rng.integers(0, w), rng.integers(0, h)
        L = rng.integers(2, 5)
        for i in range(L):
            xx, yy = x + i, y + (i if rng.random() < 0.5 else 0) // 2
            if 0 <= xx < w and 0 <= yy < h:
                img[yy, xx] += 26
    if P.get("rust"):
        m = _smooth_noise(rng, h, w, 1, 2) > 0.45
        img[m] = img[m] * 0.4 + col(P["rust"]) * 0.6
    return img, None


def st_mail(w, h, face, rng, P):
    c = col(P["c"])
    img = np.zeros((h, w, 3))
    yy, xx = np.mgrid[0:h, 0:w]
    ring = ((xx + (yy // 2) % 2) % 2 == 0) & (yy % 2 == 0)
    img[:] = c * 0.55
    img[ring] = c * 1.08
    img[(~ring) & (yy % 2 == 0)] = c * 0.82
    img += _noise(rng, h, w, 6)[..., None]
    if P.get("rust"):
        m = _smooth_noise(rng, h, w, 1, 2) > 0.35
        img[m] = img[m] * 0.45 + col(P["rust"]) * 0.55
    return img, None


def st_cloth(w, h, face, rng, P):
    c = col(P["c"])
    img = np.broadcast_to(c, (h, w, 3)).copy()
    xx = np.arange(w)[None, :]
    # м'які складки по вертикалі, плетіння, вицвілі плями
    fold = np.sin(xx * 2.2 / max(1, P.get("ppu", 1)) + rng.random() * 6) * 10
    img += np.broadcast_to(fold, (h, w))[..., None]
    yy, xg = np.mgrid[0:h, 0:w]
    img -= (((xg + yy) % 2 == 0) * 5)[..., None]
    img += _smooth_noise(rng, h, w, 10, 3)[..., None]
    if P.get("c2") is not None and face not in ("up", "down") and h > 3:
        img[-max(1, h // 10):] = col(P["c2"]) + _noise(rng, max(1, h // 10), w, 6)[..., None]
    return img, None


def st_torn(w, h, face, rng, P):
    """Тканина з рваним нижнім краєм і дірками (прозорість)."""
    img, _ = st_cloth(w, h, face, rng, P)
    a = np.full((h, w), 255.0)
    if face not in ("up", "down"):
        for x in range(w):
            cut = int(rng.integers(0, max(1, min(h, P.get("rag", 3) * P.get("ppu", 1)) + 1)))
            if cut:
                a[h - cut:, x] = 0
        # підпалені краї над розривом
        for x in range(w):
            col_a = a[:, x]
            z = np.where(col_a == 0)[0]
            top = z[0] if len(z) else h
            if top > 0:
                img[top - 1, x] *= 0.55
        holes = int(w * h * P.get("holes", 0.004))
        for _ in range(holes):
            x, y = rng.integers(0, w), rng.integers(0, max(1, h - 2))
            a[y, x] = 0
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                if 0 <= x + dx < w and 0 <= y + dy < h and a[y + dy, x + dx] > 0:
                    img[y + dy, x + dx] *= 0.6
    return img, a


def st_leather(w, h, face, rng, P):
    c = col(P["c"])
    img = np.broadcast_to(c, (h, w, 3)).copy()
    img += _smooth_noise(rng, h, w, 14, 2)[..., None]
    img += _noise(rng, h, w, 4)[..., None]
    if P.get("stitch") and min(w, h) >= 4:
        s = col(P.get("stitch_c", "#c8b48a"))
        for x in range(1, w - 1, 2):
            img[1, x] = s
            img[h - 2, x] = s
    return img, None


def st_fur(w, h, face, rng, P):
    c, c2 = col(P["c"]), col(P.get("c2", P["c"]))
    img = np.zeros((h, w, 3))
    if face in ("up", "down"):
        img[:] = c
        img += _noise(rng, h, w, 18)[..., None]
        return img, None
    for x in range(w):
        tone = rng.random()
        base = c * (1 - tone * 0.5) + c2 * tone * 0.5
        off = rng.integers(0, 4)
        for y in range(h):
            k = ((y + off) % 4) / 3.0
            img[y, x] = base * (0.82 + 0.3 * k)
    img += _noise(rng, h, w, 6)[..., None]
    a = None
    if P.get("ragged", True) and h >= 3:
        a = np.full((h, w), 255.0)
        for x in range(w):
            cut = rng.integers(0, 3)
            if cut:
                a[h - cut:, x] = 0
    return img, a


def st_hair(w, h, face, rng, P):
    c, c2 = col(P["c"]), col(P.get("c2", P["c"]))
    img = np.zeros((h, w, 3))
    vertical = P.get("grain", "y") == "y" or face in ("up", "down")
    n = w if vertical else h
    for i in range(n):
        tone = (math.sin(i * 1.7 + rng.random()) + 1) / 2
        line = c * (1 - tone * 0.45) + c2 * tone * 0.45
        if vertical:
            img[:, i] = line
        else:
            img[i, :] = line
    img += _noise(rng, h, w, 5)[..., None]
    if P.get("shine", True) and face not in ("up", "down") and h >= 4:
        y = max(1, h // 4)
        img[y] += 30
    return img, None


def st_skin(w, h, face, rng, P):
    c = col(P["c"])
    img = np.broadcast_to(c, (h, w, 3)).copy()
    img += _smooth_noise(rng, h, w, 5, 3)[..., None]
    img += _noise(rng, h, w, 2)[..., None]
    if P.get("veins"):
        vc = col(P["veins"])
        x = int(rng.integers(0, max(1, w)))
        for y in range(h):
            if 0 <= x < w and rng.random() < 0.7:
                img[y, x] = img[y, x] * 0.5 + vc * 0.5
            x += int(rng.integers(-1, 2))
    return img, None


def st_wood(w, h, face, rng, P):
    c = col(P["c"])
    img = np.broadcast_to(c, (h, w, 3)).copy()
    along_y = P.get("grain", "y") == "y" if face not in ("up", "down") else True
    n = w if along_y else h
    for i in range(n):
        d = (math.sin(i * 1.3 + rng.random() * 2) * 12) + rng.uniform(-6, 6)
        if along_y:
            img[:, i] += d
        else:
            img[i, :] += d
    if face in ("up", "down"):
        yy, xx = np.mgrid[0:h, 0:w]
        r = np.hypot(xx - w / 2, yy - h / 2)
        img += (np.sin(r * 2.0) * 12)[..., None]
    for _ in range(int(w * h * 0.01)):
        x, y = rng.integers(0, w), rng.integers(0, h)
        img[y, x] *= 0.7
    return img, None


def st_bone(w, h, face, rng, P):
    c = col(P["c"])
    img = np.broadcast_to(c, (h, w, 3)).copy()
    img += _smooth_noise(rng, h, w, 10, 2)[..., None]
    for _ in range(int(w * h * 0.02)):
        x, y = rng.integers(0, w), rng.integers(0, h)
        img[y, x] *= 0.75
    return img, None


def st_glow(w, h, face, rng, P):
    c = col(P["c"])
    yy, xx = np.mgrid[0:h, 0:w]
    r = np.hypot((xx - (w - 1) / 2) / max(1, w / 2), (yy - (h - 1) / 2) / max(1, h / 2))
    img = c[None, None, :] * (1.05 - 0.25 * r[..., None]) + 40 * (r < 0.45)[..., None]
    img += _noise(rng, h, w, 6)[..., None]
    a = None
    if P.get("alpha") is not None:
        a = np.clip(P["alpha"] * (1.1 - 0.6 * r), 30, 255)
    return img, a


def st_feather(w, h, face, rng, P):
    c, c2 = col(P["c"]), col(P.get("c2", P["c"]))
    img = np.broadcast_to(c, (h, w, 3)).copy()
    if face not in ("up", "down"):
        mid = w // 2
        img[:, mid] = c2
        for y in range(h):
            for x in range(w):
                if (y + abs(x - mid)) % 3 == 0:
                    img[y, x] *= 0.86
    img += _noise(rng, h, w, 5)[..., None]
    return img, None


STYLES = {"flat": st_flat, "metal": st_metal, "mail": st_mail, "cloth": st_cloth, "torn": st_torn,
          "leather": st_leather, "fur": st_fur, "hair": st_hair, "skin": st_skin, "wood": st_wood,
          "bone": st_bone, "glow": st_glow, "feather": st_feather}

# стилі без запеченого світла (сяйво, напівпрозорі)
UNLIT = {"glow"}


# =============================================================== конструктор
class Kit:
    def __init__(self, name, seed=1, ppu=2):
        self.name, self.ppu = name, ppu
        self.rng = np.random.default_rng(seed)
        self.rnd = random.Random(seed)
        self.mats = {}
        self.elements, self.groups, self.order = [], {}, []

    # ---------------- матеріали
    def mat(self, name, style, c, **P):
        P.update(style=style, c=c, ppu=self.ppu)
        self.mats[name] = P
        return name

    # ---------------- кістки
    def group(self, name, origin, rot=(0, 0, 0), parent=None):
        g = {"name": name, "origin": list(map(float, origin)), "rotation": list(map(float, rot)), "color": 0,
             "uuid": U(), "export": True, "mirror_uv": False, "isOpen": True, "locked": False, "visibility": True,
             "autouv": 0, "children": []}
        self.groups[name] = (g, parent)
        self.order.append(name)
        if parent:
            self.groups[parent][0]["children"].append(g)
        return name

    # ---------------- кубики
    def cube(self, frm, to, mat, grp, rot=(0, 0, 0), origin=None, decal=None, hide=(), name=None):
        """decal: {грань: fn(img_rgba, rng)} - малюнок поверх стилю. hide: грані без текстури (не видно)."""
        frm = [float(min(a, b)) for a, b in zip(frm, to)]
        to = [float(max(a, b)) for a, b in zip(frm, to)] if False else [float(max(a, b)) for a, b in zip(frm, to)]
        if mat not in self.mats:
            raise KeyError(f"нема матеріалу {mat}")
        e = {"name": name or f"{mat}_{len(self.elements)}", "box_uv": False, "rescale": False, "locked": False,
             "render_order": "default", "allow_mirror_modeling": True, "from": frm, "to": to, "autouv": 0,
             "color": len(self.elements) % 8,
             "origin": list(origin) if origin else [(frm[i] + to[i]) / 2 for i in range(3)],
             "rotation": list(map(float, rot)), "faces": {}, "type": "cube", "uuid": U(),
             "_mat": mat, "_decal": decal or {}, "_hide": set(hide)}
        self.elements.append(e)
        self.groups[grp][0]["children"].append(e["uuid"])
        return e

    def box(self, c, size, mat, grp, **kw):
        """Кубик за центром і розміром."""
        return self.cube([c[i] - size[i] / 2 for i in range(3)], [c[i] + size[i] / 2 for i in range(3)], mat, grp, **kw)

    def both(self, frm, to, mat, grp_l, grp_r=None, rot=(0, 0, 0), origin=None, **kw):
        """Кубик зліва (+X) і дзеркальний справа. grp_r - якщо права половина в іншій кістці."""
        a = self.cube(frm, to, mat, grp_l, rot, origin, **kw)
        o2 = None if origin is None else [-origin[0], origin[1], origin[2]]
        b = self.cube([-to[0], frm[1], frm[2]], [-frm[0], to[1], to[2]], mat, grp_r or grp_l,
                      (rot[0], -rot[1], -rot[2]), o2, **kw)
        return a, b

    def side(self, s, frm, to, mat, grp, rot=(0, 0, 0), origin=None, **kw):
        """Кубик на стороні s (+1 ліва, -1 права): координати X задаються для лівої, для правої віддзеркалюються."""
        if s > 0:
            return self.cube(frm, to, mat, grp, rot, origin, **kw)
        o2 = None if origin is None else [-origin[0], origin[1], origin[2]]
        return self.cube([-to[0], frm[1], frm[2]], [-frm[0], to[1], to[2]], mat, grp, (rot[0], -rot[1], -rot[2]), o2, **kw)

    # ---------------- готові деталі
    def belt(self, x0, x1, z0, z1, y, hgt, mat, grp, buckle=None, out=0.25):
        """Ремінь навколо прямокутного перерізу; пряжка спереду."""
        self.cube((x0 - out, y, z0 - out), (x1 + out, y + hgt, z1 + out), mat, grp)
        if buckle:
            cx = (x0 + x1) / 2
            self.cube((cx - hgt * 0.6, y - 0.15, z0 - out - 0.3), (cx + hgt * 0.6, y + hgt + 0.15, z0 - out), buckle, grp)
            self.cube((cx - hgt * 0.25, y + hgt * 0.3, z0 - out - 0.35), (cx + hgt * 0.25, y + hgt * 0.7, z0 - out - 0.25), mat, grp)

    def rivets(self, p0, p1, n, mat, grp, size=0.5):
        for i in range(n):
            t = i / max(1, n - 1)
            p = [p0[j] + (p1[j] - p0[j]) * t for j in range(3)]
            self.box(p, (size, size, size), mat, grp)

    def plates(self, x0, x1, z0, z1, y_top, n, step, mat, grp, trim=None, flare=0.15, thick=0.35):
        """Пластини внапуск зверху вниз (лорика, наплічник, спідниця з пластин)."""
        for i in range(n):
            y = y_top - i * step
            g = flare * i
            self.cube((x0 - g, y - step - 0.3, z0 - g - thick), (x1 + g, y, z1 + g + thick), mat, grp)
            if trim:
                self.cube((x0 - g - 0.05, y - step - 0.3, z0 - g - thick - 0.05), (x1 + g + 0.05, y - step + 0.15, z1 + g + thick + 0.05), trim, grp)

    def strips(self, x0, x1, y_top, z, lengths, mat, grp, thick=0.5, tilt=8, pivot_z=None, gap=0.05, sway=4, lean_out=0.0):
        """Смуги тканини чи хутра, що звисають від y_top (плащ, рвана спідниця). lengths - довжина кожної смуги.
        tilt - на скільки градусів низ відходить від тіла (назад, якщо z > 0, вперед, якщо z < 0)."""
        tilt = -tilt if z > 0 else tilt
        n = len(lengths)
        wdt = (x1 - x0) / n
        pz = z if pivot_z is None else pivot_z
        for i, L in enumerate(lengths):
            xa = x0 + i * wdt
            zz = z + (self.rnd.uniform(-0.12, 0.12)) + lean_out * abs(i - (n - 1) / 2)
            rz = self.rnd.uniform(-sway, sway)
            self.cube((xa + gap, y_top - L, zz), (xa + wdt - gap, y_top, zz + thick), mat, grp,
                      (tilt, 0, rz), (xa + wdt / 2, y_top, pz))

    def tufts(self, center, spread, n, size, mat, grp, down=True):
        """Пасма хутра/волосся навколо точки: маленькі кубики з випадковим нахилом."""
        for _ in range(n):
            p = [center[j] + self.rnd.uniform(-spread[j], spread[j]) for j in range(3)]
            s = [size[0] * self.rnd.uniform(0.7, 1.2), size[1] * self.rnd.uniform(0.7, 1.3), size[2] * self.rnd.uniform(0.7, 1.2)]
            o = [p[0], p[1] + (s[1] / 2 if down else -s[1] / 2), p[2]]
            self.box(p, s, mat, grp, rot=(self.rnd.uniform(-18, 18), self.rnd.uniform(-30, 30), self.rnd.uniform(-18, 18)), origin=o)

    def beard(self, x_half, y_top, z_front, length, mat, grp, mat2=None, braids=2, depth=1.2):
        """Борода шарами, що звужуються донизу, з косичками й кільцями."""
        layers = 4
        for i in range(layers):
            t = i / layers
            hw = x_half * (1 - 0.55 * t)
            y1 = y_top - length * t
            y0 = y_top - length * (t + 1 / layers) - 0.4
            self.cube((-hw, y0, z_front - depth - 0.1 * i), (hw, y1, z_front + 0.4), mat if i % 2 == 0 or not mat2 else mat2, grp)
        if braids:
            for j in range(braids):
                x = (j - (braids - 1) / 2) * x_half * 0.7
                y = y_top - length
                self.cube((x - 0.45, y - length * 0.45, z_front - depth + 0.1), (x + 0.45, y + 0.2, z_front - depth + 0.9), mat2 or mat, grp)

    def braid(self, start, n, seg, w, mats, grp, bend=(0, 0, 0.25)):
        """Коса: сегменти, що чергуються, від start донизу з легким вигином назад."""
        x, y, z = start
        for i in range(n):
            self.cube((x - w, y - seg, z), (x + w, y, z + w * 1.4), mats[i % len(mats)], grp,
                      (0, 0, 8 if i % 2 else -8), (x, y - seg / 2, z + w * 0.7))
            y -= seg * 0.9
            z += bend[2]
            x += bend[0]

    # ---------------- скелет людини (з ліктями й колінами для анімацій)
    def humanoid(self, legh=12, torso=(8, 12, 4), arm=(4, 12, 4), stance=2.0):
        """Кістки: root > leg_l/r > shin_l/r; body > head, arm_l/r > fore_l/r. Повертає словник опорних висот."""
        tw, th, td = torso
        self.group("root", (0, 0, 0))
        for s, sd in ((1, "l"), (-1, "r")):
            self.group("leg_" + sd, (s * stance, legh, 0), parent="root")
            self.group("shin_" + sd, (s * stance, legh / 2, 0), parent="leg_" + sd)
        self.group("body", (0, legh, 0), parent="root")
        top = legh + th
        self.group("head", (0, top, 0), parent="body")
        ax = tw / 2 + arm[0] / 2
        for s, sd in ((1, "l"), (-1, "r")):
            self.group("arm_" + sd, (s * ax, top - 2, 0), parent="body")
            self.group("fore_" + sd, (s * ax, top - 2 - arm[1] / 2, 0), parent="arm_" + sd)
        return {"legh": legh, "top": top, "ax": ax, "tw": tw, "td": td, "aw": arm[0], "al": arm[1], "stance": stance}

    # =========================================================== збірка
    def _paint_face(self, e, face, w, h):
        P = self.mats[e["_mat"]]
        rng = self.rng
        rgb, a = STYLES[P["style"]](w, h, face, rng, P)
        rgb = np.array(rgb, float)
        if a is None:
            a = np.full((h, w), float(P.get("alpha", 255)) if P["style"] != "glow" else 255.0)
        if P["style"] not in UNLIT and P.get("lit", True):
            # запечене світло: верх світліший, низ темніший; фаска по краях
            if face in ("up",):
                rgb *= 1.10
            elif face == "down":
                rgb *= 0.72
            else:
                if h > 2:
                    g = np.linspace(1.06, 0.86, h)[:, None, None]
                    rgb *= g
            bev = P.get("bevel", 1)
            if bev and w >= 3 and h >= 3:
                rgb[0, :] = rgb[0, :] * 1.0 + 22
                rgb[-1, :] *= 0.78
                rgb[:, 0] = rgb[:, 0] * 0.92
                rgb[:, -1] *= 0.86
        img = np.concatenate([np.clip(rgb, 0, 255), np.clip(a, 0, 255)[..., None]], axis=2)
        d = e["_decal"].get(face) or e["_decal"].get("*")
        if d:
            d(img, self.rnd, self.ppu)
        return img.astype(np.uint8)

    def build(self):
        """Розкладає UV, малює текстуру. Повертає dict .bbmodel."""
        ppu = self.ppu
        rects = []
        for e in self.elements:
            f, t = e["from"], e["to"]
            dx, dy, dz = (t[0] - f[0]), (t[1] - f[1]), (t[2] - f[2])
            dims = {"north": (dx, dy), "south": (dx, dy), "east": (dz, dy), "west": (dz, dy), "up": (dx, dz), "down": (dx, dz)}
            for face, (a, b) in dims.items():
                if face in e["_hide"]:
                    continue
                w, h = max(1, round(a * ppu)), max(1, round(b * ppu))
                rects.append((h, w, e, face))
        rects.sort(key=lambda r: (-r[0], -r[1]))
        area = sum(w * h for h, w, _, _ in rects)
        W = 64
        while W * W < area * 1.35:
            W *= 2
        W = max(W, max(w for _, w, _, _ in rects))
        x = y = rowh = 0
        place = []
        for h, w, e, face in rects:
            if x + w > W:
                x, y, rowh = 0, y + rowh, 0
            place.append((x, y, w, h, e, face))
            x += w
            rowh = max(rowh, h)
        H = 64
        while H < y + rowh:
            H *= 2
        tex = np.zeros((H, W, 4), np.uint8)
        for x, y, w, h, e, face in place:
            tex[y:y + h, x:x + w] = self._paint_face(e, face, w, h)
            e["faces"][face] = {"uv": [x, y, x + w, y + h], "texture": 0}
        self.tex = tex
        buf = io.BytesIO()
        Image.fromarray(tex, "RGBA").save(buf, "PNG")
        els = []
        for e in self.elements:
            els.append({k: v for k, v in e.items() if not k.startswith("_")})
        return {"meta": {"format_version": "4.10", "model_format": "free", "box_uv": False}, "name": self.name,
                "model_identifier": self.name, "resolution": {"width": W, "height": H}, "elements": els,
                "outliner": [g for g, p in self.groups.values() if p is None],
                "textures": [{"name": self.name + ".png", "id": "0", "width": W, "height": H, "uv_width": W,
                              "uv_height": H, "uuid": U(), "particle": True, "render_mode": "default",
                              "source": "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()}],
                "animations": []}


# =============================================================== декалі (малюнки на гранях)
def px(img, x, y, c, a=255):
    h, w = img.shape[:2]
    if 0 <= x < w and 0 <= y < h:
        img[y, x, :3] = col(c)
        img[y, x, 3] = a


def rect(img, x0, y0, x1, y1, c, a=255):
    for y in range(y0, y1):
        for x in range(x0, x1):
            px(img, x, y, c, a)


def face_decal(eyes="#9ad0ff", sclera="#e8e8ee", brow=None, mouth=None, eye_y=0.5, eye_dx=0.22, eye_w=2, glow=False,
               scar=None, paint=None, beard_shadow=None, extra=None):
    """Обличчя на north-грані голови. Координати частками ширини/висоти (0..1, y від верху)."""
    def d(img, rnd, ppu):
        h, w = img.shape[:2]
        ey = int(h * eye_y)
        ew = max(1, eye_w * ppu // 2)
        for s in (-1, 1):
            cx = int(w / 2 + s * w * eye_dx)
            x0 = cx - ew
            if sclera:
                rect(img, x0, ey, x0 + ew * 2, ey + max(1, ppu), sclera)
            iris_x = x0 + (ew if s < 0 else 0)
            rect(img, iris_x, ey, iris_x + ew, ey + max(1, ppu), eyes)
            if glow:
                rect(img, x0, ey, x0 + ew * 2, ey + max(1, ppu), eyes)
                px(img, x0 + (0 if s < 0 else ew * 2 - 1), ey, "#ffffff")
            # тінь очниці
            for x in range(x0 - 1, x0 + ew * 2 + 1):
                if 0 <= x < w and ey - 1 >= 0:
                    img[ey - 1, x, :3] = img[ey - 1, x, :3] * 0.8
            if brow:
                rect(img, x0 - 1, ey - ppu - 1, x0 + ew * 2 + 1, ey - ppu, brow)
        if mouth:
            my = int(h * 0.78)
            rect(img, int(w * 0.38), my, int(w * 0.62), my + 1, mouth)
        if scar:
            x = int(w / 2 + w * eye_dx) + scar
            for y in range(ey - 2 * ppu, ey + 3 * ppu):
                px(img, x, y, "#3a2a2a")
        if beard_shadow:
            for y in range(int(h * 0.72), h):
                for x in range(w):
                    img[y, x, :3] = img[y, x, :3] * 0.7 + col(beard_shadow) * 0.3
        if paint:
            paint(img, rnd, ppu)
        if extra:
            extra(img, rnd, ppu)
    return d


# =============================================================== рендер для перевірки
def _rotm(r):
    x, y, z = [math.radians(v) for v in r]
    Rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    Ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    Rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return Rz @ Ry @ Rx


_FACES = {"north": ([1, 1, 0], [0, 1, 0], [0, 0, 0], [1, 0, 0]), "south": ([0, 1, 1], [1, 1, 1], [1, 0, 1], [0, 0, 1]),
          "east": ([1, 1, 1], [1, 1, 0], [1, 0, 0], [1, 0, 1]), "west": ([0, 1, 0], [0, 1, 1], [0, 0, 1], [0, 0, 0]),
          "up": ([0, 1, 0], [1, 1, 0], [1, 1, 1], [0, 1, 1]), "down": ([0, 0, 1], [1, 0, 1], [1, 0, 0], [0, 0, 0])}


def render(bb, pose=None, yaw=-30, pitch=-8, size=480, scale=9.0, center_y=17, bg=(40, 42, 56), ss=2,
           light=(-0.45, 0.8, -0.55), outline=True, shadow=True, offs=None, scl=None):
    """Рендер .bbmodel із позою {кістка: (rx, ry, rz)} у «людських» знаках. Повертає PIL RGB.
    offs: {кістка: (x, y, z)} - зсув кістки (position анімації), scl: {кістка: (sx, sy, sz)} - масштаб."""
    pose = pose or {}
    offs = offs or {}
    scl = scl or {}
    S = size * ss
    sc = scale * ss
    src = bb["textures"][0]["source"].split(",", 1)[1]
    tex = np.asarray(Image.open(io.BytesIO(base64.b64decode(src))).convert("RGBA")).astype(float)
    tw, th = bb["resolution"]["width"], bb["resolution"]["height"]
    kx, ky = tex.shape[1] / tw, tex.shape[0] / th
    el = {e["uuid"]: e for e in bb["elements"]}
    chain = {}

    def walk(n, ch):
        if isinstance(n, dict):
            for c in n.get("children", []):
                walk(c, ch + [n])
        else:
            chain[n] = ch
    for n in bb["outliner"]:
        walk(n, [])
    V = _rotm((pitch, 0, 0)) @ _rotm((0, yaw, 0))
    L = np.array(light, float)
    L /= np.linalg.norm(L)
    img = np.zeros((S, S, 3))
    img[:] = bg
    # м'який градієнт тла
    img *= np.linspace(1.15, 0.8, S)[:, None, None]
    zb = np.full((S, S), 1e9)
    idb = np.full((S, S), -1, int)

    def proj(p):
        q = V @ (p - np.array([0, center_y, 0]))
        return np.array([S / 2 + q[0] * sc, S * 0.5 - q[1] * sc, q[2]])

    if shadow:
        # тінь-еліпс під ногами
        c = proj(np.array([0, 0, 0.0]))
        yy, xx = np.mgrid[0:S, 0:S]
        r = ((xx - c[0]) / (sc * 9)) ** 2 + ((yy - c[1]) / (sc * 2.6)) ** 2
        img *= (1 - 0.45 * np.clip(1 - r, 0, 1))[..., None]
    for idx, (uid, e) in enumerate(el.items()):
        if uid not in chain:
            continue
        f, to = np.array(e["from"], float), np.array(e["to"], float)
        Re = _rotm(e.get("rotation", (0, 0, 0)))
        oe = np.array(e["origin"], float)
        mats = []
        for g in reversed(chain[uid]):
            r = pose.get(g["name"], (0, 0, 0))
            rr = [g.get("rotation", [0, 0, 0])[i] + r[i] for i in range(3)]
            mats.append((_rotm(rr), np.array(g["origin"], float), np.array(scl.get(g["name"], (1, 1, 1)), float),
                         np.array(offs.get(g["name"], (0, 0, 0)), float)))

        def xf(p):
            p = Re @ (p - oe) + oe
            for M, o, sc_, of in mats:
                p = M @ ((p - o) * sc_) + o + of
            return p
        for fn, corners in _FACES.items():
            face = e["faces"].get(fn)
            if not face or face.get("texture") is None:
                continue
            wp = [xf(f + (to - f) * np.array(c)) for c in corners]
            nrm = np.cross(wp[1] - wp[0], wp[3] - wp[0])
            nn = np.linalg.norm(nrm)
            nrm = nrm / nn if nn > 1e-9 else np.array([0, 1.0, 0])
            lit = 0.42 + 0.58 * max(0.0, float(-nrm @ L)) if fn != "x" else 1
            lit = max(lit, 0.42 + 0.58 * max(0.0, float(nrm @ L)) * 0.35)
            pts = [proj(p) for p in wp]
            u0, v0, u1, v1 = face["uv"]
            uvs = [(u0 * kx, v0 * ky), (u1 * kx, v0 * ky), (u1 * kx, v1 * ky), (u0 * kx, v1 * ky)]
            for tri in ((0, 1, 2), (0, 2, 3)):
                A, B, C = [pts[i] for i in tri]
                area = (B[0] - A[0]) * (C[1] - A[1]) - (B[1] - A[1]) * (C[0] - A[0])
                if abs(area) < 1e-6:
                    continue
                x0, x1 = int(min(A[0], B[0], C[0])), int(max(A[0], B[0], C[0]))
                y0, y1 = int(min(A[1], B[1], C[1])), int(max(A[1], B[1], C[1]))
                X, Y = np.meshgrid(np.arange(max(0, x0), min(S, x1 + 2)), np.arange(max(0, y0), min(S, y1 + 2)))
                if X.size == 0:
                    continue
                Px, Py = X + .5, Y + .5
                w0 = ((B[0] - Px) * (C[1] - Py) - (B[1] - Py) * (C[0] - Px)) / area
                w1 = ((C[0] - Px) * (A[1] - Py) - (C[1] - Py) * (A[0] - Px)) / area
                w2 = 1 - w0 - w1
                m = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
                if not m.any():
                    continue
                z = w0 * A[2] + w1 * B[2] + w2 * C[2]
                ua, ub, uc = [uvs[i] for i in tri]
                uu = w0 * ua[0] + w1 * ub[0] + w2 * uc[0]
                vv = w0 * ua[1] + w1 * ub[1] + w2 * uc[1]
                ui = np.clip(np.floor(uu - 1e-6 * np.sign(uu - (ua[0] + ub[0] + uc[0]) / 3)).astype(int), 0, tex.shape[1] - 1)
                vi = np.clip(np.floor(vv - 1e-6 * np.sign(vv - (ua[1] + ub[1] + uc[1]) / 3)).astype(int), 0, tex.shape[0] - 1)
                c = tex[vi, ui]
                m &= c[..., 3] > 20
                m &= z < zb[Y, X]
                zb[Y[m], X[m]] = z[m]
                idb[Y[m], X[m]] = idx
                a = (c[..., 3:4] / 255.0)
                img[Y[m], X[m]] = (c[..., :3] * lit * a + img[Y, X] * (1 - a))[m]
    if outline:
        fg = idb >= 0
        edge = np.zeros_like(fg)
        for dy, dx in ((0, 1), (1, 0), (0, -1), (-1, 0)):
            sh = np.roll(np.roll(fg, dy, 0), dx, 1)
            zs = np.roll(np.roll(zb, dy, 0), dx, 1)
            edge |= fg & (~sh)
            edge |= fg & sh & (np.abs(zs - zb) > 1.6)
        img[edge] *= 0.25
    out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    return out.resize((size, size), Image.LANCZOS) if ss > 1 else out


def _font(sz, bold=False):
    try:
        return ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans%s.ttf" % ("-Bold" if bold else ""), sz)
    except OSError:
        return ImageFont.load_default()


def turnaround(bb, pose=None, title=None, sub=None, size=420, big_yaw=-32, **kw):
    """Аркуш: велика поза в три чверті + стовпчик «спереду / збоку / ззаду» без пози."""
    sc = kw.pop("scale", 9.0)
    big = render(bb, pose, yaw=big_yaw, size=size * 2, scale=sc * 2, **kw)
    s3 = size * 2 // 3
    views = [render(bb, None, yaw=y, size=s3, scale=sc * 2 / 3, **kw) for y in (0, -90, 180)]
    W, H = size * 2 + s3, size * 2 + 64
    sheet = Image.new("RGB", (W, H), (28, 29, 40))
    sheet.paste(big, (0, 0))
    for i, v in enumerate(views):
        sheet.paste(v, (size * 2, i * s3))
    d = ImageDraw.Draw(sheet)
    if title:
        f1, f2 = _font(30, True), _font(21)
        d.text((20, size * 2 + 10), title, fill=(255, 224, 138), font=f1)
        if sub:
            d.text((32 + d.textlength(title, font=f1), size * 2 + 18), sub, fill=(190, 196, 214), font=f2)
    return sheet
