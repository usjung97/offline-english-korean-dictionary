#!/usr/bin/env python3
"""사전 DB에서 숙어(여러 단어로 된 표현)를 골라 찾기용 표(en_idioms)를 만든다.

    python3 tools/add_idioms.py <dictionary.db>

숙어로 보는 것:
  - 두 단어 이상이고, 명사가 아닌 뜻(동사구·부사구·전치사구·관용구·속담 등)이 있는 표제어.
    품사 표시가 없는 뜻(한국어 Wiktionary)은 명사 뜻이 하나도 없을 때만 숙어로 본다(look after).
    (look up, give up, look forward to, by the way, make up one's mind)
  - Wiktionary에서 숙어로 뽑아 넣은 표제어(tools/add_idiom_entries.py가 넣은 뜻이 있는 것)
  - 명사구 중에서는 사람이 만든 뜻(Wiktionary)이 있고 of/the/a 같은 기능어가 들어간 것
    (piece of cake). ice cream 같은 복합 명사는 숙어로 보지 않는다.

norm 열: 찾기용으로 고친 형태. 소유격 자리(one's, someone's, his …)는 one's, 목적어 자리(someone,
somebody)는 someone, something/sth는 something으로 통일하고 문장부호를 뺀다.
"""
import re
import sqlite3
import sys

FUNCTION = {"of", "the", "a", "an", "in", "on", "to", "and", "for", "with", "at", "by", "out", "up"}
POSSESSIVE = {"one's", "someone's", "somebody's", "oneself's"}
OBJECT = {"someone", "somebody", "sb", "sb."}
THING = {"something", "sth", "sth."}


def normalize(phrase: str) -> str:
    out = []
    for w in phrase.lower().replace("’", "'").split():
        w = w.strip(",.!?;:\"()")
        if not w:
            continue
        if w in POSSESSIVE:
            w = "one's"
        elif w in OBJECT:
            w = "someone"
        elif w in THING:
            w = "something"
        out.append(w)
    return " ".join(out)


def main() -> None:
    con = sqlite3.connect(sys.argv[1])
    rows = con.execute(
        """SELECT w.id, w.word,
                  MAX(s.pos NOT IN ('n', '')) OR (MAX(s.pos = '') AND NOT MAX(s.pos = 'n')) AS non_noun,
                  MAX(s.src IN ('wikt', 'kowikt', 'wikt-idiom')) AS human,
                  MAX(s.pos IN ('phrase', 'proverb', 'prep_phrase') OR s.src IN ('wikt-idiom', 'mt-idiom')) AS phrase
           FROM en_words w JOIN en_senses s ON s.word_id = w.id
           WHERE w.word LIKE '% %'
           GROUP BY w.id"""
    ).fetchall()
    out = []
    for wid, word, non_noun, human, phrase in rows:
        words = word.lower().split()
        if not re.fullmatch(r"[a-zA-Z' .,!?-]+", word):
            continue
        is_idiom = non_noun or phrase or (human and any(w in FUNCTION for w in words[1:-1] + words[:1]))
        if not is_idiom:
            continue
        # 순서: 사람이 만든 뜻이 있는 것 → 짧은 것
        quality = 2 if human else 1
        out.append((wid, word, normalize(word), len(words), quality))
    con.execute("DROP TABLE IF EXISTS en_idioms")
    con.execute(
        "CREATE TABLE en_idioms(word_id INTEGER PRIMARY KEY, phrase TEXT NOT NULL, norm TEXT NOT NULL,"
        " n INTEGER NOT NULL, quality INTEGER NOT NULL)"
    )
    con.executemany("INSERT INTO en_idioms VALUES (?, ?, ?, ?, ?)", out)
    con.commit()
    con.execute("VACUUM")
    con.close()
    print(f"en_idioms: {len(out)} phrases ({sum(1 for r in out if r[4] == 2)} with human-made meanings)")


if __name__ == "__main__":
    main()
