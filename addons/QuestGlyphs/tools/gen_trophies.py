"""Іконки трофеїв іллагерів 16x16 (компоненти сильних заклинань). Пише textures/item/comp_*.png, моделі й items
у resourcepack/assets/questmagic. Запуск: python3 -B tools/gen_trophies.py [превʼю.png]  (з addons/QuestGlyphs)."""
import json, os, sys
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
QM = os.path.join(ROOT, "resourcepack", "assets", "questmagic")


def hx(s):
    s = s.lstrip("#")
    return tuple(int(s[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


# Намальовано попіксельно за правилами піксель-арту: світло зверху зліва, 3-4 тони на матеріал зі зсувом відтінку
# (тіні холодніші, відблиски тепліші), обведення - темніший тон свого матеріалу, а не чорний.
GRIDS = {}
GRIDS["banner_shred"] = (dict(O="#3a2a1e", P="#b0804a", p="#7a4e2a", L="#4a4258", h="#f6f1e4", b="#d6cdbb", s="#a69ea0", d="#77708a", k="#26222e", t="#4fc0b0"), [
"................",
".OOOOOOOOOOOOOO.",
"OPPPPPPPPPPPPPpO",
".OppppppppppppO.",
"..LhhbbbbbbssL..",
"..LhbbbbbbbbsL..",
"..LhbkkkkkkbsL..",
"..LhbkkkkkkbsL..",
"..LhbbtbbtbbsL..",
"..LhbbkbbkbssL..",
"..LhbbbbbbbbsL..",
"..LhbkkkkkkssL..",
"..LbbbbbbbbsdL..",
"..LbsLLbbsLLdL..",
"...LL..LLL..L...",
"................"])
glass = dict(O="#2e3648", K="#d09a5e", k="#8e5c32", G="#eef8ff", g="#9fb8cc")
GRIDS["vindicator_blood"] = (dict(glass, R="#f0506a", r="#b01c34", s="#741028", d="#420a1e", W="#ffd0d8"), [
"......OOOO......",
".....OKKkkO.....",
".....OKkkkO.....",
".....OOOOOO.....",
"......OGgO......",
"......OGgO......",
"....OGggggO.....",
"...OGgggggggO...",
"...OgRRrrrrsO...",
"...OGRWrrrrsO...",
"...OGRrrrrssO...",
"...OGrrrrrssO...",
"...OgrrrrssdO...",
"....OrrssddO....",
".....OOOOOO.....",
"................"])
GRIDS["witch_brew"] = (dict(glass, L="#d8a8ff", P="#8a4fd0", p="#5a2a9a", q="#34185e", B="#9cff7a", b="#4ec040"), [
"......OOOO......",
".....OKKkkO.....",
".....OOOOOO.....",
"......OGgO......",
"......OGBO......",
"......OGgO......",
"....OOGgggOO....",
"...OGLLPPPppO...",
"..OGLLPPPPPppO..",
"..OGLPPPBPPppO..",
"..OGLPPPPbPppO..",
"..OgPPPPPpppqO..",
"..OgPPPpppppqO..",
"...OPPppppqqO...",
"....OppppqqO....",
".....OOOOOO....."])
GRIDS["vex_wing"] = (dict(O="#34407a", W="#ffffff", l="#d6eaff", m="#9fc2ea", s="#6d8fc4", v="#7f9fd6"), [
"................",
"...........OO...",
".........OOlWO..",
".......OOlWWlO..",
"......OlWWllmO..",
".....OlWlllmmO..",
"....OlWllvlmsO..",
"...OlWllvllmsO..",
"...OWllvllmmsO..",
"..OWllvllmmsO...",
"..OlWvllmmsO....",
".OlWvlmmssO.....",
".OWvlmsOO.......",
".OvmsOO.........",
".OOOO...........",
"................"])
GRIDS["evoker_fang"] = (dict(O="#3e2a1a", R="#d8404a", r="#8a1c28", d="#561018", W="#fffbe8", b="#efe0b4", B="#d2bb86", s="#a48a5a"), [
"................",
"....OOOOOOOO....",
"...ORRRrrrrrO...",
"...OrrrrrrrdO...",
"....OWbbBBBsO...",
"....OWbBBBssO...",
".....OWbBBsO....",
".....OWbBBsO....",
"......OWBBsO....",
"......OWBssO....",
".......OWBsO....",
".......OWssO....",
"........OWsO....",
".........OsO....",
"..........O.....",
"................"])
GRIDS["ravager_horn"] = (dict(O="#241a16", t="#f0e6cc", l="#c4ae86", m="#8e785a", d="#5a4a3a", r="#3a2e26", x="#2e2420"), [
"................",
"..........OO....",
".........OttO...",
"..........OtlO..",
"...........OllO.",
"...........OlmO.",
"..........OllmO.",
"..........OlmmO.",
".........OlmmdO.",
"........OllmrdO.",
"..OOO..OllmmdO..",
".OxdmOOlllrmdO..",
".OxdllllmmmdO...",
".OxdmmrmmmddO...",
"..OOddddddOO....",
"....OOOOOO......"])

GRIDS["mara_haze"] = (dict(O="#3a3846", L="#e4e2ee", l="#b8b6c8", m="#8c8a9e", s="#605e72", e="#cfe0ff"), [
"................",
"......OOOO......",
"....OOllllOO....",
"...OlLLllmmsO...",
"..OlLlmmmmmssO..",
"..OLlmOOOOmmsO..",
"..OlmO....OmsO..",
"...OmO.Oe.OsO...",
"....OsO..OmO....",
".....OmOOmsO....",
"......OsmmO.....",
".......OsO......",
"......OsO.......",
".....OmO........",
"....OsO.........",
"....OO.........."])
GRIDS["mara_hair"] = (dict(O="#08080c", h="#2c2a36", H="#4a4658", d="#16141c", t="#e8e2d2", T="#a49c8a"), [
"................",
"..........OOO...",
".........OHhdO..",
"........OHhdO...",
".......OTttO....",
"......OHhdO.....",
".....OHhdO......",
".....OHhdO......",
".....OHhdO......",
"......OHhdO.....",
".......OHhdO....",
"........OHhdO...",
"........OHhdO...",
".......OHhdO....",
"......OhdOO.....",
".......OO......."])

GRIDS["storm_link"] = (dict(O="#3a2410", c="#e08a4a", C="#f4b27a", d="#a85a2a", y="#fff27a", Y="#ffffff"), [
"................",
"...........y....",
"....OOOO..yY....",
"...OCccdO..y....",
"..OCOOOOcO......",
"..OcO..OcO......",
"..OcO..OcdOOO...",
"..OdcOOOcOCccO..",
"...OdccdOCOOOcO.",
"....OOOOcO..OcO.",
".......OcO..OcO.",
"..y....OdcOOcdO.",
".yY.....OddcdO..",
"..y......OOOO...",
"................",
"................"])
GRIDS["storm_cloud"] = (dict(O="#2a3040", w="#c8d0e0", l="#9aa6c0", m="#6a7690", d="#465068", b="#7ab4ff", y="#fff27a"), [
"................",
"................",
"......OOOO......",
"....OOwwllOO....",
"...OwwlllmmdO...",
"..OwllllmmmdO...",
".OwlllmmmmddOO..",
".OlllmmmmdddddO.",
".OmmmmmdddddddO.",
"..OOddddyddOOO..",
"....OOOOyOOO....",
"...b...y...b....",
"..b...yy..b..b..",
".....y...b......",
"...b....b...b...",
"................"])

GRIDS["lady_rose"] = (dict(O="#2a0a10", r="#c81e34", R="#ff5a6a", d="#7a0c1a", g="#2c6a2e", G="#5aa04a", t="#c8d8a0"), [
"................",
".....OOOOO......",
"....OrRRrdO.....",
"...ORrddRrdO....",
"...OrdRRdrdO....",
"...ORrdddrRO....",
"....OdrRrddO....",
".....OOddOO.....",
"...OO..Og.......",
"..OGgO.Og.t.....",
"..OGggOgOgO.....",
"...OOggg..t.....",
".....t.Og.......",
"......Ogt.......",
"......Og........",
".......O........"])

GRIDS["lost_lantern"] = (dict(O="#14181e", m="#3a4048", M="#6a7480", c="#8a9098", g="#5ad8ff", G="#c8f8ff", w="#9ff4ff"), [
"................",
".......cc.......",
"......c..c......",
".......cc.......",
"......OOOO......",
".....OmMMmO.....",
"....OmOOOOmO....",
"....OMgwwgMO....",
"....OmwGGwmO....",
"....OMwGGwMO....",
"....OmgwwgmO....",
"....OMOOOOMO....",
".....OmMMmO.....",
"......OOOO......",
"................",
"................"])


GRIDS["valk_feather"] = (dict(O="#3a3020", w="#fbfaf4", W="#e4e2da", s="#b8bccc", y="#ffd85a", Y="#c89a30"), [
"..............OO",
"............OOwO",
"..........OOwwWO",
".........OwwwWyO",
"........OwwwWyO.",
".......OwwwWyWO.",
"......OwwwWyWO..",
".....OwwWWyWO...",
"....OwwWWyWO....",
"...OwWWsyWO.....",
"...OWWsyWO......",
"..OWssyOO.......",
"..OssYO.........",
".OOO.Y..........",
".....Y..........",
"....Y..........."])


def draw(key):
    pal, rows = GRIDS[key]
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for y, r in enumerate(rows):
        for x, ch in enumerate(r):
            if ch != ".":
                im.putpixel((x, y), hx(pal[ch]))
    return im


ICONS = {k: (lambda k=k: draw(k)) for k in GRIDS}

if __name__ == "__main__":
    for k, fn in ICONS.items():
        n = "comp_" + k
        os.makedirs(os.path.join(QM, "textures", "item"), exist_ok=True)
        fn().save(os.path.join(QM, "textures", "item", n + ".png"))
        with open(os.path.join(QM, "models", "item", n + ".json"), "w", encoding="utf-8") as f:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": "questmagic:item/" + n}}, f, indent=2)
        with open(os.path.join(QM, "items", n + ".json"), "w", encoding="utf-8") as f:
            json.dump({"model": {"type": "minecraft:model", "model": "questmagic:item/" + n}}, f, indent=2)
    if len(sys.argv) > 1:
        sheet = Image.new("RGBA", (len(ICONS) * 112, 112), (40, 34, 46, 255))
        for i, fn in enumerate(ICONS.values()):
            sheet.alpha_composite(fn().resize((96, 96), Image.NEAREST), (i * 112 + 8, 8))
        sheet.save(sys.argv[1])
    print("trophies:", len(ICONS))
