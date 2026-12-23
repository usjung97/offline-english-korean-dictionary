# 영어 단어사전 (Android)

인터넷 없이 동작하는 안드로이드용 **영한·한영 단어사전**입니다. 초등 고학년~중학생이 쓰기 좋게 한국어 뜻을 중심으로 보여 주고, 카메라를 책에 비추면 조준선 안의 단어(영어·한글)를 기기 안에서 읽어 바로 뜻을 보여 줍니다.

## 기능

| 탭 | 내용 |
|---|---|
| 검색 | 영어나 한글을 입력하면 자동으로 영→한/한→영을 고름. 자동완성, 철자 교정("혹시 receive?") |
| 카메라 | 앱을 열면 바로 시작. 노란 칸에 단어를 맞추면 아래 카드에 뜻이 나옴. 자동/영→한/한→영 선택, 칸을 누르면 다시 읽기, 길게 눌러 위아래로 옮기기, 멈추기·플래시·확대 |
| 검색 | 손글씨(한 글자씩 / 단어 통째로), 말하기로 입력. 검색창을 누르면 언제든 키보드. 손글씨 칸에 흐린 예시 글자. 손글씨 인식기 고르기(Digital Ink 자동·영어·한글이 기본, 모델을 받기 전에는 앱 내장), 인식 후보 고르기(칸 아래 글자만 표시). 예상 단어 크게 보기. 결과를 단어 / 숙어로 바꿔 보기 |
| 단어 화면 | 발음기호의 강세 음절 표시(1차: 굵게·밑줄, 2차: 굵게)와 강세 모양(○●○). 뜻·예문의 단어를 길게 눌렀다 떼면 그 단어 사전으로 이동(한글은 활용형도 찾음), 길게 누른 채 끌면 여러 단어 선택 → 사전 찾기(숙어)·복사. 이동 기록 20단계, 두 번 누르면 카메라·검색으로 |
| 온라인 사전 | 설정에서 고르면(기본: 사용 안 함) 단어 화면의 [온라인] 버튼으로 네이버 영어사전을 앱 안에서 보기. 오프라인에 없는 단어·숙어는 바로 열기(설정), 검색·카메라에서는 [네이버 사전에서 찾기], 카메라 카드 별표 옆 [온라인사전]. 인터넷이 없으면 버튼이 회색. 사전 밖 이동·광고·추적은 모두 막음(허용 주소는 `data/NaverDictionary.kt`) |
| 설정 | 첫 화면(카메라 / 검색), 카메라 기본 배율(1~3배, 마지막 배율), 카메라 바깥 어둡게(끔~진하게), 손글씨 읽는 시간, 화면 밝기, 온라인 사전과 연결 확인. 사전 데이터·앱 업데이트, 앱 정보·사전 출처 |
| 단어장 | ☆로 저장한 단어. 모두·영→한·한→영으로 나눠 보기, 최근 추가순·오래된 순·ABC·가나다순 정렬, 퀴즈 정답/오답 기록 |
| 퀴즈 | 단어장 영어 단어로 4지선다 한국어 뜻 맞히기(자주 틀린 단어가 더 자주 나옴) |

* **오프라인**: 사전 찾기, 카메라 글자 인식, 발음은 인터넷 없이 동작합니다. 온라인 사전은 설정에서 켰을 때만 쓰고, 그때 찾는 단어가 네이버로 보내집니다. 인터넷은 처음에 사전 데이터 묶음과 (고를 경우) 손글씨 인식 모델(Digital Ink)을 받을 때만 씁니다. 광고와 데이터 수집은 없습니다.
* **앱과 사전 데이터를 따로 배포**: 앱(APK, 약 25MB)은 자주 바뀌고 사전 데이터(약 290MB)는 가끔 바뀌므로 둘을 나눴습니다. 앱만 업데이트하면 사전을 다시 받지 않습니다. 자세한 내용은 [docs/data-pack.md](docs/data-pack.md).
* **영→한**: 영어 표제어 137,496개. 사람이 만든 뜻(Wiktionary)을 먼저 보여 주고, 없으면 WordNet 뜻풀이를 기계번역한 뜻을 "자동 번역" 표시와 함께 보여 줍니다.
* **한→영**: 한국어 표제어 약 14만 개. 국립국어원 한국어기초사전의 뜻(영어 대역어 + 한국어 뜻풀이)을 먼저 보여 줍니다. `학교에서 → 학교`, `먹었다 → 먹다`, `예뻐요 → 예쁘다`처럼 조사와 어미를 떼고 찾습니다.
* **활용형**: `ran → run`, `mice → mouse`, `studied → study`.
* **숙어**: 영어 숙어·구동사·속담 약 3만 개(`looked forward to → look forward to`, `made up my mind → make up one's mind`)와 한국어 관용구·속담 약 3,100개(`발이 넓어서 → 발이 넓다`). 단어 화면에 그 단어가 들어간 숙어 목록이 나오고, 카메라는 조준한 단어가 든 줄에서 숙어를 찾아 함께 보여 줍니다.
* **발음**: 발음기호(IPA)와 🔊 발음 듣기. 자주 쓰는 단어 약 7.9만 개는 미리 만든 음성(Kokoro, 미국 남자)이, 나머지 단어와 예문은 휴대폰에서 바로 합성한 음성(Norman, 미국 남자, 퍼블릭 도메인)이 나옵니다.

## 설치

1. GitHub Releases에서 앱을 휴대폰에 내려받아 설치합니다("출처를 알 수 없는 앱" 허용 필요). 안드로이드 7.0(API 24) 이상 ARM 휴대폰용입니다. 파일은 64비트 휴대폰용 `engdict-v…-arm64.apk`(약 26MB) 하나입니다. "앱이 설치되지 않았습니다"가 나오면 32비트 휴대폰이라 지금은 지원하지 않습니다(v4.0의 `-arm32.apk`는 마지막 32비트용). 모든 버전이 같은 키로 서명되어 있어 지우지 않고 덮어 설치하면 단어장이 남습니다([docs/signing.md](docs/signing.md)).
2. 앱을 처음 열면 사전 데이터를 받는 화면이 나옵니다. **인터넷으로 받기**를 누르면 GitHub Releases의 가장 최근 사전 데이터(`engdict-data-s1-….zip`, 약 290MB)를 받아 설치합니다. 미리 받아 둔 zip 파일이 있으면 **내려받은 파일에서 가져오기**로 고릅니다.
3. 사전 데이터가 새로 나오면 **설정** 탭 → **사전 데이터 업데이트 · 다른 휴대폰에 주기**에서 받습니다. 같은 화면에서 설치된 사전 데이터를 zip으로 묶어 다른 휴대폰에 보내거나(Quick Share 등) 파일로 저장할 수 있습니다.
4. 앱 새 버전은 **설정** 탭 → **앱 업데이트**에서 확인·설치합니다(v3.3부터). 하루 한 번 자동으로 확인해 새 버전이 있으면 알려 줍니다. 처음 한 번은 "이 출처 허용"을 켜야 하고, 설치 버튼은 매번 직접 누릅니다. 앱 릴리스는 태그가 숫자 네 자리(`v0.1.1.1`)이고, `engdict-v<버전>-arm64.apk`가 붙어 있고, Pre-release가 아니어야 업데이트 대상이 됩니다.

### 버전 규칙 (0.1.1.1부터)

| 변화 | 올리는 자리 | 예 |
|---|---|---|
| 버그 수정, 작은 기능 수정·추가 | 넷째 | 0.1.1.1 → 0.1.1.2 |
| 큰 기능 수정·추가 | 셋째 | 0.1.1.2 → 0.1.2.0 |
| 대대적인 변화 | 둘째 | 0.1.2.0 → 0.2.0.0 |

그 전의 앱 릴리스(v2.x~v4.0)는 옛 번호입니다. 0.1.1.1은 v4.0과 같은 앱에 번호만 새로 붙인 것이고, 앱 안 업데이트는 네 자리 태그만 보므로 옛 릴리스를 고르지 않습니다. v4.0 이하가 설치된 휴대폰은 0.1.1.1을 한 번 직접 설치해야 합니다(옛 앱은 0.1.1.1을 더 낮은 버전으로 봅니다). 덮어 설치하면 단어장은 남습니다.
5. Google 백업에는 단어장과 설정만 들어갑니다. 새 휴대폰으로 복원하면 사전 데이터는 다시 받아야 합니다.

릴리스 APK를 빌드하려면 보관해 둔 서명 키를 `signing/engdict.keystore`에 넣어야 합니다([docs/signing.md](docs/signing.md)).

## 빌드

사전 데이터(사전 DB, 발음 묶음, 음성 모델)는 git에 넣지 않고 `datapack/files/`에 만듭니다. 앱만 고칠 때는 GitHub Releases의 사전 데이터 zip을 `datapack/files/`에 풀면 테스트를 돌릴 수 있습니다. 데이터를 새로 만드는 순서는 아래와 같고, 원본 데이터를 받는 곳은 `docs/requirements.md` 7장, 배포 방법은 `docs/data-pack.md`에 있습니다.

```bash
# 0) Android SDK 경로
echo "sdk.dir=/path/to/Android/sdk" > local.properties

# 1) 사전 DB (원본 데이터는 dict-sources/ 아래에 둠)
python3 tools/build_dictionary.py <wordnet 폴더> datapack/files/dictionary.db

# 2) 발음: Kokoro로 단어 음성을 만들고 묶음 파일로 합침
python3 tools/generate_tts_audio.py <kokoro-en-v0_19 폴더> dict-sources/kokoro_words.txt dict-sources/audio-kokoro
python3 tools/pack_audio.py datapack/files/dictionary.db datapack/files/audio.bin --kokoro dict-sources/audio-kokoro

# 3) 기기 내 합성: 발음 표(CMUdict → IPA)와 Norman 음성 모델(퍼블릭 도메인)
python3 tools/add_phonemes.py datapack/files/dictionary.db
# 숙어: 영어 Wiktionary 전체 추출본(kaikki.org)에서 숙어를 뽑고, 뜻풀이를 번역해 넣은 뒤 찾기 표를 만든다
python3 tools/extract_en_idioms.py dict-sources/wiktionary/enwikt-english-full.jsonl.gz data/en-idioms.tsv
python3 tools/extract_ko_idioms.py dict-sources/wiktionary data/en-idioms.tsv data/ko-idioms.tsv
#   (번역: tools/translate_lines.py, 결과는 data/*-glosses-*.tsv 로 저장소에 들어 있음)
python3 tools/add_idiom_entries.py datapack/files/dictionary.db data
python3 tools/add_idioms.py datapack/files/dictionary.db
# 한국어기초사전(국립국어원 "사전 내려받기" JSON zip, Releases의 source-krdict에 올려 둠)
python3 -I tools/add_krdict.py datapack/files/dictionary.db dict-sources/krdict/krdict.zip
for f in en_US-norman-medium.onnx en_US-norman-medium.onnx.json; do
  curl -L -o datapack/files/tts/$f \
    https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/norman/medium/$f
done

# 4) 사전 데이터 묶음(zip)과 pack.json
python3 tools/make_data_pack.py datapack/files dist --version 2026.12.20

./gradlew testDebugUnitTest    # datapack/files의 실제 사전 DB로 검색 테스트, 화면 그림(app/build/screenshots/) 포함
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk (사전 데이터 없음)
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
  ui/…                         검색·단어·단어장·퀴즈·설정 화면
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
* 들어 있는 제3자 데이터·라이브러리·음성 모델과 각 라이선스는 [`NOTICE.md`](NOTICE.md)에 정리했습니다. 앱의 **설정** 탭(앱 정보 · 사전 출처)에서도 라이선스 전문을 볼 수 있습니다.
* 앱에는 GPL 구성요소가 들어 있지 않습니다(v2.4부터 espeak-ng·sherpa-onnx 제외).
