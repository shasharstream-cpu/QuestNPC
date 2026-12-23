#!/usr/bin/env python3
"""Довідники: іконки книг (16x16), орнаментні розділювачі для сторінок і шрифт questmagic:book
з картинками сигілів, гліфів, трофеїв і печатей, щоб їх можна було ставити прямо в текст книги.

Символи шрифту (приватна зона Unicode), той самий порядок читає Guides.java:
  U+E200..  сигіли в порядку SIGILS
  U+E240..  гліфи (Потоки) в порядку FLOWS, рівень I
  U+E280..  трофеї в порядку TROPHIES
  U+E2A0..  печаті в порядку SEALS
  U+E2C0..  розділювачі (spell, glyph, ritual), U+E2C8.. великі іконки книг для титулу
Запуск: python3 tools/gen_books.py resourcepack
"""
import json
import os
import sys

from PIL import Image, ImageDraw

SIGILS = ["kenaz", "isa", "thurisaz", "laguz", "sowilo", "perthro", "algiz", "raidho",
          "ansuz", "eihwaz", "ingwaz", "ehwaz", "mannaz", "gebo", "tiwaz", "jera",
          "uruz", "dagaz", "fehu", "hagalaz", "naudiz", "othala", "berkano", "wunjo"]
FLOWS = ["entropy", "progression", "gravity", "regression", "storm", "frost", "glide", "journey",
         "adhesion", "detonation", "impulse", "echo", "lightness", "current", "light", "shadow", "time"]
TROPHIES = ["lady_rose", "lost_lantern", "valk_feather", "storm_cloud"]
SEALS = ["thurisaz", "raidho", "perthro", "algiz", "wisteria", "isa", "ehwaz", "jera", "ingwaz", "rose"]
VANILLA = ["minecraft:item/paper.png", "minecraft:item/gold_ingot.png", "minecraft:item/feather.png", "minecraft:item/ender_pearl.png",
           "minecraft:item/ink_sac.png", "minecraft:item/sweet_berries.png", "minecraft:item/phantom_membrane.png",
           "minecraft:item/fermented_spider_eye.png", "minecraft:item/bone_meal.png", "minecraft:item/wheat_seeds.png",
           "minecraft:item/glow_berries.png", "minecraft:item/iron_sword.png", "minecraft:block/copper_block.png",
           "minecraft:block/black_wool.png", "minecraft:block/rooted_dirt.png", "minecraft:block/moss_block.png",
           "minecraft:block/hanging_roots.png", "minecraft:block/lightning_rod.png", "questmagic:item/wisteria_petals.png"]
BOOKS = {
    "spell": ((0x3a, 0x1d, 0x5c), (0xc8, 0xa0, 0xff), (0x8a, 0x5c, 0xd0)),
    "glyph": ((0x0f, 0x3c, 0x3a), (0x5c, 0xf0, 0xd8), (0x2a, 0x9c, 0x8c)),
    "ritual": ((0x4a, 0x30, 0x0c), (0xff, 0xe0, 0x8a), (0xc0, 0x8a, 0x2a)),
}


def book_icon(dark, light, mid):
    """16x16: обкладинка під кутом, золоті кути, знак на обкладинці."""
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = im.load()
    pages = (0xec, 0xe4, 0xd0, 255)
    edge = (0x9a, 0x8c, 0x70, 255)
    # сторінки (праворуч і знизу)
    for y in range(3, 15):
        for x in range(4, 15):
            px[x, y] = pages if (x + y) % 5 else edge
    # обкладинка
    for y in range(1, 14):
        for x in range(2, 13):
            px[x, y] = dark + (255,)
    # корінець
    for y in range(1, 14):
        px[2, y] = mid + (255,)
        px[3, y] = tuple(int(c * 0.7) for c in dark) + (255,)
    # рамка
    for x in range(4, 13):
        px[x, 2] = mid + (255,)
        px[x, 12] = mid + (255,)
    for y in range(2, 13):
        px[12, y] = mid + (255,)
        px[4, y] = mid + (255,)
    # кути
    for (x, y) in [(4, 2), (12, 2), (4, 12), (12, 12)]:
        px[x, y] = light + (255,)
    return im


def mark(im, kind, light):
    px = im.load()
    c = light + (255,)
    if kind == "spell":      # зірка-іскра
        for (x, y) in [(8, 4), (8, 5), (8, 6), (8, 7), (8, 8), (8, 9), (8, 10), (6, 7), (7, 7), (9, 7), (10, 7), (7, 6), (9, 8)]:
            px[x, y] = c
    elif kind == "glyph":    # ромб-гліф
        for (x, y) in [(8, 4), (7, 5), (9, 5), (6, 6), (10, 6), (6, 7), (10, 7), (6, 8), (10, 8), (7, 9), (9, 9), (8, 10), (8, 7)]:
            px[x, y] = c
    else:                    # вівтар із полум'ям
        for (x, y) in [(8, 4), (8, 5), (7, 5), (9, 6), (7, 6), (8, 6), (8, 7),
                       (5, 8), (6, 8), (7, 8), (8, 8), (9, 8), (10, 8), (11, 8), (6, 9), (10, 9), (6, 10), (10, 10)]:
            px[x, y] = c
    return im


def divider(light, mid):
    """Орнаментна лінія на всю ширину сторінки книги (114 px), висота 7."""
    w, h = 110, 7
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    cy = 3
    d.line([(6, cy), (w // 2 - 8, cy)], fill=mid + (255,))
    d.line([(w // 2 + 8, cy), (w - 7, cy)], fill=mid + (255,))
    # ромб у центрі
    cx = w // 2
    d.polygon([(cx, 0), (cx + 4, cy), (cx, 6), (cx - 4, cy)], fill=light + (255,))
    d.point([(cx - 7, cy), (cx + 7, cy), (cx - 9, cy - 1), (cx - 9, cy + 1), (cx + 9, cy - 1), (cx + 9, cy + 1)], fill=light + (255,))
    # кінчики
    for x in (3, w - 4):
        d.point([(x, cy), (x - 1, cy), (x + 1, cy), (x, cy - 1), (x, cy + 1)], fill=light + (255,))
    return im


def main(root):
    qm = os.path.join(root, "assets", "questmagic")
    tex = os.path.join(qm, "textures")
    os.makedirs(os.path.join(tex, "item"), exist_ok=True)
    os.makedirs(os.path.join(tex, "font"), exist_ok=True)
    os.makedirs(os.path.join(qm, "models", "item"), exist_ok=True)
    os.makedirs(os.path.join(qm, "items"), exist_ok=True)
    os.makedirs(os.path.join(qm, "font"), exist_ok=True)
    # фон вкладки досягнень «Гліфи Сили»: темний камінь із фіолетовими прожилками (плитка 16x16)
    os.makedirs(os.path.join(tex, "gui"), exist_ok=True)
    bg = Image.new("RGBA", (16, 16))
    import random
    rnd = random.Random(7)
    for y in range(16):
        for x in range(16):
            v = rnd.randint(18, 30)
            bg.putpixel((x, y), (v + 4, v, v + 12, 255))
    for (x, y) in [(2, 3), (3, 4), (4, 4), (5, 5), (11, 9), (12, 10), (12, 11), (13, 12), (7, 13), (8, 13)]:
        bg.putpixel((x, y), (70, 44, 110, 255))
    for (x, y) in [(4, 4), (12, 10)]:
        bg.putpixel((x, y), (150, 100, 220, 255))
    bg.save(os.path.join(tex, "gui", "codex_bg.png"))
    providers = [{"type": "space", "advances": {" ": 4}}]
    for kind, (dark, light, mid) in BOOKS.items():
        icon = mark(book_icon(dark, light, mid), kind, light)
        icon.save(os.path.join(tex, "item", "guide_" + kind + ".png"))
        big = icon.resize((32, 32), Image.NEAREST)
        big.save(os.path.join(tex, "font", "book_big_" + kind + ".png"))
        divider(light, mid).save(os.path.join(tex, "font", "book_div_" + kind + ".png"))
        with open(os.path.join(qm, "models", "item", "guide_" + kind + ".json"), "w") as f:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "questmagic:item/guide_" + kind}}, f, indent=2)
        with open(os.path.join(qm, "items", "guide_" + kind + ".json"), "w") as f:
            json.dump({"model": {"type": "minecraft:model", "model": "questmagic:item/guide_" + kind}}, f, indent=2)

    def bmp(code, file, height=8, ascent=7):
        providers.append({"type": "bitmap", "file": file, "height": height, "ascent": ascent, "chars": [chr(code)]})

    for i, s in enumerate(SIGILS):
        bmp(0xE200 + i, "questmagic:item/sigil_" + s + ".png")
    for i, fl in enumerate(FLOWS):
        bmp(0xE240 + i, "questglyphs:item/glyph_" + fl + "_1.png")
    for i, t in enumerate(TROPHIES):
        bmp(0xE280 + i, "questmagic:item/comp_" + t + ".png")
    for i, s in enumerate(SEALS):
        bmp(0xE2A0 + i, "questmagic:item/seal_" + s + ".png")
    # ванільні предмети з рецептів печаток: текстури самого клієнта (порядок = Guides.VANILLA)
    for i, v in enumerate(VANILLA):
        bmp(0xE300 + i, v)
    for i, kind in enumerate(BOOKS):
        bmp(0xE2C0 + i, "questmagic:font/book_div_" + kind + ".png", 7, 6)
        bmp(0xE2C8 + i, "questmagic:font/book_big_" + kind + ".png", 32, 7)
    with open(os.path.join(qm, "font", "book.json"), "w") as f:
        json.dump({"providers": providers}, f, indent=1, ensure_ascii=True)
    print("ok", len(providers))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "resourcepack")
