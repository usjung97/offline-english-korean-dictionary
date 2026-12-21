# 앱 서명 키

안드로이드는 **처음 설치한 APK와 같은 키로 서명한 APK만** 업데이트로 설치합니다.
키가 바뀌면 앱을 지우고 다시 설치해야 하고, 그때 단어장도 지워집니다. 그래서 키 파일을 잃어버리면 안 됩니다.

| 항목 | 값 |
|---|---|
| 키 파일 | `engdict.keystore` (이 저장소에는 넣지 않음) |
| 보관 위치 | 주인의 비공개 저장소 `usjung97/engdict-signing` (Private, 주인만 접근 가능) |
| 별칭(alias) | `androiddebugkey` |
| 비밀번호 | 안드로이드 디버그 키 기본값(`android`) |
| 인증서 SHA-256 | `D4:2D:41:E6:3F:9C:17:9D:BE:7B:80:39:B5:BE:02:D3:C3:56:25:F2:56:27:E1:63:2D:6F:CF:E1:ED:2A:DB:9B` |

v2.0부터 배포한 모든 APK가 이 키로 서명되어 있습니다. 처음 만든 작업 환경의 디버그 키를 그대로 배포 키로 쓰고 있어서
비밀번호가 널리 알려진 값입니다. 따라서 **키 파일 자체를 비밀로 지키는 것**이 중요합니다.
공개 저장소, 공개 릴리스, 채팅방 등에 올리지 마세요.

## 빌드할 때

1. 비공개 저장소에서 키를 가져와 이 저장소의 `signing/` 폴더에 넣습니다(`signing/`은 .gitignore에 들어 있음).
   ```bash
   git clone https://github.com/usjung97/engdict-signing
   mkdir -p signing && cp engdict-signing/engdict.keystore signing/
   ```
   비공개 저장소라 주인 계정(또는 주인이 허락한 작업 환경)에서만 받을 수 있습니다.
2. `./gradlew assembleRelease`
3. 키가 없으면 빌드가 "배포용 서명 키가 없습니다"로 멈춥니다. 새 키로 잘못 서명되는 것을 막기 위해서입니다.

다른 위치의 키나 다른 비밀번호를 쓰려면 `local.properties`가 아니라 `~/.gradle/gradle.properties` 또는 환경 변수로 지정합니다.

```
engdict.keystore=/경로/engdict.keystore      # 또는 ENGDICT_KEYSTORE
engdict.storePassword=...                    # 또는 ENGDICT_STORE_PASSWORD
engdict.keyAlias=...                         # 또는 ENGDICT_KEY_ALIAS
engdict.keyPassword=...                      # 또는 ENGDICT_KEY_PASSWORD
```

## APK에서 키를 꺼낼 수 있나요?

없습니다. APK에는 **인증서(공개 정보)**만 들어 있고, 서명에 쓰는 **비밀 키**는 들어 있지 않습니다.
그래서 키 파일을 잃어버리면 새로 만들 수 없습니다. 비공개 저장소 외에 다른 곳에도 예비 복사본을 두세요.

## 확인

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk | grep SHA-256
```
위 표의 SHA-256과 같아야 합니다.
