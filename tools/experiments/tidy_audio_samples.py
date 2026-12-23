"""할 일 18 샘플: A(지금) / R(지금 소리의 끝만 다듬기) / N(새로 만들기: 짧은 단어는 천천히+마침표, 끝 다듬기)."""
import hashlib, io, os, subprocess, wave, sys
import numpy as np, sherpa_onnx
SRC = '/home/user/EnglishDictionary/dict-sources/audio-kokoro/opus'
M = '/tmp/claude-0/s/116914674896/scratchpad/tts/kokoro-en-v0_19'
WORDS = ['the', 'to', 'it', 'her', 'at', 'a', 'of', 'is', 'in', 'an',
         'apple', 'record', 'present', 'banana', 'water', 'comfortable', 'vegetable', 'island', 'often', 'read',
         'wednesday', 'february', 'schedule', 'tomato', 'either', 'library', 'interesting', 'photograph', 'photography', 'dictionary']
# 끝 다듬기: 음량을 먼저 맞추고, 끝의 작은 꼬리를 바짝 자른 뒤 마지막 60ms를 서서히 줄인다(숨소리 '스' 제거).
TIDY = ("loudnorm=I=-18:TP=-2,"
        "silenceremove=start_periods=1:start_threshold=-40dB:start_silence=0.03,"
        "areverse,silenceremove=start_periods=1:start_threshold=-38dB:start_silence=0.03,"
        "afade=t=in:d=0.06,areverse")
OLD = ("silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.05,"
       "areverse,silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.1,areverse,loudnorm=I=-18:TP=-2")

def ff(inp_bytes, af, out, codec):
    args = ['ffmpeg', '-v', 'error', '-y', '-i', 'pipe:0']
    if af: args += ['-af', af]
    args += ['-ac', '1', '-ar', '48000'] + codec + [out]
    subprocess.run(args, input=inp_bytes, check=True)

OPUS = ['-c:a', 'libopus', '-b:a', '20k', '-application', 'voip']
MP3 = ['-c:a', 'libmp3lame', '-b:a', '160k']

def as_app_then_mp3(raw_bytes, af, name):
    """앱에 들어가는 형식(Opus 20k)으로 만든 뒤 듣기 쉬운 mp3로 바꾼다."""
    ff(raw_bytes, af, 'tmp.opus', OPUS)
    ff(open('tmp.opus', 'rb').read(), None, f'out/{name}.mp3', MP3)
    return os.path.getsize('tmp.opus')

def wav(samples, sr):
    b = io.BytesIO()
    with wave.open(b, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes((np.clip(samples, -1, 1) * 32767).astype('<i2').tobytes())
    return b.getvalue()

def ends_cleanly(x, sr):
    """끝 50ms가 전체 최대 소리보다 30dB 이상 작아야 '끝까지 읽음'으로 본다(덜 읽고 잘린 것 걸러내기)."""
    thr = 10 ** (-60 / 20); idx = np.where(np.abs(x) > thr)[0]
    if len(idx) == 0: return False
    tail = x[max(0, idx[-1] - int(0.05 * sr)):idx[-1]]
    return np.sqrt((tail ** 2).mean()) < np.abs(x).max() * 10 ** (-30 / 20)

tts = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
    kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(model=M + '/model.onnx', voices=M + '/voices.bin', tokens=M + '/tokens.txt',
                                                   data_dir=M + '/espeak-ng-data'), num_threads=4)))
for w in WORDS:
    src = os.path.join(SRC, hashlib.sha1(w.encode()).hexdigest()[:16] + '.opus')
    if not os.path.exists(src):
        print(w, 'no stored sound, skip'); continue
    old = open(src, 'rb').read()
    ff(old, None, f'out/{w}_A_now.mp3', MP3)
    as_app_then_mp3(old, TIDY, f'{w}_R_tidy')  # ① 지금 소리의 끝만 다듬기
    # ② 새로 만들기: 단어만(A와 같은 방식). 끝이 잘렸으면 천천히 + 마침표로 다시.
    tries = [(w, 0.95), (w, 0.85), (w + '.', 0.85), (w + '.', 0.75)]
    for text, speed in tries:
        a = tts.generate(text, sid=5, speed=speed); x = np.array(a.samples, dtype=np.float32)
        if ends_cleanly(x, a.sample_rate): break
    as_app_then_mp3(wav(x, a.sample_rate), TIDY, f'{w}_N_new')
    dur = lambda p: float(subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', p], capture_output=True, text=True).stdout)
    print(f"{w:12} A {dur(f'out/{w}_A_now.mp3'):.2f}s  R {dur(f'out/{w}_R_tidy.mp3'):.2f}s  N {dur(f'out/{w}_N_new.mp3'):.2f}s  (N: '{text}' speed {speed})", flush=True)
os.remove('tmp.opus')
