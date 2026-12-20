#!/usr/bin/env python3
"""원어민 녹음이 없는 단어의 발음을 Kokoro(미국 남자 am_adam, Apache 2.0)로 미리 만들어 Opus로 저장한다.

준비:
    pip install "sherpa-onnx==1.12.40"
    kokoro-en-v0_19 모델: https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models
사용법:
    python3 tools/generate_tts_audio.py <kokoro 모델 디렉터리> <단어목록.txt> <출력 디렉터리> [작업번호 작업수]
출력:
    <출력>/opus/<단어 sha1 앞 16자>.opus, 이미 있는 파일은 건너뛴다.
"""
import hashlib
import io
import os
import subprocess
import sys
import wave

import numpy as np
import sherpa_onnx

SPEAKER_AM_ADAM = 5
FILTER = ("silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.05,"
          "areverse,silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.1,areverse,"
          "loudnorm=I=-18:TP=-2")


def file_name(word):
    return hashlib.sha1(word.encode("utf-8")).hexdigest()[:16] + ".opus"


def main(model_dir, words_path, out_dir, part=0, parts=1):
    part, parts = int(part), int(parts)
    os.makedirs(os.path.join(out_dir, "opus"), exist_ok=True)
    words = [w.strip() for w in open(words_path, encoding="utf-8") if w.strip()]
    words = [w for i, w in enumerate(words) if i % parts == part]
    cfg = sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        kokoro=sherpa_onnx.OfflineTtsKokoroModelConfig(
            model=os.path.join(model_dir, os.environ.get("KOKORO_MODEL", "model.onnx")), voices=os.path.join(model_dir, "voices.bin"),
            tokens=os.path.join(model_dir, "tokens.txt"), data_dir=os.path.join(model_dir, "espeak-ng-data")),
        num_threads=int(os.environ.get("TTS_THREADS", "2"))))
    tts = sherpa_onnx.OfflineTts(cfg)
    done = 0
    for n, w in enumerate(words):
        dst = os.path.join(out_dir, "opus", file_name(w))
        if os.path.exists(dst):
            continue
        audio = tts.generate(w, sid=SPEAKER_AM_ADAM, speed=0.95)
        if not len(audio.samples):
            continue
        buf = io.BytesIO()
        with wave.open(buf, "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(audio.sample_rate)
            wf.writeframes((np.clip(np.array(audio.samples), -1, 1) * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "pipe:0", "-af", FILTER, "-ac", "1", "-ar", "48000",
                        "-c:a", "libopus", "-b:a", "20k", "-application", "voip", dst],
                       input=buf.getvalue(), check=False)
        done += 1
        if done % 200 == 0:
            print(f"part {part}: {n + 1}/{len(words)}", flush=True)
    print(f"part {part}: done", flush=True)


if __name__ == "__main__":
    if len(sys.argv) not in (4, 6):
        sys.exit(__doc__)
    main(*sys.argv[1:])
