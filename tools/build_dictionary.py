#!/usr/bin/env python3
"""여러 공개 사전 데이터를 합쳐 앱에 넣을 영한·한영 사전 DB(SQLite)를 만든다.

입력(기본 경로, docs/requirements.md 7장 참고):
    dict-sources/wiktionary/enwikt-english-ko-translations.jsonl   영어 Wiktionary 번역표 (영→한)
    dict-sources/wiktionary/ko-extract.jsonl.gz                     한국어 Wiktionary (영→한 풀이·예문)
    dict-sources/wiktionary/enwikt-korean.jsonl.gz                  영어 Wiktionary 한국어 표제어 (한→영, 활용형)
    dict-sources/wiktionary/enwikt-english-sounds.jsonl             발음기호(IPA)
    dict-sources/cc-kedict/kedict.yml                               한→영
    dict-sources/kengdic/kengdic.tsv                                한→영 (보충)
    dict-sources/tatoeba/*.bz2                                      영·한 예문, 영어 빈도
    dict-sources/cmudict/cmudict.dict                               발음기호 보충
    data/wordnet-definitions-ko.tsv                                 WordNet 뜻풀이 기계번역
    <wordnet dir>                                                   WordNet 3.0 원본 (활용형 예외표, 뜻 순서)

사용법:
    python3 tools/build_dictionary.py <wordnet dir> app/src/main/assets/dictionary.db
"""
import bz2
import collections
import csv
import gzip
import json
import os
import re
import sqlite3
import sys

import yaml

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "dict-sources")
HANGUL = re.compile(r"[가-힣]")
HANJA_PAREN = re.compile(r"\s*\([\u3400-\u4dbf\u4e00-\u9fff]+\)")
WORD_RE = re.compile(r"[a-z]+(?:'[a-z]+)?")

EN_POS = {
    "noun": "n", "name": "n", "verb": "v", "adj": "a", "adv": "r", "prep": "prep", "conj": "conj",
    "pron": "pron", "intj": "intj", "num": "num", "det": "det", "article": "det", "phrase": "phrase",
    "prep_phrase": "phrase", "prefix": "prefix", "suffix": "suffix", "particle": "particle",
    "n": "n", "v": "v", "a": "a", "r": "r",
}
KO_POS = {
    "noun": "n", "n": "n", "verb": "v", "v": "v", "adj": "a", "adj.": "a", "a": "a", "adv": "r",
    "adv.": "r", "r": "r", "particle": "part", "part": "part", "suffix": "suffix", "suf": "suffix",
    "prefix": "prefix", "pref": "prefix", "num": "num", "pron": "pron", "det": "det", "intj": "intj",
    "phrase": "phrase", "counter": "n", "name": "n",
}
POS_ORDER = {"n": 0, "v": 1, "a": 2, "r": 3}


def jsonl(path):
    opener = gzip.open if path.endswith(".gz") else open
    with opener(path, "rt", encoding="utf-8") as f:
        for line in f:
            yield json.loads(line)


def clean_ko(text):
    text = HANJA_PAREN.sub("", text).strip()
    text = re.sub(r"^\((자|타|자·타|자타)\)\s*", "", text)
    text = re.sub(r"\s+", " ", text).strip().rstrip(".")
    return text


# ---------------------------------------------------------------- WordNet
def load_wordnet(wn_dir):
    synsets = {}
    for fname, letter in (("noun", "n"), ("verb", "v"), ("adj", "a"), ("adv", "r")):
        with open(os.path.join(wn_dir, "data." + fname), encoding="utf-8") as f:
            for line in f:
                if line.startswith("  "):
                    continue
                head, _, gloss = line.partition(" | ")
                q = gloss.find('"')
                d = (gloss if q < 0 else gloss[:q]).strip().rstrip(";").strip()
                synsets[(letter, head.split(" ", 1)[0])] = d
    senses = collections.defaultdict(list)  # lemma -> [(pos, definition, rank)]
    for fname, letter in (("noun", "n"), ("verb", "v"), ("adj", "a"), ("adv", "r")):
        with open(os.path.join(wn_dir, "index." + fname), encoding="utf-8") as f:
            for line in f:
                if line.startswith("  "):
                    continue
                parts = line.split()
                cnt = int(parts[2])
                for rank, off in enumerate(parts[-cnt:]):
                    senses[parts[0].replace("_", " ")].append((letter, synsets[(letter, off)], rank))
    exceptions = []
    for fname in ("noun", "verb", "adj", "adv"):
        with open(os.path.join(wn_dir, fname + ".exc"), encoding="utf-8") as f:
            for line in f:
                p = line.split()
                for base in p[1:]:
                    exceptions.append((p[0].replace("_", " "), base.replace("_", " ")))
    return senses, exceptions


# 어린이용 앱이므로 성적인 뜻풀이의 기계번역은 넣지 않는다(사람이 만든 사전 뜻은 그대로 둔다).
MT_BLOCK = re.compile(r"\b(erotic\w*|sex\w*|genital\w*|penis|vagina\w*|vulva|clitoris|semen|copulat\w*|"
                      r"intercourse|orgasm\w*|obscen\w*|vulgar\w*|prostitut\w*|masturbat\w*|pornograph\w*|"
                      r"testicle\w*|scrotum|anus|buttocks|breasts?|nipple\w*|homosexual\w*|lesbian\w*|fornicat\w*)\b", re.I)


def mt_ok(src, ko):
    if not ko.strip() or MT_BLOCK.search(src):
        return False
    latin = len(re.findall(r"[A-Za-z]", ko))
    hang = len(HANGUL.findall(ko))
    if hang == 0 or latin > hang * 1.5:
        return False
    if len(src.split()) <= 2:
        return False
    if re.search(r"(.{4,}?)\s*\1", ko):
        return False
    return True


# ---------------------------------------------------------------- IPA
ARPA = {
    "AA": "ɑ", "AE": "æ", "AH": "ʌ", "AO": "ɔ", "AW": "aʊ", "AY": "aɪ", "EH": "ɛ", "ER": "ɝ", "EY": "eɪ",
    "IH": "ɪ", "IY": "i", "OW": "oʊ", "OY": "ɔɪ", "UH": "ʊ", "UW": "u", "B": "b", "CH": "tʃ", "D": "d",
    "DH": "ð", "F": "f", "G": "ɡ", "HH": "h", "JH": "dʒ", "K": "k", "L": "l", "M": "m", "N": "n", "NG": "ŋ",
    "P": "p", "R": "ɹ", "S": "s", "SH": "ʃ", "T": "t", "TH": "θ", "V": "v", "W": "w", "Y": "j", "Z": "z", "ZH": "ʒ",
}


def arpabet_to_ipa(phones):
    out = []
    for p in phones:
        base, stress = re.match(r"([A-Z]+)(\d?)", p).groups()
        sym = ARPA.get(base, "")
        if base == "AH" and stress == "0":
            sym = "ə"
        if base == "ER" and stress == "0":
            sym = "ɚ"
        if stress in ("1", "2"):
            mark = "ˈ" if stress == "1" else "ˌ"
            # 강세 표시는 모음 앞 자음 하나 앞에 둔다(근사).
            if out and out[-1] and out[-1][0] not in "ɑæʌɔaɛɝeɪiouʊəɚ":
                out[-1] = mark + out[-1]
            else:
                sym = mark + sym
        out.append(sym)
    return "/" + "".join(out) + "/"


def load_ipa():
    us_tags = {"US", "General-American", "California", "Mid-Atlantic"}
    best = {}
    for e in jsonl(os.path.join(SRC, "wiktionary/enwikt-english-sounds.jsonl")):
        w = e["word"].lower()
        for s in e["sounds"]:
            ipa = s.get("ipa")
            if not ipa or ipa.startswith("/-") or ipa.startswith("[") or "-" in ipa[:3]:
                continue
            tags = set(s.get("tags", []))
            rank = 0 if tags & us_tags else (1 if not tags else 2)
            if w not in best or rank < best[w][0]:
                best[w] = (rank, ipa)
    ipa = {w: v[1] for w, v in best.items()}
    with open(os.path.join(SRC, "cmudict/cmudict.dict"), encoding="utf-8") as f:
        for line in f:
            p = line.split("#")[0].split()
            if not p or "(" in p[0]:
                continue
            w = p[0].replace("_", " ")
            if w not in ipa:
                ipa[w] = arpabet_to_ipa(p[1:])
    return ipa


# ---------------------------------------------------------------- English → Korean
def build_english(wn_senses):
    entries = collections.defaultdict(list)  # word -> [dict(pos, ko, src)]
    seen = collections.defaultdict(set)

    def add(word, pos, ko, src):
        key = word.lower().strip()
        ko = clean_ko(ko)
        if not key or not ko or not HANGUL.search(ko) or (pos, ko) in seen[key]:
            return
        if len(re.findall(r"[A-Za-z]", ko)) > len(HANGUL.findall(ko)):
            return  # 한국어보다 영어가 많은 풀이(주석·약어 설명 등)는 버린다
        seen[key].add((pos, ko))
        entries[key].append({"pos": pos, "ko": ko, "src": src})

    display = {}
    # 1) 영어 Wiktionary 번역표: 뜻(sense)별로 한국어 대역어를 묶는다.
    for e in jsonl(os.path.join(SRC, "wiktionary/enwikt-english-ko-translations.jsonl")):
        pos = EN_POS.get(e.get("pos"), e.get("pos") or "")
        groups = collections.OrderedDict()
        for t in e["translations"]:
            w = clean_ko(t.get("word", ""))
            if w and HANGUL.search(w):
                groups.setdefault(t.get("sense", ""), [])
                if w not in groups[t.get("sense", "")]:
                    groups[t.get("sense", "")].append(w)
        for words in groups.values():
            add(e["word"], pos, ", ".join(words[:6]), "wikt")
        display.setdefault(e["word"].lower(), e["word"])

    # 2) 한국어 Wiktionary: 한국어 뜻풀이와 예문
    examples = collections.defaultdict(list)
    for e in jsonl(os.path.join(SRC, "wiktionary/ko-extract.jsonl.gz")):
        if e.get("lang_code") != "en":
            continue
        pos = EN_POS.get(e.get("pos"), "")
        for s in e.get("senses", []):
            for g in s.get("glosses", [])[:1]:
                add(e["word"], pos, g, "kowikt")
            for ex in s.get("examples", []):
                text, tr = ex.get("text", ""), ex.get("translation", "")
                if not tr:
                    m = HANGUL.search(text)
                    if not m:
                        continue
                    text, tr = text[:m.start()].strip(), text[m.start():].strip()
                if text and tr and len(text) < 120 and not HANGUL.search(text):
                    examples[e["word"].lower()].append((text, tr))
        display.setdefault(e["word"].lower(), e["word"])

    # 3) WordNet 뜻풀이 기계번역(자동 번역): 사람이 만든 뜻이 없는 품사에만, 품사당 최대 5개
    mt = {}
    with open(os.path.join(ROOT, "data/wordnet-definitions-ko.tsv"), encoding="utf-8") as f:
        for line in f:
            src, ko = line.rstrip("\n").split("\t")
            if mt_ok(src, ko):
                mt[src] = ko
    for lemma, senses in wn_senses.items():
        key = lemma.lower()
        human_pos = {s["pos"] for s in entries.get(key, [])}
        per_pos = collections.Counter()
        for pos, definition, _rank in senses:
            if pos in human_pos or per_pos[pos] >= 5 or definition not in mt:
                continue
            per_pos[pos] += 1
            add(lemma, pos, mt[definition], "mt")
        display.setdefault(key, lemma)

    # 4) Kengdic 역색인: 다른 뜻이 하나도 없을 때만 (품질이 낮음)
    rev = collections.defaultdict(list)
    with open(os.path.join(SRC, "kengdic/kengdic.tsv"), encoding="utf-8") as f:
        for r in csv.DictReader(f, delimiter="\t"):
            g = (r["gloss"] or "").strip().lower()
            g = re.sub(r"^(to be |to |an? |the )", "", g)
            s = (r["surface"] or "").strip()
            if re.fullmatch(r"[a-z][a-z' -]{0,30}", g) and HANGUL.search(s) and s not in rev[g]:
                rev[g].append(s)
    for g, surfaces in rev.items():
        if g in entries or g not in wn_senses:
            continue
        add(g, "", ", ".join(surfaces[:3]), "kengdic")
        display.setdefault(g, g)

    return entries, examples, display


# ---------------------------------------------------------------- Korean → English
def build_korean():
    entries = collections.defaultdict(list)
    seen = collections.defaultdict(set)
    forms = {}
    examples = collections.defaultdict(list)

    def add(word, pos, en, src):
        word = word.strip()
        en = re.sub(r"\s+", " ", en).strip().strip(":").strip()
        if not word or not en or not HANGUL.search(word) or (pos, en.lower()) in seen[word]:
            return
        seen[word].add((pos, en.lower()))
        entries[word].append({"pos": pos, "en": en, "src": src})

    for e in jsonl(os.path.join(SRC, "wiktionary/enwikt-korean.jsonl.gz")):
        word, pos = e["word"], KO_POS.get(e.get("pos"), e.get("pos") or "")
        for s in e.get("senses", []):
            if not s.get("glosses"):
                continue
            add(word, pos, "; ".join(s["glosses"][-1:]), "wikt")
            for ex in s.get("examples", [])[:2]:
                en = ex.get("english") or ex.get("translation")
                if ex.get("text") and en and HANGUL.search(ex["text"]):
                    examples[word].append((ex["text"], en))
        for fm in e.get("forms", []):
            f = fm.get("form", "")
            if f != word and HANGUL.search(f) and " " not in f and "romanization" not in fm.get("tags", []):
                forms.setdefault(f, word)

    with open(os.path.join(SRC, "cc-kedict/kedict.yml"), encoding="utf-8") as f:
        for e in yaml.safe_load(f):
            word, pos = str(e.get("word", "")), KO_POS.get(str(e.get("pos")), str(e.get("pos") or ""))
            for d in e.get("defs") or []:
                add(word, pos, str(d.get("def", "")), "kedict")
                for ex in d.get("examples") or []:
                    if ex.get("example") and ex.get("translation"):
                        examples[word].append((str(ex["example"]), str(ex["translation"])))
            for c in e.get("conj") or []:
                if isinstance(c, str) and c != word and HANGUL.search(c):
                    forms.setdefault(c, word)

    with open(os.path.join(SRC, "kengdic/kengdic.tsv"), encoding="utf-8") as f:
        for r in csv.DictReader(f, delimiter="\t"):
            s, g = (r["surface"] or "").strip(), (r["gloss"] or "").strip()
            if s and g and len(s) <= 12 and (s not in entries or seen[s] and all(x["src"] == "kengdic" for x in entries[s])):
                add(s, "", g, "kengdic")
    return entries, forms, examples


# ---------------------------------------------------------------- Tatoeba
def load_tatoeba():
    def sentences(path):
        out = {}
        with bz2.open(path, "rt", encoding="utf-8") as f:
            for line in f:
                p = line.rstrip("\n").split("\t")
                if len(p) >= 3:
                    out[p[0]] = p[2]
        return out

    kor = sentences(os.path.join(SRC, "tatoeba/kor_sentences.tsv.bz2"))
    eng = sentences(os.path.join(SRC, "tatoeba/eng_sentences.tsv.bz2"))
    freq = collections.Counter()
    for s in eng.values():
        freq.update(WORD_RE.findall(s.lower()))
    pairs = []
    with bz2.open(os.path.join(SRC, "tatoeba/kor-eng_links.tsv.bz2"), "rt", encoding="utf-8") as f:
        for line in f:
            a, b = line.split()[:2]
            if a in kor and b in eng:
                pairs.append((eng[b], kor[a]))
    return freq, pairs, kor


def main(wn_dir, out_path):
    wn_senses, exceptions = load_wordnet(wn_dir)
    en, en_examples, display = build_english(wn_senses)
    ko, ko_forms, ko_examples = build_korean()
    ipa = load_ipa()
    freq, pairs, kor_sents = load_tatoeba()

    # 예문 배정: Tatoeba 영·한 쌍을 문장 속 단어(기본형 포함)에 붙인다.
    exc = collections.defaultdict(list)
    for infl, base in exceptions:
        exc[infl].append(base)
    suffixes = [("ies", "y"), ("es", ""), ("s", ""), ("ed", ""), ("ed", "e"), ("ing", ""), ("ing", "e"),
                ("er", ""), ("est", "")]
    for en_s, ko_s in sorted(set(pairs), key=lambda p: len(p[0])):
        if len(en_s) > 90:
            continue
        for tok in set(WORD_RE.findall(en_s.lower())):
            cands = [tok] + exc.get(tok, []) + [tok[:-len(a)] + b for a, b in suffixes if tok.endswith(a) and len(tok) > len(a) + 2]
            for c in cands:
                if c in en:
                    if len(en_examples[c]) < 3:
                        en_examples[c].append((en_s, ko_s))
                    break
    short_pairs = sorted({(k, e) for e, k in pairs if len(k) < 50}, key=lambda p: len(p[0]))
    for w in ko:
        if len(ko_examples[w]) >= 2 or len(w) < 2:
            continue
        stem = w[:-1] if w.endswith("다") and len(w) >= 3 else w
        for k, e in short_pairs:
            if stem in k:
                ko_examples[w].append((k, e))
                if len(ko_examples[w]) >= 2:
                    break

    if os.path.exists(out_path):
        os.remove(out_path)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    db = sqlite3.connect(out_path)
    db.executescript(
        """
        CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT);
        CREATE TABLE en_words(id INTEGER PRIMARY KEY, word TEXT NOT NULL UNIQUE COLLATE NOCASE,
                              freq INTEGER NOT NULL, ipa TEXT,
                              audio_off INTEGER, audio_len INTEGER, audio_src TEXT);
        CREATE TABLE en_senses(word_id INTEGER NOT NULL, pos TEXT NOT NULL, ko TEXT NOT NULL,
                               src TEXT NOT NULL, rank INTEGER NOT NULL);
        CREATE TABLE en_examples(word_id INTEGER NOT NULL, en TEXT NOT NULL, ko TEXT NOT NULL);
        CREATE TABLE en_exceptions(inflected TEXT NOT NULL, base TEXT NOT NULL);
        CREATE TABLE ko_words(id INTEGER PRIMARY KEY, word TEXT NOT NULL UNIQUE, freq INTEGER NOT NULL);
        CREATE TABLE ko_senses(word_id INTEGER NOT NULL, pos TEXT NOT NULL, en TEXT NOT NULL,
                               src TEXT NOT NULL, rank INTEGER NOT NULL);
        CREATE TABLE ko_examples(word_id INTEGER NOT NULL, ko TEXT NOT NULL, en TEXT NOT NULL);
        CREATE TABLE ko_forms(form TEXT NOT NULL, base TEXT NOT NULL);
        CREATE TABLE attribution(source TEXT NOT NULL, title TEXT NOT NULL, author TEXT, license TEXT);
        """
    )
    src_rank = {"wikt": 0, "kowikt": 1, "kedict": 1, "mt": 2, "kengdic": 3}

    for i, key in enumerate(sorted(en), 1):
        word = display.get(key, key)
        db.execute("INSERT INTO en_words(id, word, freq, ipa) VALUES(?,?,?,?)",
                   (i, word, freq.get(key, 0), ipa.get(key)))
        ss = sorted(en[key], key=lambda s: (src_rank[s["src"]], POS_ORDER.get(s["pos"], 9)))
        db.executemany("INSERT INTO en_senses VALUES(?,?,?,?,?)",
                       [(i, s["pos"], s["ko"], s["src"], r) for r, s in enumerate(ss)])
        db.executemany("INSERT INTO en_examples VALUES(?,?,?)", [(i, a, b) for a, b in list(dict.fromkeys(en_examples.get(key, [])))[:3]])
    db.executemany("INSERT INTO en_exceptions VALUES(?,?)", exceptions)

    ko_freq = collections.Counter()
    for k in kor_sents.values():
        for t in re.findall(r"[가-힣]+", k):
            ko_freq[t] += 1
    for i, word in enumerate(sorted(ko), 1):
        f = ko_freq.get(word, 0) + ko_freq.get(word[:-1], 0) if word.endswith("다") else ko_freq.get(word, 0)
        db.execute("INSERT INTO ko_words VALUES(?,?,?)", (i, word, f))
        ss = sorted(ko[word], key=lambda s: src_rank[s["src"]])
        db.executemany("INSERT INTO ko_senses VALUES(?,?,?,?,?)",
                       [(i, s["pos"], s["en"], s["src"], r) for r, s in enumerate(ss)])
        db.executemany("INSERT INTO ko_examples VALUES(?,?,?)", [(i, a, b) for a, b in list(dict.fromkeys(ko_examples.get(word, [])))[:3]])
    db.executemany("INSERT INTO ko_forms VALUES(?,?)", [(f, b) for f, b in ko_forms.items() if b in ko])

    db.executescript(
        """
        CREATE INDEX idx_en_senses ON en_senses(word_id);
        CREATE INDEX idx_en_examples ON en_examples(word_id);
        CREATE INDEX idx_en_exc ON en_exceptions(inflected);
        CREATE INDEX idx_ko_senses ON ko_senses(word_id);
        CREATE INDEX idx_ko_examples ON ko_examples(word_id);
        CREATE INDEX idx_ko_forms ON ko_forms(form);
        """
    )
    db.execute("INSERT INTO meta VALUES('version', '2')")
    db.commit()
    db.execute("VACUUM")
    stats = {
        "en_words": db.execute("SELECT COUNT(*) FROM en_words").fetchone()[0],
        "en_by_src": db.execute("SELECT src, COUNT(DISTINCT word_id) FROM en_senses GROUP BY src").fetchall(),
        "en_ipa": db.execute("SELECT COUNT(*) FROM en_words WHERE ipa IS NOT NULL").fetchone()[0],
        "en_examples": db.execute("SELECT COUNT(DISTINCT word_id) FROM en_examples").fetchone()[0],
        "ko_words": db.execute("SELECT COUNT(*) FROM ko_words").fetchone()[0],
        "ko_by_src": db.execute("SELECT src, COUNT(DISTINCT word_id) FROM ko_senses GROUP BY src").fetchall(),
        "ko_forms": db.execute("SELECT COUNT(*) FROM ko_forms").fetchone()[0],
    }
    db.close()
    print(stats)
    print(f"size {os.path.getsize(out_path) / 1e6:.1f}MB")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(*sys.argv[1:])
