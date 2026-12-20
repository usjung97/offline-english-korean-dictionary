#!/usr/bin/env python3
"""영어 Wiktionary 전체 추출본(kaikki.org)에서 영어 숙어를 뽑는다.

    python3 tools/extract_en_idioms.py dict-sources/wiktionary/enwikt-english-full.jsonl.gz data/en-idioms.tsv

뽑는 것: 두 단어 이상인 표제어 중
  - 품사가 phrase·proverb·prep_phrase·verb·adv·adj·prep·conj·intj 인 것 (숙어, 구동사, 속담 …)
  - 명사구는 뜻에 idiomatic 표시가 있거나 Idioms 분류에 든 것 (piece of cake, white elephant)
빼는 것: 고유명사, 다른 표제어의 철자 변형·오타(form-of, alt-of), 쓰이지 않는 말(obsolete, archaic),
        어린이에게 맞지 않는 말(vulgar, offensive, derogatory, sexual …).

출력(TSV): 숙어 \\t 품사 \\t 영어 뜻 1~3개(" ;; "로 구분) \\t Wiktionary 한국어 번역(", "로 구분, 없으면 빈칸)
"""
import gzip
import json
import re
import sys

KEEP_POS = {"phrase", "proverb", "prep_phrase", "verb", "adv", "adj", "prep", "conj", "intj"}
BAD_TAGS = {"obsolete", "archaic", "vulgar", "offensive", "derogatory", "slur", "ethnic", "sexual",
            "pejorative", "misspelling", "nonstandard", "rare"}
BAD_WORDS = re.compile(
    r"\b(sex|sexual|penis|vagina|anus|masturbat|orgasm|ejaculat|fuck|shit|cunt|cock|dick|pussy|whore|"
    r"prostitut|porn|nigger|faggot|rape|drunk|cocaine|heroin|marijuana)\w*", re.I)
WORD_RE = re.compile(r"[A-Za-z][A-Za-z' ,.!?-]*[A-Za-z.!?]")


def idiomatic(sense) -> bool:
    tags = set(sense.get("tags", []))
    if "idiomatic" in tags:
        return True
    for c in sense.get("categories", []):
        name = c.get("name", "") if isinstance(c, dict) else str(c)
        if "idioms" in name.lower():
            return True
    return False


def main(src: str, out: str) -> None:
    rows = {}
    with gzip.open(src, "rt", encoding="utf-8") as f:
        for line in f:
            e = json.loads(line)
            if e.get("lang_code") != "en":
                continue
            word = e.get("word", "")
            pos = e.get("pos", "")
            if " " not in word or not WORD_RE.fullmatch(word) or len(word) > 60:
                continue
            if BAD_WORDS.search(word):
                continue
            senses = []
            for s in e.get("senses", []):
                tags = set(s.get("tags", []))
                if tags & BAD_TAGS or "form-of" in tags or "alt-of" in tags or s.get("form_of") or s.get("alt_of"):
                    continue
                if pos == "noun" and not idiomatic(s):
                    continue
                glosses = s.get("glosses") or s.get("raw_glosses") or []
                if not glosses:
                    continue
                g = glosses[-1].strip()
                if not g or BAD_WORDS.search(g) or len(g) > 220:
                    continue
                senses.append(g)
            if not senses:
                continue
            if pos not in KEEP_POS and pos != "noun":
                continue
            ko = []
            for t in e.get("translations", []):
                if t.get("code") == "ko" and t.get("word"):
                    w = t["word"].strip()
                    if w and w not in ko:
                        ko.append(w)
            key = (word, pos)
            if key in rows:
                old = rows[key]
                old[0].extend(g for g in senses if g not in old[0])
                old[1].extend(k for k in ko if k not in old[1])
            else:
                rows[key] = [senses, ko]
    with open(out, "w", encoding="utf-8") as f:
        for (word, pos), (senses, ko) in sorted(rows.items()):
            f.write(f"{word}\t{pos}\t{' ;; '.join(senses[:3])}\t{', '.join(ko[:6])}\n")
    print(f"{len(rows)} idiom entries -> {out}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
