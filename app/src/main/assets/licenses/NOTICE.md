# 고지 (NOTICE)

이 저장소와 앱(APK)에 들어 있는 제3자 구성요소와 그 라이선스입니다.
앱 안에서도 **검색 → 앱 정보 · 사전 출처**에서 같은 내용과 라이선스 전문을 볼 수 있습니다.

## 이 프로젝트
* 앱 코드와 도구 스크립트: Apache License 2.0 (`LICENSE`)
* 앱에 들어가는 사전 데이터(가공한 `dictionary.db`, `data/wordnet-definitions-ko.tsv`):
  CC BY-SA 4.0 — 아래 원본들을 합치고 고친 것입니다(Wiktionary·cc-kedict·한국어기초사전의 동일조건변경허락 조건).

## 사전 데이터
| 구성요소 | 저작권자 / 출처 | 라이선스 |
|---|---|---|
| 영어·한국어 Wiktionary (kaikki.org Wiktextract 추출본) | Wiktionary 기여자 | CC BY-SA 3.0 / 4.0 |
| 한국어기초사전 | 국립국어원, https://krdict.korean.go.kr (2026-12-19 내려받음) | CC BY-SA 2.0 KR |
| cc-kedict | Masato Hagiwara 외, https://github.com/mhagiwara/cc-kedict | CC BY-SA 3.0 |
| Kengdic | Joe Speigle 외, https://github.com/garfieldnate/kengdic | MPL 2.0 (Kengdic에서 온 항목의 원본은 위 주소에서 받을 수 있음) |
| WordNet 3.0 | Princeton University | WordNet License (전문: `app/src/main/assets/licenses/wordnet.txt`) |
| 자동 번역 뜻 | WordNet 뜻풀이를 M2M100 1.2B(Meta, MIT)로 번역 | WordNet License + CC BY-SA 4.0 |
| 숙어 (영어 약 3만, 한국어 약 400) | 영어 Wiktionary의 숙어·구동사·속담과 그 뜻풀이(일부 M2M100 번역), 한국어 Wiktionary의 관용구·속담 | CC BY-SA 3.0 / 4.0 |
| Tatoeba 예문 | Tatoeba 기여자, https://tatoeba.org | CC BY 2.0 FR |
| CMUdict (발음기호, 음성 합성용 발음 표) | Carnegie Mellon University | BSD-2-Clause (전문: `assets/licenses/cmudict.txt`) |

## 발음 음성
| 구성요소 | 저작권자 / 출처 | 라이선스 |
|---|---|---|
| 미리 만든 단어 발음 79,127개 | Kokoro-82M v0.19 (hexgrad), 목소리 am_adam으로 생성 | Apache 2.0 |
| 기기 내 합성 목소리 en_US-norman-medium | Bryce Beattie, LibriVox 녹음으로 학습, https://huggingface.co/rhasspy/piper-voices | 퍼블릭 도메인 |
| ONNX Runtime (음성 모델 실행) | Microsoft | MIT (전문: `assets/licenses/mit-onnxruntime.txt`) |

espeak-ng(GPL-3.0)와 sherpa-onnx는 v2.4부터 앱에 들어 있지 않습니다. espeak-ng는 앱을 만드는 컴퓨터에서
Kokoro로 발음 파일을 만들 때와, 발음 표를 비교·검증할 때만 쓰였고 앱과 함께 배포되지 않습니다.

## 라이브러리
| 구성요소 | 라이선스 |
|---|---|
| AndroidX (Activity, Core, Lifecycle, CameraX), Jetpack Compose, Material 3, Material Icons | Apache 2.0 |
| Kotlin 표준 라이브러리, kotlinx.coroutines | Apache 2.0 |
| Google ML Kit Text Recognition (한국어) — 글자 인식(카메라, 손글씨) | Google ML Kit 이용약관 https://developers.google.com/ml-kit/terms (무료, 소스 비공개) |
| Google ML Kit Digital Ink Recognition — 손글씨 인식(고를 때만). 언어 모델은 앱 안에 없고 처음 쓸 때 Google 서버에서 받음 | Google ML Kit 이용약관 https://developers.google.com/ml-kit/terms (무료, 소스 비공개) |
| Caveat 글꼴 (손글씨 칸의 흐린 예시 글자, 영문 부분만) — Copyright 2014 The Caveat Project Authors | SIL Open Font License 1.1 |

말하기 입력은 앱에 들어 있지 않은 휴대폰의 음성 인식 기능(예: Google 음성 인식)을 불러 쓰며, 그 기능에는 해당 제공자의 약관이 적용됩니다.
