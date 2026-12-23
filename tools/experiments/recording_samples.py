import hashlib, os, re, subprocess, numpy as np, sherpa_onnx
SRC = '/home/user/EnglishDictionary/dict-sources/audio-kokoro/opus'
W = '/tmp/claude-0/s/116914674896/scratchpad/tts/sherpa-onnx-whisper-tiny.en'
MP3 = ['-c:a', 'libmp3lame', '-b:a', '160k']
os.makedirs('out', exist_ok=True)
rec = sherpa_onnx.OfflineRecognizer.from_whisper(encoder=W + '/tiny.en-encoder.onnx', decoder=W + '/tiny.en-decoder.onnx',
                                                 tokens=W + '/tiny.en-tokens.txt', language='en', task='transcribe', num_threads=4)
def mp3(src, dst): subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', src, '-ac', '1', '-ar', '48000'] + MP3 + [dst], check=True)
def hear(p):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', p, '-f', 'f32le', '-ac', '1', '-ar', '16000', '-'], capture_output=True).stdout
    a = np.concatenate([np.zeros(8000, np.float32), np.frombuffer(raw, np.float32), np.zeros(8000, np.float32)])
    s = rec.create_stream(); s.accept_waveform(16000, a); rec.decode_stream(s)
    return re.sub(r'[^a-z ]', '', s.result.text.lower()).strip(), len(raw) / 4 / 16000
ok = {'A': 0, 'W': 0}; n = 0
for line in open('rec/index.tsv', encoding='utf-8'):
    w, f, acc, title = line.rstrip('\n').split('\t')
    recf = os.path.join('rec/opus', f)
    kok = os.path.join(SRC, hashlib.sha1(w.encode()).hexdigest()[:16] + '.opus')
    if not os.path.exists(recf): continue
    n += 1
    row = []
    for tag, src in (('A_now', kok), ('W_recording', recf)):
        if not os.path.exists(src): row.append(f'{tag}: (없음)'); continue
        dst = f'out/{w}_{tag}.mp3'; mp3(src, dst); t, d = hear(dst)
        ok[tag[0]] += (w in t.split()); row.append(f'{tag}: {d:.2f}s "{t}"')
    print(f'{w:5}', ' | '.join(row), '|', title)
print('words', n, 'recognized', ok)
