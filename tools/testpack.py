#!/usr/bin/env python3
"""Збирає тестовий ресурс-пак з новим номером версії.

  python3 tools/testpack.py <розпакований_пак> "що змінилось"

Номер (T1, T2, ...) береться з testpack/ВЕРСІЇ.md, вписується в опис pack.mcmeta
(його видно в меню паків гри) і дописується рядком у журнал. Посилання й sha1
для server.properties дописуються після коміту: див. журнал.
"""
import datetime, hashlib, json, os, re, subprocess, sys

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
log = os.path.join(root, "testpack", "ВЕРСІЇ.md")
out = os.path.join(root, "testpack", "QuestServer-ResourcePack-TEST.zip")
src, note = sys.argv[1], sys.argv[2]

text = open(log, encoding="utf-8").read()
nums = [int(n) for n in re.findall(r"^- \*\*T(\d+)\*\*", text, re.M)]
ver = "T%d" % (max(nums, default=0) + 1)
day = datetime.date.today().isoformat()

meta_path = os.path.join(src, "pack.mcmeta")
meta = json.load(open(meta_path, encoding="utf-8"))
meta["pack"]["description"] = "§dQuestMagic ТЕСТ §f%s §7%s" % (ver, day)
json.dump(meta, open(meta_path, "w", encoding="utf-8"), ensure_ascii=False, indent=2)

if os.path.exists(out):
    os.remove(out)
subprocess.check_call(["zip", "-qrX", "-9", out] + [n for n in ("CREDITS.txt", "pack.mcmeta", "assets") if os.path.exists(os.path.join(src, n))], cwd=src)
sha = hashlib.sha1(open(out, "rb").read()).hexdigest()

marker = "<!-- тест -->"
entry = "- **%s** %s · sha1 `%s` · %s\n" % (ver, day, sha, note)
text = text.replace(marker + "\n", marker + "\n" + entry, 1)
open(log, "w", encoding="utf-8").write(text)
print(ver, sha)
