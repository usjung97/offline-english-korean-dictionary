package kr.engdict.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kr.engdict.app.BuildConfig

private val SOURCES = listOf(
    "영어 Wiktionary · 한국어 Wiktionary" to "영한·한영 뜻, 발음기호, 예문. kaikki.org(Wiktextract) 추출본. CC BY-SA 3.0/4.0, Wiktionary 기여자.",
    "WordNet 3.0" to "영어 표제어, 활용형 표, 자동 번역의 원문. Copyright 2006 Princeton University. WordNet License.",
    "자동 번역 뜻" to "WordNet 뜻풀이를 M2M100 1.2B(Meta, MIT 라이선스) 모델로 번역. \"자동 번역\"으로 표시.",
    "cc-kedict" to "한영 사전. Masato Hagiwara 외. CC BY-SA 3.0.",
    "Kengdic" to "한영 사전 보충. Joe Speigle 외. MPL 2.0 / LGPL.",
    "Tatoeba" to "영·한 대역 예문. tatoeba.org. CC BY 2.0 FR.",
    "CMUdict" to "영어 발음기호 보충. Carnegie Mellon University. BSD 라이선스.",
    "발음 음성 (미리 녹음)" to "Kokoro-82M (hexgrad), 미국 남자 음성 am_adam. Apache 2.0.",
    "발음 음성 (기기 합성)" to "Piper 음성 en_US-joe-medium (CC0), sherpa-onnx (Apache 2.0)로 실행.",
    "글자 인식(OCR)" to "Google ML Kit Text Recognition (한국어 모델).",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("앱 정보 · 사전 출처") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("영어 단어사전 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge)
            Text(
                "인터넷 없이 동작하는 오픈소스 영한·한영 사전입니다. 광고와 데이터 수집이 없고, " +
                    "카메라 사진과 검색 기록은 기기 밖으로 나가지 않습니다.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("앱 코드: Apache License 2.0 · 사전 데이터: CC BY-SA 4.0", style = MaterialTheme.typography.bodyMedium)
            SOURCES.forEach { (name, desc) ->
                Column {
                    Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
