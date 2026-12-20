#!/usr/bin/env python3
"""발음 파일(Opus)을 하나의 묶음(audio.bin)으로 합치고, 사전 DB의 en_words에 위치(오프셋·길이)를 기록한다.

앱은 audio.bin을 압축하지 않고 APK에 넣어(build.gradle의 noCompress) 해당 구간을 바로 재생한다.
우선순위: 원어민 녹음(있으면, tools/fetch_pronunciations.py 결과) → Kokoro 합성(tools/generate_tts_audio.py 결과).

사용법:
    python3 tools/pack_audio.py <dictionary.db> <audio.bin 출력> [--wikt dict-sources/audio-wikt] [--kokoro dict-sources/audio-kokoro]
"""
import argparse
import hashlib
import os
import sqlite3


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("db")
    ap.add_argument("out")
    ap.add_argument("--wikt")
    ap.add_argument("--kokoro")
    a = ap.parse_args()

    wikt = {}
    if a.wikt and os.path.exists(os.path.join(a.wikt, "index.tsv")):
        attribution = {}
        att_path = os.path.join(a.wikt, "attribution.tsv")
        if os.path.exists(att_path):
            for line in open(att_path, encoding="utf-8"):
                p = line.rstrip("\n").split("\t")
                if len(p) == 3:
                    attribution[p[0]] = (p[1], p[2])
        for line in open(os.path.join(a.wikt, "index.tsv"), encoding="utf-8"):
            word, fname, accent, title = line.rstrip("\n").split("\t")
            path = os.path.join(a.wikt, "opus", fname)
            if os.path.exists(path) and title in attribution:
                wikt[word] = (path, "wikt:" + accent, title, *attribution[title])

    db = sqlite3.connect(a.db)
    db.execute("UPDATE en_words SET audio_off = NULL, audio_len = NULL, audio_src = NULL")
    db.execute("DELETE FROM attribution")
    rows = db.execute("SELECT id, word FROM en_words ORDER BY freq DESC").fetchall()
    offset = 0
    counts = {"wikt": 0, "kokoro": 0}
    with open(a.out, "wb") as out:
        for wid, word in rows:
            key = word.lower()
            src = None
            if key in wikt:
                path, src, title, author, lic = wikt[key]
                db.execute("INSERT INTO attribution VALUES('wikt', ?, ?, ?)", (title, author, lic))
            elif a.kokoro:
                path = os.path.join(a.kokoro, "opus", hashlib.sha1(word.encode("utf-8")).hexdigest()[:16] + ".opus")
                if not os.path.exists(path):
                    path = os.path.join(a.kokoro, "opus", hashlib.sha1(key.encode("utf-8")).hexdigest()[:16] + ".opus")
                if os.path.exists(path):
                    src = "kokoro"
            if not src:
                continue
            data = open(path, "rb").read()
            out.write(data)
            db.execute("UPDATE en_words SET audio_off = ?, audio_len = ?, audio_src = ? WHERE id = ?",
                       (offset, len(data), src, wid))
            offset += len(data)
            counts[src.split(":")[0]] += 1
    db.commit()
    db.execute("VACUUM")
    db.close()
    print(f"packed {counts} total {offset / 1e6:.1f}MB")


if __name__ == "__main__":
    main()
