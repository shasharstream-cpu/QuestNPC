"""Спис Валькірії 16x16: довге ясеневе древко навскіс, вістря з вушками, золоті кільця, червона стрічка.
У руці модель збільшена, щоб спис виглядав довшим за меч. python3 gen_valk_spear.py"""
import os, json
from PIL import Image
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QM = os.path.join(ROOT, "resourcepack", "assets", "questmagic")
def hx(s): s = s.lstrip('#'); return tuple(int(s[i:i+2], 16) for i in (0, 2, 4)) + (255,)
PAL = dict(O="#1c1610", w="#f4f8fc", s="#c4cad4", d="#8a92a0", y="#ffd060", Y="#b8862a", h="#8c6a44", H="#5e4430", r="#d03040", g="#4a3220")
ROWS = [
"............OOO.",
"...........OwwO.",
"..........OwsdO.",
".........OwsdO..",
"......OO.OsdO...",
"......OdOydO....",
".......OyYO.....",
"......OhHOdO....",
".....OhHrO.OO...",
"....OyYrO.......",
"...OhHO.........",
"..OhHO..........",
".OgyO...........",
".OgO............",
"OdO.............",
"OO.............."]
im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
for y, row in enumerate(ROWS):
    for x, ch in enumerate(row):
        if ch != ".":
            im.putpixel((x, y), hx(PAL[ch]))
im.save(os.path.join(QM, "textures", "item", "valk_spear.png"))
model = {"parent": "minecraft:item/handheld", "textures": {"layer0": "questmagic:item/valk_spear"},
         "display": {"thirdperson_righthand": {"rotation": [0, -90, 55], "translation": [0, 6, 0.5], "scale": [1.45, 1.45, 0.85]},
                     "thirdperson_lefthand": {"rotation": [0, 90, -55], "translation": [0, 6, 0.5], "scale": [1.45, 1.45, 0.85]},
                     "firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 4.2, 1.13], "scale": [1.1, 1.1, 0.68]},
                     "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 4.2, 1.13], "scale": [1.1, 1.1, 0.68]}}}
json.dump(model, open(os.path.join(QM, "models", "item", "valk_spear.json"), "w"), indent=2)
json.dump({"model": {"type": "minecraft:model", "model": "questmagic:item/valk_spear"}},
          open(os.path.join(QM, "items", "valk_spear.json"), "w"), indent=2)
print("ok")
