#!/usr/bin/env python3
"""Wiktionary(Wikimedia Commons)의 원어민 발음 녹음을 단어마다 하나씩 골라 내려받고 Opus로 변환한다.

미국식 녹음을 우선 고르고, 없으면 캐나다 → 표시 없음 → 영국 → 호주 → 기타 순으로 고른다.
앞뒤 무음을 잘라내고 음량을 맞춘 뒤 Opus(모노 20kbps)로 저장한다. 다시 실행하면 이미 받은 파일은 건너뛴다.
녹음자·라이선스는 Commons API에서 받아 attribution.tsv에 저장한다(앱의 출처 화면용).

사용법:
    python3 tools/fetch_pronunciations.py <enwikt-english-sounds.jsonl> <단어목록.txt> <출력 디렉터리>
    python3 tools/fetch_pronunciations.py --export <enwikt-english-sounds.jsonl> <단어목록.txt> <목록.tsv>
        고른 녹음 목록(word, url, 예비 url, 억양, Commons 제목)만 만든다. 큰 원본 파일 없이 받을 수 있게 저장소에 넣는다.
    python3 tools/fetch_pronunciations.py --list <목록.tsv> <출력 디렉터리>
        목록 파일대로 받는다(다른 세션에서 천천히 받을 때).
출력:
    <출력>/opus/<번호>.opus, <출력>/index.tsv (word, file, accent, commons_title), <출력>/attribution.tsv
"""
import concurrent.futures as cf
import json
import os
import re
import subprocess
import sys
import threading
import time
import urllib.parse
import urllib.request

UA = "OfflineKidsEnglishDictionary-builder/1.0 (open-source offline dictionary; build script)"
ACCENT_RANK = [
    ({"US", "General-American", "California", "Mid-Atlantic", "Texas", "New-York", "Inland-Northern-American"}, "US"),
    ({"Canada"}, "CA"),
    (set(), ""),
    ({"UK", "Received-Pronunciation", "Southern-England", "London", "England"}, "UK"),
    ({"Australia"}, "AU"),
]


def accent_of(tags):
    tags = set(tags)
    if not tags:
        return 2, ""
    for i, (names, label) in enumerate(ACCENT_RANK):
        if tags & names:
            return i, label
    return 5, "other"


def choose(sounds_path, wanted):
    best = {}
    with open(sounds_path, encoding="utf-8") as f:
        for line in f:
            e = json.loads(line)
            key = e["word"].lower()
            if key not in wanted:
                continue
            for s in e["sounds"]:
                # 캐시된 MP3 변환본이 원본보다 요청 제한이 덜해서 먼저 받는다.
                url = s.get("mp3_url") or s.get("ogg_url")
                alt = s.get("ogg_url") if s.get("mp3_url") else None
                if not url or not s.get("audio"):
                    continue
                rank, label = accent_of(s.get("tags", []))
                # 같은 억양이면 Wiktionary 전용 녹음(En-us-…)을 Lingua Libre보다 먼저.
                # 약하게 읽은 녹음(…unstressed)은 단어 하나로 들으면 다른 단어처럼 들려(the → "that") 맨 뒤로.
                name = s["audio"].lower()
                sub = (2 if "unstressed" in name or "weak" in name else 0) + (0 if name.startswith("en-") else 1)
                cand = (rank, sub, url, label, "File:" + s["audio"].replace("_", " "), alt)
                if key not in best or cand[:2] < best[key][:2]:
                    best[key] = cand
    return best


_pause_lock = threading.Lock()
_pause_until = [0.0]


def http_get(url, tries=4):
    """요청 제한(429)을 받으면 서버가 알려 준 시간(Retry-After)만큼 모든 작업을 멈췄다가 다시 시도한다."""
    for i in range(tries):
        with _pause_lock:
            wait = _pause_until[0] - time.time()
        if wait > 0:
            time.sleep(wait)
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read()
        except Exception as e:  # noqa: BLE001
            code = getattr(e, "code", None)
            if code == 404:
                return None
            if code == 429:
                retry = min(int(getattr(e, "headers", {}).get("Retry-After", "10") or 10), 30)
                with _pause_lock:
                    _pause_until[0] = max(_pause_until[0], time.time() + retry + 1)
            else:
                time.sleep(2 ** i)
    return None


FILTER = ("silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.05,"
          "areverse,silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.1,areverse,"
          "loudnorm=I=-18:TP=-2")


def convert(data, dst):
    p = subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-i", "pipe:0", "-af", FILTER, "-ac", "1", "-ar", "48000",
         "-c:a", "libopus", "-b:a", "20k", "-application", "voip", dst],
        input=data, capture_output=True,
    )
    return p.returncode == 0 and os.path.exists(dst) and os.path.getsize(dst) > 200


def fetch_attribution(titles, out_path):
    done = set()
    if os.path.exists(out_path):
        with open(out_path, encoding="utf-8") as f:
            done = {line.split("\t", 1)[0] for line in f}
    todo = [t for t in titles if t not in done]
    with open(out_path, "a", encoding="utf-8") as out:
        for i in range(0, len(todo), 50):
            batch = todo[i:i + 50]
            q = urllib.parse.urlencode({
                "action": "query", "format": "json", "prop": "imageinfo", "iiprop": "extmetadata",
                "iiextmetadatafilter": "Artist|LicenseShortName", "titles": "|".join(batch),
            })
            data = http_get("https://commons.wikimedia.org/w/api.php?" + q)
            if not data:
                continue
            res = json.loads(data).get("query", {})
            norm = {n["to"]: n["from"] for n in res.get("normalized", [])}
            for page in res.get("pages", {}).values():
                meta = (page.get("imageinfo") or [{}])[0].get("extmetadata", {})
                artist = re.sub(r"<[^>]+>", "", meta.get("Artist", {}).get("value", "")).strip()
                lic = meta.get("LicenseShortName", {}).get("value", "")
                title = norm.get(page.get("title"), page.get("title"))
                out.write(f"{title}\t{artist}\t{lic}\n")
            out.flush()
            time.sleep(0.5)


def export(sounds_path, words_path, list_path):
    order = [w.strip().lower() for w in open(words_path, encoding="utf-8") if w.strip()]
    best = choose(sounds_path, set(order))
    n = 0
    with open(list_path, "w", encoding="utf-8") as f:
        for w in dict.fromkeys(order):
            if w in best:
                _, _, url, label, title, alt = best[w]
                f.write(f"{w}\t{url}\t{alt or ''}\t{label}\t{title}\n")
                n += 1
    print(f"words {len(order)} with recording {n} -> {list_path}")


def load_list(list_path):
    items = []
    for line in open(list_path, encoding="utf-8"):
        p = line.rstrip("\n").split("\t")
        if len(p) == 5:
            w, url, alt, label, title = p
            items.append((w, (0, 0, url, label, title, alt or None)))
    return items


def main(sounds_path, words_path, out_dir, items=None):
    if items is None:
        # 단어 목록 파일의 순서(자주 쓰는 단어 먼저)대로 내려받는다.
        order = [w.strip().lower() for w in open(words_path, encoding="utf-8") if w.strip()]
        best = choose(sounds_path, set(order))
        items = [(w, best[w]) for w in dict.fromkeys(order) if w in best]
    print(f"words wanted {len(order)} with recording {len(items)}", flush=True)
    os.makedirs(os.path.join(out_dir, "opus"), exist_ok=True)

    att = threading.Thread(target=fetch_attribution,
                           args=([v[4] for _, v in items], os.path.join(out_dir, "attribution.tsv")))
    att.start()

    with open(os.path.join(out_dir, "index.tsv"), "w", encoding="utf-8") as idx:
        for n, (w, v) in enumerate(items):
            idx.write(f"{w}\t{n}.opus\t{v[3]}\t{v[4]}\n")

    lock = threading.Lock()
    stats = {"ok": 0, "skip": 0, "fail": 0}

    def work(n_item):
        n, (w, v) = n_item
        dst = os.path.join(out_dir, "opus", f"{n}.opus")
        if os.path.exists(dst):
            key = "skip"
        else:
            data = http_get(v[2])
            ok = bool(data) and convert(data, dst)
            if not ok and v[5]:
                data = http_get(v[5])
                ok = bool(data) and convert(data, dst)
            key = "ok" if ok else "fail"
        time.sleep(0.8)  # Wikimedia 서버에 부담을 주지 않도록 천천히
        with lock:
            stats[key] += 1
            total = sum(stats.values())
            if total % 200 == 0:
                print(f"{total}/{len(items)} {stats}", flush=True)

    with cf.ThreadPoolExecutor(max_workers=1) as ex:
        list(ex.map(work, enumerate(items)))
    att.join()
    print("done", stats, flush=True)


if __name__ == "__main__":
    if len(sys.argv) == 5 and sys.argv[1] == "--export":
        export(*sys.argv[2:])
    elif len(sys.argv) == 4 and sys.argv[1] == "--list":
        main(None, None, sys.argv[3], items=load_list(sys.argv[2]))
    elif len(sys.argv) == 4:
        main(*sys.argv[1:])
    else:
        sys.exit(__doc__)
