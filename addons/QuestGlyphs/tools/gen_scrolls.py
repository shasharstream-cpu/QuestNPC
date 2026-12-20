"""Сувої заклинань 16x16: окремий вигляд для кожної Стихії (печатка, стрічка і чорнило її кольору),
золоті сувої для іменних заклинань і потріскані для дикої магії. Намальовано попіксельно: світло зверху зліва,
обведення - темний тон свого матеріалу. Пише textures/item/scroll_*.png, моделі й items у resourcepack/assets/questmagic.
Запуск: python3 -B tools/gen_scrolls.py [превʼю.png]  (з addons/QuestGlyphs)."""
import colorsys, json, os, sys
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QM = os.path.join(ROOT, "resourcepack", "assets", "questmagic")

ELEMENTS = {  # id: колір печатки (насиченіші за кольори Стихій, щоб світлі не зливались)
    "kenaz": "#e8642a", "isa": "#4aa8f0", "thurisaz": "#f2d21e", "laguz": "#1cc0a8",
    "sowilo": "#ffe070", "perthro": "#8a4ad8", "algiz": "#8c8272", "raidho": "#cfe0ec",
}

SCROLL = [
    "................",
    ".OOOOOOOOOOOOOO.",
    "ORRRRRRRRRRRRRrO",
    "OrrrrrrrrrrrrrdO",
    ".OhhppppppppsO..",
    ".OhpiiiiiiipsO..",
    ".OhppppppppssO..",
    ".OhpiiiiiippsO..",
    ".OhppppppppssO..",
    ".OhpiiiipppssO..",
    ".OhpppbbppppsO..",
    ".OhppbSXbppssO..",
    "ORRRRSXXxRRRRrO.",
    "OrrrrbXxxbrrrdO.",
    ".OOOOObOObOOOO..",
    "......b..b......",
]


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4))


def tone(rgb, light, hue_shift=0.0, sat=1.0):
    """Тон того ж кольору: light - нова світлість, hue_shift - зсув відтінку (тіні холодніші)."""
    h, l, s = colorsys.rgb_to_hls(*[c / 255 for c in rgb])
    r, g, b = colorsys.hls_to_rgb((h + hue_shift) % 1, max(0, min(1, light)), max(0, min(1, s * sat)))
    return "#%02x%02x%02x" % (int(r * 255), int(g * 255), int(b * 255))


def palette(el_hex, kind, lift=0.0):
    c = hx(el_hex)
    pal = {
        "O": "#3a2618", "R": "#c89a62", "r": "#93683e", "d": "#6a4628",
        "h": "#fbf2dc", "p": "#e8d9b4", "s": "#c2ad86",
        "i": tone(c, 0.32, 0.02, 1.2),
        "S": tone(c, 0.78 + lift, -0.02), "X": tone(c, 0.55 + lift), "x": tone(c, 0.32 + lift, 0.04),
        "b": tone(c, 0.42, 0.03, 0.9),
    }
    if kind == "named":
        pal.update({"R": "#f2cd52", "r": "#c8952a", "d": "#8a5c18", "O": "#4a2c10", "h": "#fff8e4", "p": "#f2e2b8"})
    if kind == "wild":
        pal.update({"h": "#e4d6c0", "p": "#cbb898", "s": "#9e8a72", "i": "#7a1a2a", "R": "#6a5a6e", "r": "#4a3e52", "d": "#2e2636"})
    return pal


LIFT = {"#ffe070": 0.17, "#cfe0ec": 0.12}


def draw(el_hex, kind="plain"):
    pal = palette(el_hex, kind, LIFT.get(el_hex, 0.0))
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, row in enumerate(SCROLL):
        assert len(row) == 16, (y, row)
        for x, ch in enumerate(row):
            if ch != ".":
                im.putpixel((x, y), hx(pal[ch]) + (255,))
    if kind == "named":  # іскри на золоті і сяйливий знак
        for x, y in ((4, 2), (10, 2), (3, 5)):
            im.putpixel((x, y), (255, 255, 240, 255))
        for x, y in ((11, 5), (11, 7)):
            im.putpixel((x, y), hx(tone(hx(el_hex), 0.7)) + (255,))
    if kind == "wild":  # тріщини й кольорові плями різних стихій
        for (x, y), e in zip(((5, 6), (6, 7), (9, 5), (10, 8), (4, 9), (8, 10)), ELEMENTS.values()):
            im.putpixel((x, y), hx(tone(hx(e), 0.5)) + (255,))
        for x, y in ((7, 4), (7, 5), (8, 6), (8, 7), (7, 8), (7, 9)):
            im.putpixel((x, y), (60, 30, 40, 255))
    return im


def write(name, im):
    im.save(os.path.join(QM, "textures", "item", name + ".png"))
    with open(os.path.join(QM, "models", "item", name + ".json"), "w", encoding="utf-8") as f:
        json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "questmagic:item/" + name}}, f, indent=2)
    with open(os.path.join(QM, "items", name + ".json"), "w", encoding="utf-8") as f:
        json.dump({"model": {"type": "minecraft:model", "model": "questmagic:item/" + name}}, f, indent=2)


if __name__ == "__main__":
    out = []
    for k, c in ELEMENTS.items():
        out.append(("scroll_" + k, draw(c)))
    for k, c in ELEMENTS.items():
        out.append(("scroll_named_" + k, draw(c, "named")))
    out.append(("scroll_wild", draw("#b07aff", "wild")))
    for n, im in out:
        write(n, im)
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (9 * 88, 2 * 88), (46, 40, 54, 255))
        for i, (n, im) in enumerate(out):
            sheet.alpha_composite(im.resize((80, 80), Image.NEAREST), ((i % 8) * 88 + 4 if i < 16 else 8 * 88 + 4, (i // 8 % 2) * 88 + 4 if i < 16 else 4))
        sheet.save(sys.argv[1])
    print("scrolls:", len(out))
