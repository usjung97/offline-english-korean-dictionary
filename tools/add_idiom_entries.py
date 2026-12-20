#!/usr/bin/env python3
"""모은 영어·한국어 숙어와 그 뜻(사람이 만든 번역, 없으면 기계번역)을 사전 DB에 넣고 숙어 찾기 표를 만든다.

    python3 tools/add_idiom_entries.py app/src/main/assets/dictionary.db data
      (data/en-idioms.tsv, data/en-idiom-glosses-ko.tsv, data/ko-idioms.tsv, data/ko-idiom-glosses-en.tsv 사용)

그다음 tools/add_idioms.py 로 영어 숙어 찾기 표(en_idioms)를 다시 만든다. 한국어 숙어 표(ko_idioms)는 여기서 만든다.
여러 번 실행해도 같은 결과가 되도록, 이 스크립트가 넣은 뜻(src = 'wikt-idiom', 'mt-idiom')은 먼저 지운다.
"""
import os
import re
import sqlite3
import sys

LATIN = re.compile(r"[A-Za-z]")
BAD_KO = re.compile(r"(성기|성교|섹스|창녀|매춘|씨발|좆|강간|마약)")


def good_ko(src: str, ko: str) -> bool:
    if not ko or len(ko) < 2 or BAD_KO.search(ko):
        return False
    letters = [c for c in ko if c.isalpha()]
    latin = sum(1 for c in letters if LATIN.match(c))
    return letters and latin / len(letters) < 0.3


def good_en(src: str, en: str) -> bool:
    return bool(en) and len(en) >= 2 and LATIN.search(en) is not None


def load_tsv(path):
    out = {}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            for line in f:
                parts = line.rstrip("\n").split("\t")
                if len(parts) >= 2:
                    out[parts[0]] = parts[1]
    return out


def main(db_path: str, data: str) -> None:
    con = sqlite3.connect(db_path)
    con.execute("DELETE FROM en_senses WHERE src IN ('wikt-idiom', 'mt-idiom')")
    con.execute("DELETE FROM ko_senses WHERE src IN ('wikt-idiom', 'mt-idiom')")
    en_mt = load_tsv(os.path.join(data, "en-idiom-glosses-ko.tsv"))
    ko_mt = load_tsv(os.path.join(data, "ko-idiom-glosses-en.tsv"))

    def human_ko(word):
        r = con.execute(
            "SELECT s.ko FROM en_words w JOIN en_senses s ON s.word_id = w.id WHERE w.word = ? COLLATE NOCASE"
            " AND s.src IN ('wikt', 'kowikt') ORDER BY s.rank LIMIT 1", (word,)).fetchone()
        return r[0] if r else None

    def resolve(gloss):
        """뜻풀이가 사전에 있는 낱말이나 표현 하나면(To boast. / Synonym of too bad.) 그 낱말의 사람이 만든 뜻을 쓴다."""
        g = gloss.strip().rstrip(".").strip()
        g = re.sub(r"^(synonym of|same as|see)\s+", "", g, flags=re.I)
        g = re.sub(r"^to\s+", "", g, flags=re.I)
        if not g or len(g.split()) > 3 or not re.fullmatch(r"[A-Za-z' -]+", g):
            return None
        return human_ko(g) or human_ko(g.lower())

    def en_id(word):
        r = con.execute("SELECT id FROM en_words WHERE word = ? COLLATE NOCASE", (word,)).fetchone()
        if r:
            return r[0], False
        cur = con.execute("INSERT INTO en_words(word, freq) VALUES (?, 0)", (word,))
        return cur.lastrowid, True

    def has_human_en(wid):
        return con.execute("SELECT 1 FROM en_senses WHERE word_id = ? AND src IN ('wikt', 'kowikt') LIMIT 1",
                           (wid,)).fetchone() is not None

    new_en = added_en = 0
    with open(os.path.join(data, "en-idioms.tsv"), encoding="utf-8") as f:
        for line in f:
            word, pos, glosses, ko = (line.rstrip("\n").split("\t") + [""] * 4)[:4]
            wid, created = en_id(word)
            new_en += created
            rank = -10
            for k in filter(None, (x.strip() for x in ko.split(","))):
                con.execute("INSERT INTO en_senses VALUES (?, ?, ?, 'wikt-idiom', ?)", (wid, pos, k, rank))
                rank += 1
                added_en += 1
            if ko or has_human_en(wid):
                continue
            for g in glosses.split(" ;; ")[:2]:
                if re.fullmatch(r"\(.*\)", g.strip()):
                    continue  # (law) 같은 분야 표시뿐인 뜻풀이
                t = resolve(g) or en_mt.get(g, "")
                if good_ko(g, t):
                    con.execute("INSERT INTO en_senses VALUES (?, ?, ?, 'mt-idiom', ?)", (wid, pos, t, rank))
                    rank += 1
                    added_en += 1

    # 뜻이 하나도 없는 표제어(번역이 걸러진 숙어)는 다시 뺀다.
    con.execute("DELETE FROM en_words WHERE freq = 0 AND ipa IS NULL AND audio_off IS NULL"
                " AND NOT EXISTS (SELECT 1 FROM en_senses s WHERE s.word_id = en_words.id)")

    new_ko = 0
    ko_rows = []
    with open(os.path.join(data, "ko-idioms.tsv"), encoding="utf-8") as f:
        for line in f:
            phrase, en, ko_gloss, pos, src = (line.rstrip("\n").split("\t") + [""] * 5)[:5]
            r = con.execute("SELECT id FROM ko_words WHERE word = ?", (phrase,)).fetchone()
            if r:
                wid = r[0]
            else:
                wid = con.execute("INSERT INTO ko_words(word, freq) VALUES (?, 0)", (phrase,)).lastrowid
                new_ko += 1
            senses = [(e, "wikt-idiom") for e in en.split(" ;; ") if e] if en else []
            if not senses and ko_gloss:
                # 한국어 뜻풀이를 그대로 보여 주고, 영어 기계번역은 덧붙인다(짧은 뜻풀이는 번역이 자주 틀려서).
                mt = ko_mt.get(ko_gloss, "")
                text = ko_gloss.rstrip(".") + (f" — {mt}" if good_en(ko_gloss, mt) else "")
                senses = [(text, "mt-idiom")]
            have = {e for (e,) in con.execute("SELECT en FROM ko_senses WHERE word_id = ?", (wid,))}
            rank = -10
            for e, s in senses:
                if e in have:
                    continue
                con.execute("INSERT INTO ko_senses VALUES (?, ?, ?, ?, ?)", (wid, pos, e, s, rank))
                rank += 1
            if con.execute("SELECT 1 FROM ko_senses WHERE word_id = ? LIMIT 1", (wid,)).fetchone():
                ko_rows.append((wid, phrase, pos))

    # 한국어 숙어 찾기 표: key는 띄어쓰기를 뺀 형태
    con.execute("DROP TABLE IF EXISTS ko_idioms")
    con.execute("CREATE TABLE ko_idioms(word_id INTEGER PRIMARY KEY, phrase TEXT NOT NULL, key TEXT NOT NULL, pos TEXT)")
    con.executemany("INSERT OR IGNORE INTO ko_idioms VALUES (?, ?, ?, ?)",
                    [(w, p, p.replace(" ", ""), pos) for w, p, pos in ko_rows])
    con.commit()
    con.execute("VACUUM")
    n_ko = con.execute("SELECT count(*) FROM ko_idioms").fetchone()[0]
    con.close()
    print(f"English: {new_en} new headwords, {added_en} meanings added; Korean: {new_ko} new headwords, ko_idioms {n_ko}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
