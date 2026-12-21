#!/usr/bin/env python3
"""국립국어원 한국어기초사전(JSON 내려받기, CC BY-SA 2.0 KR)을 사전 DB에 넣는다.

    python3 -I tools/add_krdict.py datapack/files/dictionary.db dict-sources/krdict/krdict.zip

한국어기초사전 "사전 내려받기"의 JSON zip(파일 11개)을 그대로 읽는다. 넣는 것:
- 한→영 뜻(src='krdict'): "영어 대역어 — 한국어 뜻풀이". 다른 사전의 뜻보다 앞에 둔다.
  이 사전의 뜻이 생긴 단어는 품질이 낮은 Kengdic 뜻을 뺀다.
- 한국어 예문(문장 예문, 단어마다 2개까지, 영어 번역 없음)
- 관용구·속담 → 한국어 숙어 찾기 표(ko_idioms)
- 활용형(가감한 → 가감하다) → ko_forms
- 영→한 보충(src='krdict-rev'): 사람이 만든 한국어 뜻이 없는 영어 단어에, 그 단어를 영어 대역어로 가진
  초급·중급 한국어 단어를 뜻으로 넣는다.

여러 번 실행해도 같은 결과가 되도록, 이 스크립트가 넣은 것(src가 krdict로 시작)을 먼저 지운다.
다만 지운 Kengdic 뜻은 되살리지 않으므로, 처음부터 다시 만들 때는 build_dictionary.py부터 실행한다.
"""
import json
import re
import sqlite3
import sys
import zipfile
from collections import defaultdict

POS = {
    "명사": "n", "의존 명사": "n", "대명사": "pron", "수사": "num", "동사": "v", "보조 동사": "v",
    "형용사": "a", "보조 형용사": "a", "부사": "r", "관형사": "det", "감탄사": "intj", "조사": "part",
    "접사": "affix", "어미": "suffix", "품사 없음": "",
}
IDIOM_POS = {"관용구": "phrase", "속담": "proverb"}
LEVEL_RANK = {"초급": 0, "중급": 1, "고급": 2, "없음": 3}
BAD = re.compile(r"(성기|성교|섹스|창녀|매춘|강간|마약)")
HANGUL = re.compile(r"[가-힣]")


def feats(x):
    f = x.get("feat", []) if isinstance(x, dict) else []
    f = [f] if isinstance(f, dict) else f
    return {a.get("att"): a.get("val") for a in f if isinstance(a, dict)}


def as_list(x):
    if x is None:
        return []
    return x if isinstance(x, list) else [x]


def clean(s):
    return re.sub(r"\s+", " ", (s or "").replace("\t", " ")).strip()


ALT = re.compile(r"([가-힣]+)\[([^\]]+)\]")
OPT = re.compile(r"\(([^)]+)\)")


def expand(lemma):
    """표기 약속을 풀어 실제로 쓰는 꼴들을 만든다. 첫 번째가 대표형이다.
    미역국(을) 먹다 → 미역국을 먹다, 미역국 먹다 / 시치미(를) 떼다[따다] → 시치미를 떼다, 시치미를 따다, …"""
    forms = [lemma]
    while any(ALT.search(f) for f in forms):
        nxt = []
        for f in forms:
            m = ALT.search(f)
            if not m:
                nxt.append(f)
                continue
            for alt in [m.group(1)] + [a.strip() for a in m.group(2).split("/")]:
                nxt.append(f[:m.start()] + alt + f[m.end():])
        forms = nxt
    while any(OPT.search(f) for f in forms):
        nxt = []
        for f in forms:
            m = OPT.search(f)
            if not m:
                nxt.append(f)
                continue
            nxt.append(f[:m.start()] + m.group(1) + f[m.end():])
            nxt.append(f[:m.start()] + f[m.end():])
        forms = nxt
    out = []
    for f in forms:
        f = clean(f)
        if f and f not in out and HANGUL.search(f) and not re.search(r"[\[\]()…~]", f):
            out.append(f)
    return out[:8]


def entries(zip_path):
    with zipfile.ZipFile(zip_path) as z:
        for name in sorted(z.namelist(), key=lambda n: int(re.match(r"\d+", n).group()) if re.match(r"\d+", n) else 0):
            if not name.endswith(".json"):
                continue
            data = json.loads(z.read(name))
            for e in as_list(data["LexicalResource"]["Lexicon"]["LexicalEntry"]):
                yield e
            del data


def parse(e):
    top = feats(e)
    lemma = clean(feats(e.get("Lemma", {})).get("writtenForm", ""))
    lemma = re.sub(r"[0-9]+$", "", lemma).replace("^", " ")  # 표기의 어깨번호·띄어쓰기 표시 정리
    lemma = clean(lemma)
    unit = top.get("lexicalUnit", "")
    senses = []
    for s in as_list(e.get("Sense")):
        sf = feats(s)
        en_lemma = en_def = ""
        for eq in as_list(s.get("Equivalent")):
            q = feats(eq)
            if q.get("language") == "영어":
                en_lemma, en_def = clean(q.get("lemma")), clean(q.get("definition"))
                break
        examples = []
        for ex in as_list(s.get("SenseExample")):
            xf = feats(ex)
            if xf.get("type") == "문장" and xf.get("example"):
                examples.append(clean(xf["example"]))
        senses.append({"ko": clean(sf.get("definition")), "en": en_lemma, "en_def": en_def, "examples": examples})
    forms = []
    for w in as_list(e.get("WordForm")):
        wf = feats(w)
        if wf.get("type") == "활용" and wf.get("writtenForm"):
            forms.append(clean(wf["writtenForm"]))
    return {
        "lemma": lemma, "unit": unit, "pos": top.get("partOfSpeech", ""),
        "homonym": int(top.get("homonym_number") or 0), "level": top.get("vocabularyLevel", "없음"),
        "senses": senses, "forms": forms,
    }


def main(db_path, zip_path):
    items = []
    for e in entries(zip_path):
        i = parse(e)
        variants = expand(i["lemma"])
        if not variants:
            continue
        i["lemma"], i["variants"] = variants[0], variants[1:]
        items.append(i)
    # 접사·어미(-가, -었-)와 문법 표현은 아이들이 찾을 일이 적고 표제어 모양이 달라 뺀다.
    items = [i for i in items if i["lemma"] and HANGUL.search(i["lemma"]) and "-" not in i["lemma"]
             and i["unit"] != "문법‧표현" and i["pos"] not in ("접사", "어미")]
    items.sort(key=lambda i: (i["lemma"], i["homonym"]))
    print(f"한국어기초사전 항목 {len(items)}개")

    con = sqlite3.connect(db_path)
    con.execute("DELETE FROM ko_senses WHERE src LIKE 'krdict%'")
    con.execute("DELETE FROM en_senses WHERE src LIKE 'krdict%'")
    con.execute("DELETE FROM ko_examples WHERE en = '' ")
    con.execute("CREATE INDEX IF NOT EXISTS ko_forms_form ON ko_forms(form)")

    def ko_id(word):
        r = con.execute("SELECT id FROM ko_words WHERE word = ?", (word,)).fetchone()
        if r:
            return r[0], False
        return con.execute("INSERT INTO ko_words(word, freq) VALUES (?, 0)", (word,)).lastrowid, True

    by_word = defaultdict(list)
    for i in items:
        by_word[i["lemma"]].append(i)

    new_words = added = removed_kengdic = examples = forms = 0
    idiom_rows = []
    rev = defaultdict(list)  # 영어 대역어 → (등급, 한국어 단어)
    for word, group in by_word.items():
        rows = []
        for i in group:
            pos = IDIOM_POS.get(i["unit"]) or POS.get(i["pos"], "")
            for s in i["senses"]:
                if not s["en"] or BAD.search(s["ko"]):
                    continue
                text = s["en"] + (f" — {s['ko']}" if s["ko"] else "")
                rows.append((pos, text))
                if i["unit"] == "단어" and i["level"] in ("초급", "중급"):
                    for part in re.split(r"[,;]", s["en"]):
                        part = part.strip().lower()
                        if re.fullmatch(r"[a-z][a-z' -]*", part):
                            rev[part].append((LEVEL_RANK[i["level"]], len(rev[part]), word))
        if not rows:
            continue
        wid, created = ko_id(word)
        new_words += created
        have = {e for (e,) in con.execute("SELECT en FROM ko_senses WHERE word_id = ?", (wid,))}
        for rank, (pos, text) in enumerate(rows, start=-1000):
            if text not in have:
                con.execute("INSERT INTO ko_senses VALUES (?, ?, ?, 'krdict', ?)", (wid, pos, text, rank))
                added += 1
        removed_kengdic += con.execute("DELETE FROM ko_senses WHERE word_id = ? AND src = 'kengdic'", (wid,)).rowcount
        # 예문: 문장 예문을 뜻 순서대로 2개까지
        sent = [x for i in group for s in i["senses"] for x in s["examples"][:1]][:2]
        old = {k for (k,) in con.execute("SELECT ko FROM ko_examples WHERE word_id = ?", (wid,))}
        for x in sent:
            if x not in old and not BAD.search(x):
                con.execute("INSERT INTO ko_examples VALUES (?, ?, '')", (wid, x))
                examples += 1
        for i in group:
            if i["unit"] in IDIOM_POS:
                idiom_rows.append((wid, word, word.replace(" ", ""), IDIOM_POS[i["unit"]]))
            for f in i["forms"] + i["variants"]:
                if f != word and not con.execute("SELECT 1 FROM ko_forms WHERE form = ? AND base = ?", (f, word)).fetchone():
                    con.execute("INSERT INTO ko_forms VALUES (?, ?)", (f, word))
                    forms += 1

    con.executemany("INSERT OR IGNORE INTO ko_idioms VALUES (?, ?, ?, ?)", idiom_rows)

    # 영→한 보충: 사람이 만든 한국어 뜻이 없는 영어 단어만
    rev_added = 0
    for en, cands in rev.items():
        r = con.execute("SELECT id, word FROM en_words WHERE word = ?", (en,)).fetchone()
        if not r or r[1] != r[1].lower():
            continue
        wid = r[0]
        if con.execute("SELECT 1 FROM en_senses WHERE word_id = ? AND src IN ('wikt', 'kowikt', 'wikt-idiom') LIMIT 1",
                       (wid,)).fetchone():
            continue
        words = []
        for _, _, w in sorted(cands):
            if w not in words:
                words.append(w)
        con.execute("INSERT INTO en_senses VALUES (?, '', ?, 'krdict-rev', -1000)", (wid, ", ".join(words[:4])))
        rev_added += 1

    con.execute("DELETE FROM attribution WHERE source = 'krdict'")
    con.execute("INSERT INTO attribution VALUES ('krdict', '한국어기초사전', '국립국어원', 'CC BY-SA 2.0 KR')")
    con.commit()
    con.execute("VACUUM")
    n_idioms = con.execute("SELECT count(*) FROM ko_idioms").fetchone()[0]
    n_ko = con.execute("SELECT count(*) FROM ko_words").fetchone()[0]
    con.close()
    print(f"한국어 표제어 {n_ko} (새로 {new_words}), 뜻 {added}개 추가, Kengdic 뜻 {removed_kengdic}개 제거, "
          f"예문 {examples}, 활용형 {forms}, 한국어 숙어 표 {n_idioms}, 영→한 보충 {rev_added}")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
