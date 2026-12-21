# 앱 서명 키

안드로이드는 **처음 설치한 APK와 같은 키로 서명한 APK만** 업데이트로 설치합니다.
키가 바뀌면 앱을 지우고 다시 설치해야 하고, 그때 단어장도 지워집니다. 그래서 키 파일을 잃어버리면 안 됩니다.

| 항목 | 값 |
|---|---|
| 키 파일 | `engdict.keystore` (git에 넣지 않음, 주인이 따로 보관) |
| 별칭(alias) | `androiddebugkey` |
| 비밀번호 | 안드로이드 디버그 키 기본값(`android`) |
| 인증서 SHA-256 | `D4:2D:41:E6:3F:9C:17:9D:BE:7B:80:39:B5:BE:02:D3:C3:56:25:F2:56:27:E1:63:2D:6F:CF:E1:ED:2A:DB:9B` |

v2.0부터 배포한 모든 APK가 이 키로 서명되어 있습니다. 처음 만든 작업 환경의 디버그 키를 그대로 배포 키로 쓰고 있어서
비밀번호가 널리 알려진 값입니다. 따라서 **키 파일 자체를 비밀로 지키는 것**이 중요합니다.
공개 저장소, 공개 릴리스, 채팅방 등에 올리지 마세요.

## 빌드할 때

1. 보관해 둔 `engdict.keystore`를 저장소의 `signing/` 폴더에 넣습니다(`signing/`은 .gitignore에 들어 있음).
2. `./gradlew assembleRelease`
3. 키가 없으면 빌드가 "배포용 서명 키가 없습니다"로 멈춥니다. 새 키로 잘못 서명되는 것을 막기 위해서입니다.

다른 위치의 키나 다른 비밀번호를 쓰려면 `local.properties`가 아니라 `~/.gradle/gradle.properties` 또는 환경 변수로 지정합니다.

```
engdict.keystore=/경로/engdict.keystore      # 또는 ENGDICT_KEYSTORE
engdict.storePassword=...                    # 또는 ENGDICT_STORE_PASSWORD
engdict.keyAlias=...                         # 또는 ENGDICT_KEY_ALIAS
engdict.keyPassword=...                      # 또는 ENGDICT_KEY_PASSWORD
```

## 확인

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk | grep SHA-256
```
위 표의 SHA-256과 같아야 합니다.
