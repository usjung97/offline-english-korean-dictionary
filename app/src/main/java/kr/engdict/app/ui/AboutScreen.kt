package kr.engdict.app.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.engdict.app.BuildConfig
import kr.engdict.app.data.OnlineDictionary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import kr.engdict.app.data.AppSettings
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow

private val SOURCES = listOf(
    "영어 Wiktionary · 한국어 Wiktionary" to "영한·한영 뜻, 발음기호, 예문. kaikki.org(Wiktextract) 추출본. Wiktionary 기여자. CC BY-SA 3.0/4.0.",
    "WordNet 3.0" to "영어 표제어, 활용형 표, 자동 번역의 원문. Copyright 2006 Princeton University. WordNet License.",
    "자동 번역 뜻" to "WordNet 뜻풀이를 M2M100 1.2B(Meta, MIT 라이선스) 모델로 번역. \"자동 번역\"으로 표시. WordNet License + CC BY-SA 4.0.",
    "한국어기초사전" to "한영 뜻(영어 대역어와 한국어 뜻풀이), 한국어 예문, 관용구·속담, 활용형. 국립국어원(krdict.korean.go.kr). CC BY-SA 2.0 KR.",
    "cc-kedict" to "한영 사전. Masato Hagiwara 외. CC BY-SA 3.0.",
    "Kengdic" to "한영 사전 보충. Joe Speigle 외. MPL 2.0. 원본: github.com/garfieldnate/kengdic",
    "Tatoeba" to "영·한 대역 예문. tatoeba.org 기여자. CC BY 2.0 FR.",
    "CMUdict" to "영어 발음기호 보충, 기기 내 음성 합성용 발음 표. Carnegie Mellon University. BSD-2-Clause.",
    "발음 음성 (미리 만듦)" to "Kokoro-82M v0.19(hexgrad), 미국 남자 목소리 am_adam으로 만든 79,127단어. Apache 2.0.",
    "발음 음성 (기기 합성)" to "Piper 형식 목소리 en_US-norman-medium(Bryce Beattie, LibriVox 녹음으로 학습). 퍼블릭 도메인.",
    "ONNX Runtime" to "기기에서 음성 모델을 실행. Microsoft. MIT 라이선스.",
    "글자 인식 (카메라·손글씨)" to "Google ML Kit Text Recognition(한국어 모델). Google ML Kit 이용약관(developers.google.com/ml-kit/terms).",
    "손글씨 인식 (Digital Ink)" to "Google ML Kit Digital Ink Recognition. 고를 때만 쓰고, 언어 모델은 처음 한 번 Google 서버에서 받습니다. Google ML Kit 이용약관.",
    "AndroidX · Jetpack Compose · CameraX · Kotlin" to "화면, 카메라, 코루틴 등 앱의 기본 라이브러리. Apache 2.0.",
)

/** 앱 안에 넣은 라이선스 전문(assets/licenses). */
private val LICENSE_FILES = listOf(
    "고지 전체 (NOTICE)" to "licenses/NOTICE.md",
    "Apache License 2.0 (앱 코드, AndroidX, Compose, Kotlin, Kokoro)" to "licenses/apache-2.0.txt",
    "MIT License (ONNX Runtime)" to "licenses/mit-onnxruntime.txt",
    "WordNet License" to "licenses/wordnet.txt",
    "CMUdict License (BSD-2-Clause)" to "licenses/cmudict.txt",
    "Creative Commons · MPL (사전 데이터)" to "licenses/data-licenses.txt",
    "SIL Open Font License 1.1 (Caveat 글꼴)" to "licenses/ofl-caveat.txt",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onDataPack: () -> Unit = {}, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<Pair<String, String>?>(null) }

    // 아래쪽 메인 메뉴의 "설정" 탭. 바깥 Scaffold가 메뉴 높이만큼 비워 주므로 여기서는 아래 여백을 더 넣지 않는다.
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { TopAppBar(title = { Text("설정") }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsSection()
            HorizontalDivider()
            Text("앱 정보 · 사전 출처", style = MaterialTheme.typography.titleMedium)
            Text("영어 단어사전 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge)
            val data = remember { kr.engdict.app.data.DataPack.installed(context) }
            Text(
                "사전 데이터 ${data?.version ?: "없음"}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onDataPack, modifier = Modifier.fillMaxWidth()) { Text("사전 데이터 업데이트 · 다른 휴대폰에 주기") }
            AppUpdateCard()
            Text(
                "인터넷 없이 동작하는 오픈소스 영한·한영 사전입니다. 광고와 데이터 수집이 없고, " +
                    "카메라 사진은 기기 밖으로 나가지 않습니다. 검색한 단어는 온라인 사전을 켰을 때 그 사전으로만 보내집니다. " +
                    "인터넷은 온라인 사전, 사전 데이터·손글씨 인식 모델(Digital Ink)을 " +
                    "받을 때와 앱 새 버전을 확인할 때만 씁니다.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "앱 코드: Apache License 2.0 · 사전 데이터: CC BY-SA 4.0\n" +
                    "소스와 사전 데이터: github.com/usjung97/offline-english-korean-dictionary",
                style = MaterialTheme.typography.bodyMedium,
            )
            SOURCES.forEach { (name, desc) ->
                Column {
                    Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            Text("라이선스 전문", style = MaterialTheme.typography.titleMedium)
            LICENSE_FILES.forEach { (title, path) ->
                OutlinedButton(
                    onClick = {
                        val body = runCatching { context.assets.open(path).bufferedReader().use { it.readText() } }
                            .getOrDefault("(파일을 열 수 없어요)")
                        shown = title to body
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(title) }
            }
        }
    }

    shown?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { shown = null },
            confirmButton = { TextButton(onClick = { shown = null }) { Text("닫기") } },
            title = { Text(title) },
            text = {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    Text(body, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp)
                }
            },
        )
    }
}

/** 고를 수 있는 설정들. 고르면 바로 적용되고 저장된다. */
@Composable
private fun SettingsSection() {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SettingChoice("첫 화면", "앱을 열면 처음 보이는 화면이에요. 뒤로가기를 누르면 이 화면으로 돌아와요.",
            AppSettings.StartScreen.entries, AppSettings.startScreen, { it.label }) { AppSettings.setStartScreen(context, it) }
        SettingChoice("카메라 기본 배율", "카메라를 켤 때의 배율이에요. 켠 뒤에도 두 손가락으로 늘이고 줄일 수 있어요. '마지막'은 지난번에 맞춘 배율로 켜요.",
            AppSettings.CameraZoom.entries, AppSettings.cameraZoom, { it.label }) { AppSettings.setCameraZoom(context, it) }
        SettingChoice("카메라 바깥 어둡게", "카메라 화면에서 노란 조준 칸 밖을 어둡게 해 칸 안의 글자가 잘 보이게 해요. 글자 인식에는 영향이 없어요.",
            AppSettings.CameraDim.entries, AppSettings.cameraDim, { it.label }) { AppSettings.setCameraDim(context, it) }
        SettingChoice("손글씨 읽는 시간", "손을 멈춘 뒤 글자를 읽기까지 기다리는 시간이에요. 천천히 쓰면 '느리게'를 고르세요.",
            AppSettings.HandwritingWait.entries, AppSettings.handwritingWait, { it.label }) { AppSettings.setHandwritingWait(context, it) }
        SettingChoice("화면 밝기", null,
            AppSettings.Theme.entries, AppSettings.theme, { it.label }) { AppSettings.setTheme(context, it) }
        OnlineSettings()
    }
}

/** 온라인 사전: 고르기, 못 찾은 단어 자동으로 열기, 연결 확인. */
@Composable
private fun OnlineSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var probing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var resultOk by remember { mutableStateOf(false) }
    SettingChoice(
        "온라인 사전",
        "사전 앱 안에서만 열리고 다른 인터넷 사이트로는 갈 수 없어요. '사용 안 함'이면 인터넷을 쓰지 않아요.",
        OnlineDictionary.Choice.entries, AppSettings.onlineDict, { it.label },
    ) { AppSettings.setOnlineDict(context, it); result = null }
    val provider = AppSettings.onlineProvider ?: return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("없는 단어는 온라인으로", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "오프라인 사전에 없는 단어·숙어는 ${provider.label} 사전을 바로 열어요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = AppSettings.autoOnline, onCheckedChange = { AppSettings.setAutoOnline(context, it) })
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = {
                probing = true
                result = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { OnlineDictionary.probe(provider) }
                    resultOk = r is OnlineDictionary.Probe.Ok
                    result = when (r) {
                        is OnlineDictionary.Probe.Ok -> "${provider.label} 사전에 연결돼요 (${"%.1f".format(r.millis / 1000.0)}초)"
                        OnlineDictionary.Probe.NoInternet -> "인터넷에 연결되어 있지 않아요"
                        is OnlineDictionary.Probe.Failed -> r.reason
                    }
                    probing = false
                }
            },
            enabled = !probing,
        ) { Text(if (probing) "확인 중…" else "연결 확인") }
        result?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = if (resultOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SettingChoice(title: String, help: String?, all: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            all.forEachIndexed { i, v ->
                SegmentedButton(
                    selected = v == selected,
                    onClick = { onSelect(v) },
                    shape = SegmentedButtonDefaults.itemShape(i, all.size),
                ) { Text(label(v), maxLines = 1) }
            }
        }
    }
}
