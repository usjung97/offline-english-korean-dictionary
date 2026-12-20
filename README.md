# 영어 단어사전 (Android)

인터넷 없이 동작하는 안드로이드용 **영한·한영 단어사전**입니다. 초등 고학년~중학생이 쓰기 좋게 한국어 뜻을 중심으로 보여 주고, 카메라를 책에 비추면 조준선 안의 단어(영어·한글)를 기기 안에서 읽어 바로 뜻을 보여 줍니다.

## 기능

| 탭 | 내용 |
|---|---|
| 검색 | 영어나 한글을 입력하면 자동으로 영→한/한→영을 고름. 자동완성, 철자 교정("혹시 receive?") |
| 카메라 | 앱을 열면 바로 시작. 노란 칸에 단어를 맞추면 아래 카드에 뜻이 나옴. 자동/영→한/한→영 선택, 칸을 누르면 다시 읽기, 길게 눌러 위아래로 옮기기, 멈추기·플래시·확대 |
| 검색 | 키보드, 손글씨(한 글자씩 / 단어 통째로), 말하기로 입력. 결과를 단어 / 숙어로 바꿔 보기 |
| 단어장 | ☆로 저장한 단어. 모두·영→한·한→영으로 나눠 보기, 최근 추가순·오래된 순·ABC·가나다순 정렬, 퀴즈 정답/오답 기록 |
| 퀴즈 | 단어장 영어 단어로 4지선다 한국어 뜻 맞히기(자주 틀린 단어가 더 자주 나옴) |

* **완전 오프라인**: 사전, OCR 모델, 발음 음성이 모두 APK 안에 들어 있어 인터넷 권한 자체가 없습니다. 광고와 데이터 수집도 없습니다.
* **영→한**: 영어 표제어 137,496개. 사람이 만든 뜻(Wiktionary)을 먼저 보여 주고, 없으면 WordNet 뜻풀이를 기계번역한 뜻을 "자동 번역" 표시와 함께 보여 줍니다.
* **한→영**: 한국어 표제어 121,788개. `학교에서 → 학교`, `먹었다 → 먹다`, `예뻐요 → 예쁘다`처럼 조사와 어미를 떼고 찾습니다.
* **활용형**: `ran → run`, `mice → mouse`, `studied → study`.
* **숙어**: 영어 숙어·구동사·속담 약 3만 개(`looked forward to → look forward to`, `made up my mind → make up one's mind`)와 한국어 관용구·속담 약 400개(`발이 넓어서 → 발이 넓다`). 단어 화면에 그 단어가 들어간 숙어 목록이 나오고, 카메라는 조준한 단어가 든 줄에서 숙어를 찾아 함께 보여 줍니다.
* **발음**: 발음기호(IPA)와 🔊 발음 듣기. 자주 쓰는 단어 약 7.9만 개는 미리 만든 음성(Kokoro, 미국 남자)이, 나머지 단어와 예문은 휴대폰에서 바로 합성한 음성(Norman, 미국 남자, 퍼블릭 도메인)이 나옵니다.

## 설치

GitHub Releases의 `app-release.apk`를 휴대폰에 내려받아 설치합니다("출처를 알 수 없는 앱" 허용 필요). 안드로이드 7.0(API 24) 이상 ARM 휴대폰용이며 APK는 약 380MB입니다(발음 음성 79,127단어 포함). 디버그 키로 서명되어 있습니다.

## 빌드

용량이 큰 생성 파일(사전 DB, 발음 묶음, 음성 모델, 음성 엔진 라이브러리)은 git에 넣지 않습니다. 아래 순서로 만든 뒤 빌드합니다. 원본 데이터를 받는 곳은 `docs/requirements.md` 7장에 있습니다.

```bash
# 0) Android SDK 경로
echo "sdk.dir=/path/to/Android/sdk" > local.properties

# 1) 사전 DB (원본 데이터는 dict-sources/ 아래에 둠)
python3 tools/build_dictionary.py <wordnet 폴더> app/src/main/assets/dictionary.db

# 2) 발음: Kokoro로 단어 음성을 만들고 묶음 파일로 합침
python3 tools/generate_tts_audio.py <kokoro-en-v0_19 폴더> dict-sources/kokoro_words.txt dict-sources/audio-kokoro
python3 tools/pack_audio.py app/src/main/assets/dictionary.db app/src/main/assets/audio.bin --kokoro dict-sources/audio-kokoro

# 3) 기기 내 합성: 발음 표(CMUdict → IPA)와 Norman 음성 모델(퍼블릭 도메인)
python3 tools/add_phonemes.py app/src/main/assets/dictionary.db
# 숙어: 영어 Wiktionary 전체 추출본(kaikki.org)에서 숙어를 뽑고, 뜻풀이를 번역해 넣은 뒤 찾기 표를 만든다
python3 tools/extract_en_idioms.py dict-sources/wiktionary/enwikt-english-full.jsonl.gz data/en-idioms.tsv
python3 tools/extract_ko_idioms.py dict-sources/wiktionary data/en-idioms.tsv data/ko-idioms.tsv
#   (번역: tools/translate_lines.py, 결과는 data/*-glosses-*.tsv 로 저장소에 들어 있음)
python3 tools/add_idiom_entries.py app/src/main/assets/dictionary.db data
python3 tools/add_idioms.py app/src/main/assets/dictionary.db
for f in en_US-norman-medium.onnx en_US-norman-medium.onnx.json; do
  curl -L -o app/src/main/assets/tts/$f \
    https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/norman/medium/$f
done

./gradlew testDebugUnitTest    # 실제 사전 DB 검색 테스트, 카메라 화면 그림(app/build/screenshots/) 포함
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
```

## 구조

```
app/src/main/java/kr/engdict/app/
  MainActivity.kt              하단 탭과 화면 전환
  AppViewModel.kt              검색·단어장·퀴즈·발음 로직
  data/DictionaryRepository    내장 사전(SQLite) 조회: 언어 판별, 기본형, 자동완성, 철자 교정
  data/Morphy.kt               영어 활용형 → 기본형 규칙
  data/KoreanStemmer.kt        한국어 조사·복수 접미사 떼기
  data/SpellCorrector.kt       철자 교정(편집 거리)
  data/WordbookRepository      단어장 저장
  audio/PronunciationPlayer    묶음 발음 재생, 없으면 Norman 음성으로 합성
  audio/Phonemizer, PiperVoice 발음기호 변환(espeak-ng 없이)과 ONNX Runtime 실행
  ui/CameraScreen.kt           CameraX + ML Kit 한국어 OCR(실시간 조준)
  ui/WordTracker.kt            실시간 인식 결과를 모아 단어 확정
  ui/…                         검색·단어·단어장·퀴즈·앱 정보 화면
tools/
  build_dictionary.py          여러 사전을 합쳐 SQLite 사전 DB 생성
  translate_definitions.py     WordNet 뜻풀이 기계번역(M2M100 1.2B)
  generate_tts_audio.py        Kokoro로 단어 발음 파일 생성
  pack_audio.py                발음 파일을 audio.bin으로 묶고 DB에 위치 기록
  fetch_pronunciations.py      (선택) Wikimedia 원어민 녹음 받기
data/wordnet-definitions-ko.tsv  WordNet 뜻풀이 116,697개의 한국어 기계번역
docs/requirements.md          요구사항과 데이터 조사
```

## 라이선스

* 코드: Apache License 2.0 (`LICENSE`)
* 사전 데이터(가공한 DB, 기계번역 파일): CC BY-SA 4.0
* 들어 있는 제3자 데이터·라이브러리·음성 모델과 각 라이선스는 [`NOTICE.md`](NOTICE.md)에 정리했습니다. 앱 안의 "앱 정보 · 사전 출처" 화면에서도 라이선스 전문을 볼 수 있습니다.
* 앱에는 GPL 구성요소가 들어 있지 않습니다(v2.4부터 espeak-ng·sherpa-onnx 제외).
