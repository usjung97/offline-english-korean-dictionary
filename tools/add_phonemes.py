#!/usr/bin/env python3
"""CMUdict 발음을 Piper 음성 모델이 읽는 IPA 기호열로 바꿔 사전 DB에 넣는다.

    python3 tools/add_phonemes.py <dictionary.db> [dict-sources/cmudict/cmudict.dict]

앱은 이 표(en_phon)로 단어를 발음기호로 바꾼 뒤 Norman 음성 모델로 소리를 만든다.
espeak-ng(GPL-3.0)를 앱에 넣지 않으려고, espeak-ng가 내는 기호 규칙(미국 영어)을 흉내 낸다.
  - 강세 기호(ˈ ˌ)는 강세 모음 바로 앞에 둔다 (cat → kˈæt).
  - 모음 사이의 t/d는 미국식 탄설음 ɾ로 바꾼다 (butter → bˈʌɾɚ).
"""
import os
import re
import sqlite3
import sys

VOWELS = {
    "AA": "ɑː", "AE": "æ", "AH": "ʌ", "AO": "ɔː", "AW": "aʊ", "AY": "aɪ",
    "EH": "ɛ", "ER": "ɜː", "EY": "eɪ", "IH": "ɪ", "IY": "iː", "OW": "oʊ",
    "OY": "ɔɪ", "UH": "ʊ", "UW": "uː",
}
CONSONANTS = {
    "B": "b", "CH": "tʃ", "D": "d", "DH": "ð", "F": "f", "G": "ɡ", "HH": "h",
    "JH": "dʒ", "K": "k", "L": "l", "M": "m", "N": "n", "NG": "ŋ", "P": "p",
    "R": "ɹ", "S": "s", "SH": "ʃ", "T": "t", "TH": "θ", "V": "v", "W": "w",
    "Y": "j", "Z": "z", "ZH": "ʒ",
}


def vowel(base: str, stress: str) -> str:
    if stress == "0":
        if base == "AH":
            return "ə"
        if base == "ER":
            return "ɚ"
    if base == "IY" and stress != "1":
        return "i"
    return VOWELS[base]


def to_ipa(arpabet: list[str]) -> str:
    out = []
    n = len(arpabet)
    for i, p in enumerate(arpabet):
        m = re.fullmatch(r"([A-Z]+)([012])?", p)
        base, stress = m.group(1), m.group(2)
        if base in VOWELS:
            # espeak-ng는 보조 강세를 거의 표시하지 않아 주 강세만 남긴다.
            mark = "ˈ" if stress == "1" else ""
            v = vowel(base, stress or "0")
            # 강세 없는 er 뒤에 모음이 오면 r을 한 번 더 낸다 (around → ɚɹˈaʊnd)
            if v == "ɚ" and i < n - 1 and arpabet[i + 1][:-1] in VOWELS:
                v = "ɚɹ"
            out.append(mark + v)
            continue
        ipa = CONSONANTS[base]
        # 탄설음: 모음(또는 r) 뒤, 강세 없는 모음 앞의 t (button처럼 -tən은 제외)
        if base == "T" and 0 < i < n - 1:
            prev, nxt = arpabet[i - 1], arpabet[i + 1]
            prev_vowel = prev[:-1] in VOWELS or prev == "R"
            next_unstressed = nxt[:-1] in VOWELS and nxt.endswith("0")
            before_n = nxt == "AH0" and i + 2 < n and arpabet[i + 2] == "N"
            if prev_vowel and next_unstressed and not before_n:
                ipa = "ɾ"
        out.append(ipa)
    return "".join(out)


# 두 가지로 읽는 단어 중 사전에서 더 자주 필요한 발음 (CMUdict의 첫 발음이 아닌 것)
PREFERRED = {
    "read": "ɹˈiːd", "live": "lˈɪv", "lead": "lˈiːd", "wind": "wˈɪnd", "tear": "tˈɪɹ",
    "close": "klˈoʊz", "use": "jˈuːz", "wound": "wˈuːnd", "bow": "bˈaʊ", "row": "ɹˈoʊ",
}


def main() -> None:
    db = sys.argv[1]
    src = sys.argv[2] if len(sys.argv) > 2 else os.path.join("dict-sources", "cmudict", "cmudict.dict")
    rows = {}
    with open(src, encoding="utf-8") as f:
        for line in f:
            line = line.split("#", 1)[0].strip()
            if not line:
                continue
            word, *phones = line.split()
            if "(" in word:  # 두 번째 이후 발음은 쓰지 않는다
                continue
            rows.setdefault(word.lower(), to_ipa(phones))
    rows.update(PREFERRED)
    con = sqlite3.connect(db)
    con.execute("DROP TABLE IF EXISTS en_phon")
    con.execute("CREATE TABLE en_phon(word TEXT PRIMARY KEY, ph TEXT NOT NULL) WITHOUT ROWID")
    con.executemany("INSERT INTO en_phon VALUES (?, ?)", sorted(rows.items()))
    con.execute("INSERT OR REPLACE INTO attribution(source, title, author, license) "
                "SELECT 'cmudict-tts', 'CMUdict (음성 합성용 발음)', 'Carnegie Mellon University', 'BSD-2-Clause' "
                "WHERE NOT EXISTS (SELECT 1 FROM attribution WHERE source = 'cmudict-tts')")
    con.commit()
    con.execute("VACUUM")
    con.close()
    print(f"en_phon: {len(rows)} words")


if __name__ == "__main__":
    main()
