#!/usr/bin/env python3
"""사전 데이터 묶음(zip)을 만든다. 앱(APK)과 따로 GitHub Releases에 올린다.

    python3 tools/make_data_pack.py datapack/files dist --version 2026.12.20

- <files 폴더>에 dictionary.db, audio.bin, tts/en_US-norman-medium.onnx(.json)이 있어야 한다.
- <files 폴더>/pack.json을 새로 쓴다(단위 테스트가 이 폴더를 바로 읽는다).
- <출력 폴더>/engdict-data-s<형식>-<버전>.zip을 만든다. 앱은 이 이름에서 형식 번호와 버전을 읽는다.

형식 번호(--schema)는 앱의 DataPack.SCHEMA와 같아야 한다. DB 표 구조나 파일 구성을 바꿔
예전 앱이 읽을 수 없게 되면 둘 다 올린다(docs/data-pack.md 참고).
"""
import argparse
import hashlib
import json
import os
import sqlite3
import sys
import zipfile

REQUIRED = ["dictionary.db", "audio.bin", "tts/en_US-norman-medium.onnx", "tts/en_US-norman-medium.onnx.json"]
STORED = (".bin", ".onnx")  # 이미 압축된 Opus 묶음과 모델은 다시 압축하지 않는다


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("files")
    ap.add_argument("out")
    ap.add_argument("--version", required=True, help="예: 2026.12.20 (같은 날 두 번이면 2026.12.20.2)")
    ap.add_argument("--schema", type=int, default=1)
    a = ap.parse_args()

    missing = [n for n in REQUIRED if not os.path.isfile(os.path.join(a.files, n))]
    if missing:
        sys.exit("빠진 파일: " + ", ".join(missing))

    db = sqlite3.connect(os.path.join(a.files, "dictionary.db"))
    stats = {t: db.execute(f"SELECT COUNT(*) FROM {t}").fetchone()[0] for t in ("en_words", "ko_words", "en_idioms", "ko_idioms")}
    db.close()

    files = {}
    for root, _, names in os.walk(a.files):
        for n in sorted(names):
            path = os.path.join(root, n)
            rel = os.path.relpath(path, a.files).replace(os.sep, "/")
            if rel == "pack.json" or rel.startswith("."):
                continue
            files[rel] = {"size": os.path.getsize(path), "sha256": sha256(path)}
    pack = {"format": "engdict-data", "schema": a.schema, "version": a.version, "stats": stats, "files": files}
    with open(os.path.join(a.files, "pack.json"), "w", encoding="utf-8") as f:
        json.dump(pack, f, ensure_ascii=False, indent=1)

    os.makedirs(a.out, exist_ok=True)
    name = f"engdict-data-s{a.schema}-{a.version}.zip"
    out = os.path.join(a.out, name)
    with zipfile.ZipFile(out, "w", allowZip64=True) as z:
        z.writestr("pack.json", json.dumps(pack, ensure_ascii=False, indent=1), compress_type=zipfile.ZIP_DEFLATED)
        for rel in sorted(files):
            method = zipfile.ZIP_STORED if rel.endswith(STORED) else zipfile.ZIP_DEFLATED
            z.write(os.path.join(a.files, rel), rel, compress_type=method, compresslevel=9 if method else None)
    print(f"{out}  {os.path.getsize(out) / 1e6:.1f} MB")
    print(json.dumps(stats, ensure_ascii=False))


if __name__ == "__main__":
    main()
