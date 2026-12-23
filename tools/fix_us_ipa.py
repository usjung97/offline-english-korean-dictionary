#!/usr/bin/env python3
"""미국식 발음이 여럿인 단어의 화면 발음기호를 고친다(할 일 19).

Wiktionary에 미국식(General American 등) 발음이 2개 이상이면, 지금까지는 맨 앞의 것만 보여 줬다
(either → /ˈaɪ.ðɚ/). 이제는 두 개까지 "/ˈi.ðɚ/, /ˈaɪ.ðɚ/"처럼 보여 주고, CMUdict의 첫 발음(미국에서 흔한 쪽,
앱의 휴대폰 합성 소리도 이것을 따름)과 가장 비슷한 것을 앞에 둔다.
"/-di/"처럼 앞 발음의 일부만 적은 조각 표기는 뺀다.

    python3 tools/fix_us_ipa.py <dictionary.db> [dict-sources]
"""
import difflib
import json
import os
import re
import sqlite3
import sys

sys.path.insert(0, os.path.dirname(__file__))
from build_dictionary import arpabet_to_ipa  # noqa: E402

US = {"US", "General-American", "California", "Mid-Atlantic"}


def is_fragment(ipa):
    core = ipa.strip("/")
    return core.startswith("-") or core.endswith("-") or "-." in core or ".-" in core or not core


def skeleton(ipa):
    """비교용: 강세·음절점·괄호·길이표시를 빼고 비슷한 모음 기호를 하나로."""
    s = re.sub(r"[/ˈˌ.()ː͡ ]", "", ipa)
    for a, b in (("ɝ", "ɜɹ"), ("ɚ", "əɹ"), ("ɔ", "ɑ"), ("ɹ", "r"), ("ɾ", "t")):
        s = s.replace(a, b)
    return s


VOWELS = "aeiouæɑɒɔəɚɛɜɝɪʊʌɐɨʉ"


def stress_syllable(ipa):
    """1차 강세가 몇 번째 음절(모음 덩어리)에 있는지. 없으면 None."""
    core = ipa.strip("/").split(",")[0]
    if "ˈ" not in core:
        return None
    before = re.sub(r"[^" + VOWELS + "]+", " ", core.split("ˈ")[0]).split()
    return len(before)


def us_variants(sounds):
    out = []
    for s in sounds:
        ipa = s.get("ipa")
        if not ipa or not ipa.startswith("/") or not (set(s.get("tags", [])) & US):
            continue
        if is_fragment(ipa) or ipa in out:
            continue
        out.append(ipa)
    return out


def main(db_path, src="dict-sources"):
    cmu = {}
    for line in open(os.path.join(src, "cmudict/cmudict.dict"), encoding="utf-8"):
        p = line.split("#")[0].split()
        if p and "(" not in p[0] and p[0] not in cmu:
            cmu[p[0].replace("_", " ")] = arpabet_to_ipa(p[1:])
    variants = {}
    for line in open(os.path.join(src, "wiktionary/enwikt-english-sounds.jsonl"), encoding="utf-8"):
        e = json.loads(line)
        w = e["word"].lower()
        if w in variants:
            continue
        v = us_variants(e["sounds"])
        if len(v) >= 2:
            variants[w] = v
    db = sqlite3.connect(db_path)
    changed = 0
    examples = []
    for wid, word, ipa in db.execute("SELECT id, word, ipa FROM en_words WHERE ipa IS NOT NULL").fetchall():
        v = variants.get(word.lower())
        if not v:
            continue
        ref = cmu.get(word.lower())
        if ref:
            # CMUdict 첫 발음과 가장 비슷한 것을 앞으로(같으면 Wiktionary 순서 유지).
            # 단, 강세 음절이 CMUdict와 다르면 품사가 다른 발음일 수 있어(record: 명사 ↔ 동사) 순서를 바꾸지 않는다.
            best = max(v, key=lambda x: difflib.SequenceMatcher(None, skeleton(x), skeleton(ref)).ratio())
            if stress_syllable(best) == stress_syllable(ref):
                v = [best] + [x for x in v if x != best]
        new = ", ".join(v[:2])
        if new != ipa:
            db.execute("UPDATE en_words SET ipa = ? WHERE id = ?", (new, wid))
            changed += 1
            if len(examples) < 15 or word.lower() in ("either", "record", "wednesday", "tuesday", "february", "neither", "route"):
                examples.append((word, ipa, new, ref))
    db.commit()
    print("changed", changed)
    for e in examples:
        print("  %-12s %-22s -> %-34s (CMUdict %s)" % e)


if __name__ == "__main__":
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    main(*sys.argv[1:])
