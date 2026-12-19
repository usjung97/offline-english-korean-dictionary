#!/usr/bin/env python3
"""WordNet 3.0 원본 파일로 앱에 내장할 오프라인 사전 DB(SQLite)를 만든다.

사용법:
    python3 tools/build_dictionary_db.py <wordnet 디렉터리> app/src/main/assets/dictionary.db

WordNet 데이터: https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/wordnet.zip
라이선스: WordNet 3.0 License (Princeton University) - 자유롭게 사용/배포 가능, 저작권 고지 필요.
"""
import os
import re
import sqlite3
import sys

POS_FILES = {"noun": "n", "verb": "v", "adj": "a", "adv": "r"}
EXAMPLE_RE = re.compile(r'"([^"]+)"')


def parse_gloss(gloss: str):
    gloss = gloss.strip()
    examples = [e.strip() for e in EXAMPLE_RE.findall(gloss)]
    first_quote = gloss.find('"')
    definition = gloss if first_quote < 0 else gloss[:first_quote]
    definition = definition.strip().rstrip(";").strip()
    return definition, examples


def main(wn_dir: str, out_path: str):
    if os.path.exists(out_path):
        os.remove(out_path)
    os.makedirs(os.path.dirname(out_path) or ".", exist_ok=True)
    db = sqlite3.connect(out_path)
    db.executescript(
        """
        CREATE TABLE words(id INTEGER PRIMARY KEY, lemma TEXT NOT NULL UNIQUE COLLATE NOCASE);
        CREATE TABLE synsets(id INTEGER PRIMARY KEY, pos TEXT NOT NULL,
                             definition TEXT NOT NULL, examples TEXT NOT NULL);
        CREATE TABLE senses(word_id INTEGER NOT NULL, synset_id INTEGER NOT NULL, rank INTEGER NOT NULL);
        CREATE TABLE exceptions(inflected TEXT NOT NULL, base TEXT NOT NULL, pos TEXT NOT NULL);
        """
    )

    synset_ids = {}  # (pos letter, offset) -> id
    synset_rows = []
    for fname, letter in POS_FILES.items():
        with open(os.path.join(wn_dir, "data." + fname), encoding="utf-8") as f:
            for line in f:
                if line.startswith("  "):
                    continue  # 라이선스 헤더
                head, _, gloss = line.partition(" | ")
                offset = head.split(" ", 1)[0]
                definition, examples = parse_gloss(gloss)
                sid = len(synset_rows) + 1
                synset_ids[(letter, offset)] = sid
                synset_rows.append((sid, letter, definition, "\n".join(examples)))
    db.executemany("INSERT INTO synsets VALUES(?,?,?,?)", synset_rows)

    word_ids = {}
    sense_rows = []
    for fname, letter in POS_FILES.items():
        with open(os.path.join(wn_dir, "index." + fname), encoding="utf-8") as f:
            for line in f:
                if line.startswith("  "):
                    continue
                parts = line.split()
                lemma = parts[0].replace("_", " ")
                synset_cnt = int(parts[2])
                offsets = parts[-synset_cnt:]
                key = lemma.lower()
                if key not in word_ids:
                    word_ids[key] = len(word_ids) + 1
                wid = word_ids[key]
                for rank, off in enumerate(offsets):
                    sense_rows.append((wid, synset_ids[(letter, off)], rank))
    db.executemany("INSERT INTO words VALUES(?,?)", ((i, w) for w, i in word_ids.items()))
    db.executemany("INSERT INTO senses VALUES(?,?,?)", sense_rows)

    exc_rows = []
    for fname, letter in POS_FILES.items():
        with open(os.path.join(wn_dir, fname + ".exc"), encoding="utf-8") as f:
            for line in f:
                parts = line.split()
                if len(parts) >= 2:
                    for base in parts[1:]:
                        exc_rows.append((parts[0].replace("_", " "), base.replace("_", " "), letter))
    db.executemany("INSERT INTO exceptions VALUES(?,?,?)", exc_rows)

    db.executescript(
        """
        CREATE INDEX idx_senses_word ON senses(word_id);
        CREATE INDEX idx_senses_synset ON senses(synset_id);
        CREATE INDEX idx_exceptions ON exceptions(inflected);
        """
    )
    db.commit()
    db.execute("VACUUM")
    db.close()
    print(f"words={len(word_ids)} synsets={len(synset_rows)} senses={len(sense_rows)} "
          f"exceptions={len(exc_rows)} size={os.path.getsize(out_path) / 1e6:.1f}MB")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
