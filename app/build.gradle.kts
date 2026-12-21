plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "kr.engdict.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "kr.engdict.app"
        // 버전 규칙(0.1.1.1부터): 넷째 자리 = 버그 수정·작은 기능, 셋째 = 큰 기능, 둘째 = 대대적인 변화.
        // versionCode는 안드로이드가 업데이트를 판단하는 숫자라 버전을 올릴 때마다 1씩 늘린다(4.0이 15였다).
        minSdk = 24
        targetSdk = 35
        versionCode = 17
        versionName = "0.1.2.0"
    }

    // 배포용 서명 키. 지금까지 배포한 모든 APK를 서명한 키로, 이 키가 바뀌면 설치된 앱을 업데이트할 수 없다.
    // 키 파일은 git에 넣지 않고 signing/engdict.keystore에 둔다(docs/signing.md).
    val releaseKeystore = rootProject.file(
        (project.findProperty("engdict.keystore") as String?) ?: System.getenv("ENGDICT_KEYSTORE") ?: "signing/engdict.keystore",
    )
    signingConfigs {
        create("engdict") {
            storeFile = releaseKeystore
            storePassword = (project.findProperty("engdict.storePassword") as String?) ?: System.getenv("ENGDICT_STORE_PASSWORD") ?: "android"
            keyAlias = (project.findProperty("engdict.keyAlias") as String?) ?: System.getenv("ENGDICT_KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = (project.findProperty("engdict.keyPassword") as String?) ?: System.getenv("ENGDICT_KEY_PASSWORD") ?: "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("engdict")
        }
    }
    // 64비트 ARM 휴대폰용 APK 하나만 만든다(v4.1부터). 32비트 라이브러리를 빼면 APK가 거의 반으로 준다.
    // 배포 파일 이름은 engdict-v<버전>-arm64.apk. 32비트 휴대폰은 앱 안 업데이트가 이 파일을 고르지 않는다(AppUpdate.abiTag).
    // 32비트 휴대폰이 생기면 여기에 "armeabi-v7a"를 다시 넣고 splits로 나누면 된다.
    defaultConfig { ndk { abiFilters += listOf("arm64-v8a") } }
    packaging {
        // 네이티브 라이브러리(.so)를 APK 안에서 압축한다. 받는 크기가 절반 이하로 줄고, 설치할 때 풀린다.
        jniLibs { useLegacyPackaging = true }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    androidResources {
        // 발음 묶음 파일은 압축하지 않아야 MediaPlayer가 APK 안의 구간을 바로 읽을 수 있다.
        noCompress += listOf("bin", "onnx")
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // 단위 테스트는 사전 데이터 묶음을 내부 저장소에 풀지 않고 저장소의 datapack/files를 바로 읽는다.
        unitTests.all { it.systemProperty("engdict.datadir", rootProject.file("datapack/files").absolutePath) }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // 카메라
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // OCR: 한글+영어를 읽는 한국어 모델, APK에 포함된(bundled) 버전 → 설치 직후부터 인터넷 없이 동작
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:digital-ink-recognition:19.0.0")

    // 기기 내 음성 합성: Piper 형식의 Norman 음성 모델을 ONNX Runtime(MIT)으로 직접 실행
    // (espeak-ng(GPL-3.0)가 들어 있는 sherpa-onnx는 쓰지 않는다)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    // 화면 그림 확인용(Robolectric 네이티브 그래픽으로 Compose 화면을 이미지로 저장)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("androidx.test:core:1.6.1")
}

// 서명 키 없이 배포용 APK를 만들면(새 키로 서명되면) 설치된 앱을 업데이트할 수 없으므로 빌드를 멈춘다.
tasks.matching { it.name == "packageRelease" || it.name == "validateSigningRelease" }.configureEach {
    doFirst {
        val ks = android.signingConfigs.getByName("engdict").storeFile
        if (ks == null || !ks.exists()) {
            throw GradleException("배포용 서명 키가 없습니다: $ks\n보관해 둔 engdict.keystore를 signing/ 폴더에 넣어 주세요(docs/signing.md).")
        }
    }
}
