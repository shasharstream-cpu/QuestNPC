"""Меч Дівчати Трояндового Куща 16x16: довге лезо навскіс, обвите тереном, троянда на гарді. python3 gen_lady_sword.py"""
import os, json
from PIL import Image
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QM = os.path.join(ROOT, "resourcepack", "assets", "questmagic")
def hx(s): s = s.lstrip('#'); return tuple(int(s[i:i+2], 16) for i in (0, 2, 4)) + (255,)
PAL = dict(O="#1a0a10", w="#f0f2f8", s="#c4c8d4", d="#8a8e9c", r="#b81a2e", g="#2c5a22", G="#5aa04a", y="#e0b040", Y="#a87420",
           h="#3a1a14", R="#ff4a5e", D="#7a0c1a")
ROWS = [
"............OOO.",
"...........OwsO.",
"..........OwsdO.",
".........OwrdOg.",
"........OwsdOG..",
".......OwrdgO...",
"......OwsdOg....",
".....OgsdO......",
"..OO.OwrdO......",
"..OYOOsdO.......",
"...OyRRO........",
"....ORDRO.......",
"...OhOOyYO......",
"..OhO..OYO......",
".OyO....OO......",
".OO.............",
]
im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
for y, row in enumerate(ROWS):
    for x, ch in enumerate(row):
        if ch != ".":
            im.putpixel((x, y), hx(PAL[ch]))
im.save(os.path.join(QM, "textures", "item", "lady_sword.png"))
json.dump({"parent": "minecraft:item/handheld", "textures": {"layer0": "questmagic:item/lady_sword"}},
          open(os.path.join(QM, "models", "item", "lady_sword.json"), "w"), indent=2)
json.dump({"model": {"type": "minecraft:model", "model": "questmagic:item/lady_sword"}},
          open(os.path.join(QM, "items", "lady_sword.json"), "w"), indent=2)
print("ok")
