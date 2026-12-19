#!/usr/bin/env python3
"""WordNet 영어 뜻풀이를 한국어로 기계번역한다(앱 빌드용 데이터, 한 번만 실행).

모델: facebook/m2m100_1.2B (MIT 라이선스), CTranslate2 int8로 변환해 CPU에서 실행.
중단돼도 다시 실행하면 이미 번역한 줄은 건너뛰고 이어서 번역한다.

준비:
    pip install ctranslate2 transformers sentencepiece torch
    ct2-transformers-converter --model facebook/m2m100_1.2B --output_dir ct2-m2m100_1.2B --quantization int8
사용법:
    python3 tools/translate_definitions.py app/src/main/assets/dictionary.db ct2-m2m100_1.2B data/wordnet-definitions-ko.tsv
출력(TSV): 영어 뜻풀이 \t 한국어 번역
"""
import os
import sqlite3
import sys
import time

import ctranslate2
import transformers

CHUNK = 256


def main(db_path, model_dir, out_path):
    db = sqlite3.connect(db_path)
    defs = sorted({r[0] for r in db.execute("SELECT definition FROM synsets") if r[0].strip()}, key=len)

    done = set()
    if os.path.exists(out_path):
        with open(out_path, encoding="utf-8") as f:
            done = {line.split("\t", 1)[0] for line in f}
    todo = [d for d in defs if d not in done]
    print(f"total {len(defs)} done {len(done)} todo {len(todo)}", flush=True)

    tok = transformers.AutoTokenizer.from_pretrained("facebook/m2m100_1.2B")
    tok.src_lang = "en"
    tr = ctranslate2.Translator(model_dir, device="cpu", inter_threads=2, intra_threads=2)

    os.makedirs(os.path.dirname(out_path) or ".", exist_ok=True)
    start = time.time()
    with open(out_path, "a", encoding="utf-8") as out:
        for i in range(0, len(todo), CHUNK):
            batch = todo[i:i + CHUNK]
            toks = [tok.convert_ids_to_tokens(tok.encode(s)) for s in batch]
            res = tr.translate_batch(
                toks, target_prefix=[["__ko__"]] * len(toks),
                beam_size=2, max_batch_size=32, max_decoding_length=200,
            )
            for src, r in zip(batch, res):
                ids = tok.convert_tokens_to_ids(r.hypotheses[0][1:])
                ko = tok.decode(ids, skip_special_tokens=True).replace("\t", " ").replace("\n", " ").strip()
                out.write(f"{src}\t{ko}\n")
            out.flush()
            n = i + len(batch)
            rate = n / (time.time() - start)
            print(f"{n}/{len(todo)} {rate:.1f}/s eta {(len(todo) - n) / rate / 60:.0f}min", flush=True)


if __name__ == "__main__":
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    main(*sys.argv[1:])
