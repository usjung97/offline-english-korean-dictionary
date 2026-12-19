"""Read English Wiktionary JSONL from stdin; keep English entries' Korean translations only."""
import json, sys
out = open(sys.argv[1], "w", encoding="utf-8")
n = kept = 0
for line in sys.stdin:
    n += 1
    try:
        e = json.loads(line)
    except Exception:
        continue
    if e.get("lang_code") != "en":
        continue
    tr = [t for t in e.get("translations", []) if t.get("lang_code") == "ko" or t.get("code") == "ko"]
    for s in e.get("senses", []):
        tr += [dict(t, sense=t.get("sense") or (s.get("glosses") or [""])[0]) for t in s.get("translations", []) if t.get("lang_code") == "ko" or t.get("code") == "ko"]
    if tr:
        kept += 1
        out.write(json.dumps({"word": e.get("word"), "pos": e.get("pos"),
                              "sounds": [x for x in e.get("sounds", []) if "ipa" in x][:3],
                              "translations": tr}, ensure_ascii=False) + "\n")
    if n % 200000 == 0:
        print(f"read {n} kept {kept}", file=sys.stderr, flush=True)
print(f"done read {n} kept {kept}", file=sys.stderr)
