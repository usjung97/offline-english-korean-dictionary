#!/usr/bin/env python3
"""문장 목록을 기계번역한다(앱 빌드용 데이터, 한 번만 실행). 중단돼도 다시 실행하면 이어서 번역한다.

    python3 tools/translate_lines.py <ct2-m2m100_1.2B> en ko <입력.txt> <출력.tsv>
    python3 tools/translate_lines.py <ct2-m2m100_1.2B> ko en <입력.txt> <출력.tsv>

모델: facebook/m2m100_1.2B (MIT), CTranslate2 int8 변환본 (translate_definitions.py 참고).
입력: 한 줄에 하나. 출력(TSV): 원문 \\t 번역
"""
import os
import sys
import time

import ctranslate2
import transformers

CHUNK = 128


def main(model_dir, src, tgt, in_path, out_path):
    with open(in_path, encoding="utf-8") as f:
        lines = sorted({l.strip() for l in f if l.strip()}, key=len)
    done = set()
    if os.path.exists(out_path):
        with open(out_path, encoding="utf-8") as f:
            done = {l.split("\t", 1)[0] for l in f}
    todo = [l for l in lines if l not in done]
    print(f"total {len(lines)} done {len(done)} todo {len(todo)}", flush=True)
    tok = transformers.AutoTokenizer.from_pretrained("facebook/m2m100_1.2B")
    tok.src_lang = src
    tr = ctranslate2.Translator(model_dir, device="cpu", inter_threads=2, intra_threads=2)
    start = time.time()
    with open(out_path, "a", encoding="utf-8") as out:
        for i in range(0, len(todo), CHUNK):
            batch = todo[i:i + CHUNK]
            toks = [tok.convert_ids_to_tokens(tok.encode(s)) for s in batch]
            res = tr.translate_batch(toks, target_prefix=[[f"__{tgt}__"]] * len(toks),
                                     beam_size=2, max_batch_size=32, max_decoding_length=160)
            for s, r in zip(batch, res):
                ids = tok.convert_tokens_to_ids(r.hypotheses[0][1:])
                t = tok.decode(ids, skip_special_tokens=True).replace("\t", " ").replace("\n", " ").strip()
                out.write(f"{s}\t{t}\n")
            out.flush()
            n = i + len(batch)
            rate = n / (time.time() - start)
            print(f"{n}/{len(todo)} {rate:.1f}/s eta {(len(todo) - n) / rate / 60:.0f}min", flush=True)


if __name__ == "__main__":
    if len(sys.argv) != 6:
        sys.exit(__doc__)
    main(*sys.argv[1:])
