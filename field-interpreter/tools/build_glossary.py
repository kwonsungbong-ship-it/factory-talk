# -*- coding: utf-8 -*-
"""기본 용어집(assets/glossary.json) 생성.

사용: python tools/build_glossary.py glossary.txt [glossary-learned.txt ...]
glossary.txt 형식: 한국어 = 베트남어 = 중국어 = 영어 = 일본어
"""
import json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "app", "src", "main", "assets", "glossary.json")


def forms(s):
    """'미드솔(중창)' → ['미드솔', '중창'], 'insole / sockliner' → 둘 다"""
    parts = [re.sub(r"\(.*?\)", "", s)] + re.findall(r"\((.*?)\)", s)
    out = []
    for p in parts:
        for x in re.split(r"\s*/\s*|\s*,\s*", p):
            x = x.strip()
            if x and x not in out:
                out.append(x)
    return out


def long_enough(x):
    hangul = any("가" <= c <= "힣" for c in x)
    return len(x) >= 2 if hangul else len(x) >= 3


def general(paths, skip):
    terms, seen = [], set(skip)
    for path in paths:
        for line in open(path, encoding="utf-8-sig"):
            line = line.strip()
            cols = [c.strip() for c in line.split("=")]
            if not line or line.startswith("#") or len(cols) != 5 or not all(cols):
                continue
            ko, vi, zh, en, ja = [forms(c) or [c] for c in cols]
            if ko[0] in seen or en[0].lower() in seen:
                continue
            seen.update([ko[0], en[0].lower()])
            alias = [a for a in ko[1:] + en[1:] if long_enough(a)]
            if long_enough(ko[0]):
                alias.insert(0, ko[0])
            terms.append(dict(id="gen_%03d" % (len(terms) + 1), canonical=en[0], aliases=alias,
                              translations=dict(ko=ko[0], en=en[0], vi=vi[0], zh=zh[0], ja=ja[0])))
    return terms


def main():
    base = json.load(open(os.path.join(HERE, "presets.json"), encoding="utf-8"))
    skip = [x.lower() for p in base["presets"].values() for t in p["terms"]
            for x in [t["canonical"], t["translations"]["ko"]] + t["aliases"]]
    base["presets"]["general"] = dict(description="공장 공통 용어 (모든 프리셋에 함께 적용)", terms=general(sys.argv[1:], skip))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    json.dump(base, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print({k: len(v["terms"]) for k, v in base["presets"].items()})


main()
