# 사전 데이터 묶음 (앱과 따로 배포)

앱(APK)과 사전 데이터를 따로 배포합니다. 앱은 자주 고치고 사전 데이터는 만드는 데 시간이 오래 걸리므로,
두 작업을 다른 세션에서 따로 진행할 수 있습니다.

| | 앱 | 사전 데이터 |
|---|---|---|
| 파일 | `engdict-v<버전>-arm64.apk` (약 26MB), `engdict-v<버전>-arm32.apk` (약 23MB) | `engdict-data-s<형식>-<버전>.zip` (약 290MB) |
| 릴리스 태그 | `v3.0`, `v3.1` … | `data-2026.12.20`, `data-2027.01.15` … |
| 만드는 곳 | `./gradlew assembleRelease` | `tools/make_data_pack.py` |
| 휴대폰에서 | APK 설치(위에 덮어쓰기) | 앱이 처음 실행될 때 받음 / 설정 → 사전 데이터 업데이트 |

## 묶음의 구성

zip 안에 다음 파일이 들어 있습니다. 경로는 zip 안의 경로이자 저장소의 `datapack/files/` 아래 경로입니다.

| 파일 | 내용 | 만드는 도구 |
|---|---|---|
| `dictionary.db` | 사전 SQLite DB(표 구조는 아래) | `tools/build_dictionary.py`, `add_phonemes.py`, `add_idiom_entries.py`, `add_idioms.py`, `add_krdict.py`(한국어기초사전, 마지막에), `pack_audio.py`(audio 위치 열) |
| `audio.bin` | 단어 발음 Opus 파일을 이어 붙인 것. 위치는 `en_words.audio_off/audio_len` | `tools/pack_audio.py` |
| `tts/en_US-norman-medium.onnx`, `.onnx.json` | 휴대폰에서 바로 합성하는 Norman 음성(퍼블릭 도메인) | README "빌드" 3)의 curl |
| `pack.json` | 묶음 버전, 형식 번호, 파일마다 크기와 SHA-256 | `tools/make_data_pack.py` |

앱은 zip을 내부 저장소 `files/data/`에 풀고, `pack.json`의 크기와 SHA-256이 모두 맞을 때만 씁니다.
사전을 쓰는 도중에 받은 새 묶음은 `files/data.new/`에 풀어 두었다가 앱을 다시 시작할 때 바꿉니다.

## 형식 번호(schema)

앱의 `DataPack.SCHEMA`(app/src/main/java/kr/engdict/app/data/DataPack.kt)와 zip 이름의 `s<번호>`가 같아야 앱이 그 묶음을 받습니다.

* **올리지 않아도 되는 경우**: 단어·뜻·숙어·발음을 더하거나 고치기만 할 때(표와 열은 그대로). 대부분의 데이터 작업이 여기에 해당합니다.
  새 묶음을 올리면 예전 앱도 그대로 받아 씁니다.
* **올려야 하는 경우**: 앱 코드가 읽는 표·열을 바꾸거나 없앨 때, 필수 파일을 바꿀 때.
  이때는 앱의 `DataPack.SCHEMA`도 같이 올리고, 새 앱과 새 묶음을 함께 릴리스합니다.
  예전 앱은 계속 예전 형식의 묶음(`s1`)을 받으므로 예전 묶음 릴리스는 지우지 않습니다.
* 표나 열을 **더하기만** 하는 것은 예전 앱이 무시하므로 올리지 않아도 됩니다.

### 앱이 읽는 표(형식 1)

`meta`, `en_words`(id, word, ipa, audio_off, audio_len …), `en_senses`(word_id, pos, ko, src, rank …), `en_examples`, `en_exceptions`,
`ko_words`, `ko_senses`, `ko_examples`, `ko_forms`, `en_phon`(word, ph), `en_idioms`(word_id, phrase, norm, n, quality),
`ko_idioms`(word_id, phrase, key, pos), `attribution`.
정확한 열은 `sqlite3 datapack/files/dictionary.db .schema`와 `DictionaryRepository.kt`의 SQL을 보세요.
`en_senses.src`/`ko_senses.src`가 `mt`로 시작하면 앱에 "자동 번역"으로 표시됩니다.

## 데이터 작업 세션에서 할 일

1. 저장소를 받고, 지난 사전 데이터 zip을 GitHub Releases에서 받아 `datapack/files/`에 풉니다.
   ```bash
   mkdir -p datapack/files && unzip -o engdict-data-s1-<버전>.zip -d datapack/files
   ```
   (처음부터 다시 만들 때는 README "빌드"의 1)~3)을 따릅니다. 원본 데이터는 `docs/requirements.md` 7장.)
2. `tools/`의 스크립트로 `datapack/files/dictionary.db` 등을 고칩니다. 원본 데이터(`dict-sources/`)와 큰 중간 파일은 git에 넣지 않고,
   번역 결과처럼 다시 만들기 어려운 작은 결과물은 `data/`에 넣어 커밋합니다.
3. 앱의 테스트로 확인합니다. 단위 테스트는 `datapack/files/`를 바로 읽습니다.
   ```bash
   ./gradlew testDebugUnitTest
   ```
4. 묶음을 만듭니다. 버전은 날짜로 하고, 같은 날 두 번이면 `.2`를 붙입니다.
   ```bash
   python3 tools/make_data_pack.py datapack/files dist --version 2027.01.15
   ```
5. GitHub에서 **Releases → Draft a new release**(또는 Create a new release):
   * 태그: `data-2027.01.15` (반드시 `data-`로 시작)
   * 제목: `사전 데이터 2027.01.15`
   * 파일: `dist/engdict-data-s1-2027.01.15.zip` 첨부
   * Release label은 아무것이나 괜찮습니다. 앱은 올린 순서나 Latest·Pre-release 표시와 상관없이 파일 이름의 버전이 가장 높은 묶음을 받습니다. 저장소 첫 화면의 "Latest"를 앱 릴리스로 두고 싶으면 사전 데이터는 **Pre-release**로 올립니다.
6. 휴대폰에서 **설정** 탭 → **사전 데이터 업데이트** → 받기 → 다시 시작.

## 앱이 묶음을 찾는 방법

`https://api.github.com/repos/usjung97/offline-english-korean-dictionary/releases`에서 최근 릴리스부터 보면서,
초안(draft)이 아니고 태그가 `data-`로 시작하며 파일 이름이 `engdict-data-s<앱의 형식 번호>-<버전>.zip`인 파일 중 버전이 가장 높은 것을 받습니다(최대 250개 릴리스까지 봅니다).
받는 도중 끊기면 다시 눌렀을 때 이어 받습니다. 인터넷이 느리면 브라우저로 zip을 받은 뒤 **내려받은 파일에서 가져오기**로 넣어도 됩니다.
