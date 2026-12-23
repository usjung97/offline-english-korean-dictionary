import re, unicodedata
def load_tokens(path):
    return set(l.split()[0] for l in open(path, encoding='utf-8') if l.strip())
REPL = [('ɝ', 'ɜɹ'), ('ɫ', 'l'), ('ɡ', 'ɡ'), ('g', 'ɡ'), ('r', 'ɹ'), ('ʍ', 'w'), ('ɐ', 'ʌ'), ('ɒ', 'ɑ'), ('ɘ', 'ə'), ('ɵ', 'oʊ'), ('ᵻ', 'ɪ'), ('ᵿ', 'ʊ'), ('ɨ', 'ɪ'), ('ʉ', 'u')]
def normalize(ipa):
    """화면 발음기호(/ˈwɔ.tɚ/)를 Kokoro 기호열(ˈwɔtɚ)로. 괄호 안(선택 발음)·음절점·연결선은 뺀다."""
    s = ipa.strip().split(',')[0].strip()
    s = s.strip('/[]')
    s = re.sub(r'\([^)]*\)', '', s)
    s = unicodedata.normalize('NFC', s)
    for a in ('.', '͡', '‿', '̯', '̩', '̃', ' ', '-', '‍'):
        s = s.replace(a, '')
    for a, b in REPL:
        s = s.replace(a, b)
    s = s.replace("'", 'ˈ')
    return s
def convert(ipa, toks):
    s = normalize(ipa)
    return s if s and all(c in toks for c in s) else None

# Kokoro v1.0(misaki) 기호: 이중모음·파찰음은 한 글자, 길이표시는 없음, r-음색 모음은 əɹ/ɜɹ.
MISAKI = [('eɪ', 'A'), ('aɪ', 'I'), ('oʊ', 'O'), ('əʊ', 'O'), ('aʊ', 'W'), ('ɔɪ', 'Y'), ('tʃ', 'ʧ'), ('dʒ', 'ʤ'),
          ('ɚ', 'əɹ'), ('ɝ', 'ɜɹ'), ('ː', ''), ('ˑ', '')]
def to_misaki(ipa, toks):
    s = normalize(ipa).replace('ɜɹ', 'ɝ')  # normalize가 ɝ를 풀어 둔 것을 되돌린 뒤 다시 바꾼다
    for a, b in MISAKI:
        s = s.replace(a, b)
    return s if s and all(c in toks for c in s) else None
