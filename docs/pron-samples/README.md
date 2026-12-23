# 발음 비교 샘플 (할 일 16)

`pron-samples.zip`: 20단어 × 3가지 방법의 Kokoro(am_adam) 발음 mp3. 자세한 내용은 [../pronunciation-audio.md](../pronunciation-audio.md).

| 파일 이름 끝 | 방법 |
|---|---|
| `_A_now` | 지금 앱의 소리(단어만) |
| `_B_period` | 마침표를 붙여 만든 소리("apple.") |
| `_D_shown_ipa` | 화면 발음기호를 Kokoro에 직접 넣어 만든 소리 |

## 할 일 18 샘플: `pron-samples-18.zip`

28단어(짧은 단어 the, to, it, her, at, a, of, in, an 포함) × 3가지. 모두 앱에 들어가는 형식(Opus 20kbps)으로 만든 뒤 듣기 쉽게 mp3로 바꿨다(A는 지금 앱 파일 그대로).

| 파일 이름 끝 | 방법 |
|---|---|
| `_A_now` | 지금 앱의 소리 |
| `_R_tidy` | ① 지금 소리의 **끝만 다듬기**: 음량을 먼저 맞추고, 끝의 작은 꼬리(숨소리 '스')를 바짝 자른 뒤 마지막 0.06초를 서서히 줄임 |
| `_N_new` | ② **새로 만들기**: 같은 목소리로 다시 만들고 ①처럼 끝을 다듬음. 끝까지 읽지 못하고 잘리면 천천히(0.85배 → 0.75배)·마침표를 붙여 다시 만듦(the, it, at, of) |

만든 도구: `tools/experiments/tidy_audio_samples.py`
