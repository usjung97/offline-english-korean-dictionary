#!/usr/bin/env python3
"""한국어 숙어(관용구·속담·여러 단어로 된 표현)를 모은다.

    python3 tools/extract_ko_idioms.py dict-sources/wiktionary data/en-idioms.tsv data/ko-idioms.tsv

원본:
  1. 영어 Wiktionary의 한국어 표제어(enwikt-korean.jsonl.gz): 영어 뜻이 있다.
  2. 한국어 Wiktionary(ko-extract.jsonl.gz)의 관용구·속담: 한국어 뜻풀이만 있어 나중에 영어로 기계번역한다.
  3. 영어 숙어의 한국어 번역(data/en-idioms.tsv 4열) 중 여러 단어로 된 것: piece of cake → 식은 죽 먹기.
     영어 숙어와 그 뜻을 영어 뜻으로 쓴다.

출력(TSV): 한국어 숙어 \\t 영어 뜻(" ;; " 구분, 없으면 빈칸) \\t 한국어 뜻풀이(기계번역할 원문, 없으면 빈칸) \\t 품사 \\t 출처
"""
import gzip
import json
import os
import re
import sys

KEEP_POS = {"phrase", "proverb", "verb", "adj", "adv", "intj", "idiom"}
HANGUL_PHRASE = re.compile(r"[가-힣]+(?: [가-힣]+)+")
BAD = re.compile(r"(욕|비속어|성기|성교|섹스|창녀|매춘|놈아|년아|애미|씨발|좆|니미)")


def main(src_dir: str, en_idioms: str, out: str) -> None:
    rows = {}  # phrase -> [en list, ko gloss, pos, src]

    def add(phrase, en=None, ko_gloss="", pos="phrase", src=""):
        phrase = phrase.strip()
        if not HANGUL_PHRASE.fullmatch(phrase) or len(phrase) > 30 or BAD.search(phrase):
            return
        r = rows.setdefault(phrase, [[], "", pos, src])
        if en:
            for e in en:
                e = e.strip()
                if e and e not in r[0] and not BAD.search(e):
                    r[0].append(e)
        if ko_gloss and not r[1] and not BAD.search(ko_gloss):
            r[1] = ko_gloss
        if src and src not in r[3]:
            r[3] = (r[3] + "," + src).strip(",")

    # 1) 영어 Wiktionary의 한국어 표제어
    with gzip.open(os.path.join(src_dir, "enwikt-korean.jsonl.gz"), "rt", encoding="utf-8") as f:
        for line in f:
            e = json.loads(line)
            w, pos = e.get("word", ""), e.get("pos", "")
            if " " not in w or pos not in KEEP_POS:
                continue
            gl = []
            for s in e.get("senses", []):
                tags = set(s.get("tags", []))
                if tags & {"vulgar", "offensive", "derogatory", "obsolete", "archaic"} or s.get("form_of") or s.get("alt_of"):
                    continue
                g = (s.get("glosses") or [""])[-1]
                if g:
                    gl.append(g)
            if gl:
                add(w, en=gl[:3], pos=pos, src="wikt")

    # 2) 한국어 Wiktionary의 관용구·속담
    with gzip.open(os.path.join(src_dir, "ko-extract.jsonl.gz"), "rt", encoding="utf-8") as f:
        for line in f:
            e = json.loads(line)
            if e.get("lang_code") != "ko":
                continue
            w, pos = e.get("word", ""), e.get("pos", "")
            if " " not in w or pos not in KEEP_POS:
                continue
            gl = [g for s in e.get("senses", []) for g in (s.get("glosses") or [])[-1:] if g]
            if gl and len(gl[0]) < 200:
                add(w, ko_gloss=gl[0], pos=pos, src="kowikt")

    # 3) 영어 숙어의 한국어 번역
    with open(en_idioms, encoding="utf-8") as f:
        for line in f:
            word, pos, glosses, ko = (line.rstrip("\n").split("\t") + ["", "", "", ""])[:4]
            first = glosses.split(" ;; ")[0]
            for k in filter(None, (x.strip() for x in ko.split(","))):
                add(k, en=[f"{word} ({first})" if first else word], pos="phrase" if pos != "proverb" else "proverb", src="wikt-tr")

    with open(out, "w", encoding="utf-8") as f:
        for phrase, (en, ko_gloss, pos, src) in sorted(rows.items()):
            if not en and not ko_gloss:
                continue
            f.write(f"{phrase}\t{' ;; '.join(en[:4])}\t{ko_gloss}\t{pos}\t{src}\n")
    print(f"{len(rows)} Korean idioms -> {out}")


if __name__ == "__main__":
    main(*sys.argv[1:4])
