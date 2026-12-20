"""Read English Wiktionary JSONL from stdin; keep English words' IPA and audio file URLs."""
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
    snd = []
    for s in e.get("sounds", []):
        x = {k: s[k] for k in ("ipa", "audio", "ogg_url", "mp3_url", "tags", "raw_tags") if k in s}
        if "ipa" in x or "ogg_url" in x or "mp3_url" in x:
            snd.append(x)
    if snd:
        kept += 1
        out.write(json.dumps({"word": e["word"], "pos": e.get("pos"), "sounds": snd}, ensure_ascii=False) + "\n")
print(f"done read {n} kept {kept}", file=sys.stderr)
