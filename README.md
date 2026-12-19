# 영어 단어사전 (Android)

인터넷 없이 동작하는 안드로이드용 영어 단어사전입니다. 카메라로 책이나 간판의 단어를 찍으면 기기 안에서 OCR로 글자를 읽어 뜻을 보여 줍니다.

## 기능

| 탭 | 내용 |
|---|---|
| 검색 | 단어 입력과 자동완성, 뜻·품사·예문·유의어 |
| 카메라 | 사진을 찍고 사진 속 단어를 누르면 뜻을 보여 줌(두 손가락으로 확대 가능) |
| 단어장 | ☆로 저장한 단어 목록과 퀴즈 정답/오답 기록 |
| 퀴즈 | 단어장 단어로 4지선다 뜻 맞히기(자주 틀린 단어가 더 자주 나옴) |

* **오프라인**: 사전 데이터(WordNet 3.0, 표제어 147,306개)와 OCR 모델(ML Kit 내장형)이 APK 안에 들어 있어 설치 후 인터넷이 필요 없습니다.
* **온라인(선택)**: 인터넷이 되면 [Free Dictionary API](https://dictionaryapi.dev)에서 발음기호와 추가 예문을 가져와 함께 보여 줍니다.
* **활용형 처리**: `ran → run`, `mice → mouse`, `studies → study`, `dog's → dog`처럼 촬영된 단어를 기본형으로 찾아 줍니다.

## 설치

`dist/app-release.apk`를 휴대폰에 복사해 설치합니다. 설치할 때 "출처를 알 수 없는 앱" 허용이 필요합니다. 안드로이드 7.0(API 24) 이상의 ARM 휴대폰에서 동작하며 APK 크기는 약 33MB입니다.

> 이 APK는 디버그 키로 서명되어 있습니다. Play 스토어에 올리려면 직접 만든 서명 키로 다시 빌드해야 합니다.

## 빌드

```bash
# Android SDK 경로 지정
echo "sdk.dir=/path/to/Android/sdk" > local.properties
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew assembleDebug        # 에뮬레이터(x86)용 포함
```

사전 DB를 다시 만들려면:

```bash
curl -LO https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/wordnet.zip
unzip wordnet.zip
python3 tools/build_dictionary_db.py wordnet app/src/main/assets/dictionary.db
```

## 구조

```
app/src/main/java/kr/engdict/app/
  MainActivity.kt           하단 탭과 화면 전환
  AppViewModel.kt           검색·단어장·퀴즈 로직
  data/DictionaryRepository 내장 사전(SQLite) 조회와 기본형 찾기
  data/Morphy.kt            WordNet morphy 규칙(활용형 → 기본형)
  data/OnlineDictionary.kt  온라인 API(선택)
  data/WordbookRepository   단어장 저장
  ui/CameraScreen.kt        CameraX 촬영과 ML Kit OCR, 단어 선택
  ui/…                      검색·상세·단어장·퀴즈 화면
tools/build_dictionary_db.py  WordNet을 SQLite로 변환
```

## 라이선스 고지

WordNet 3.0 Copyright 2006 by Princeton University. All rights reserved. (WordNet License에 따라 사용)

## 사전 데이터 만들기 (v2 작업 중)

- `data/wordnet-definitions-ko.tsv`: WordNet 영어 뜻풀이 116,697개의 한국어 기계번역 (M2M100 1.2B, MIT). `tools/translate_definitions.py`로 생성했으며, 앱에서는 "자동 번역"으로 표시할 예정입니다.
- 원본 사전 데이터를 받는 방법과 출처는 `docs/requirements.md` 7장에 있습니다.
