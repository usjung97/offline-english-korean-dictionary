package kr.engdict.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import kr.engdict.app.data.AppSettings
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.IdiomHit

/**
 * 손글씨·말하기 입력 방법. 마지막으로 고른 방법으로 다음에도 열린다.
 * 키보드는 따로 고르지 않고, 어느 방법에서든 위의 검색창을 누르면 나온다.
 */
enum class InputMethod(val label: String) {
    OneChar("한 글자씩"), Word("단어 쓰기"), Voice("말하기")
}

private const val SEARCH_PREFS = "search"
private const val KEY_INPUT = "input_method"
private const val KEY_ENGINE = "handwriting_engine"

/** 손글씨를 멈춘 뒤 자동으로 인식하기까지 기다리는 기본 시간. 한글은 획이 많아 넉넉히 둔다. 설정에서 늘이거나 줄인다. */
private const val CHAR_IDLE_MS = 1100L
private const val WORD_IDLE_MS = 1400L

/** 예상 단어: 검색 화면 아래 목록과 "크게 보기" 목록에 보이는 최대 개수. */
private const val SUGGESTION_LIMIT = 50
private const val SUGGESTION_LIMIT_BIG = 300

@Composable
fun SearchScreen(
    vm: AppViewModel,
    onOpenWord: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** 테스트에서 가짜 인식기를 넣을 때만 쓴다. */
    engineOverride: HandwritingEngine? = null,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(SEARCH_PREFS, Context.MODE_PRIVATE) }
    var method by rememberSaveable {
        mutableStateOf(runCatching { InputMethod.valueOf(prefs.getString(KEY_INPUT, null)!!) }.getOrDefault(InputMethod.OneChar))
    }
    var text by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var recognizing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    // 손글씨 인식기: 사용자가 여러 인식기를 비교해 보고 고를 수 있다.
    var engineKind by rememberSaveable {
        // 앱 내장 인식기는 손으로 쓴 알파벳을 잘 못 읽어서 Digital Ink(자동)를 기본으로 한다.
        mutableStateOf(runCatching { HandwritingEngineKind.valueOf(prefs.getString(KEY_ENGINE, null)!!) }.getOrDefault(HandwritingEngineKind.InkAuto))
    }
    val modelReady = remember { mutableStateMapOf<String, Boolean>() }
    var downloading by remember { mutableStateOf(false) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    val missingModels = engineKind.needs.filter { modelReady[it] != true }
    val handwriting = method == InputMethod.OneChar || method == InputMethod.Word
    LaunchedEffect(engineKind, handwriting) {
        if (!handwriting || engineOverride != null) return@LaunchedEffect
        for (tag in engineKind.needs) {
            if (modelReady[tag] != true) modelReady[tag] = runCatching { DigitalInkModels.isDownloaded(tag) }.getOrDefault(false)
        }
    }
    // Digital Ink 모델을 아직 받지 않았으면(인터넷 없이 설치한 경우 등) 받을 때까지 앱 내장 인식기로 읽는다.
    val engine: HandwritingEngine? = remember(engineKind, missingModels.isEmpty(), handwriting) {
        when {
            engineOverride != null -> engineOverride
            !handwriting -> null
            engineKind == HandwritingEngineKind.Ocr || missingModels.isNotEmpty() -> runCatching { OcrHandwritingEngine() }.getOrNull()
            else -> runCatching { DigitalInkEngine(engineKind.needs) }.getOrNull()
        }
    }
    DisposableEffect(engine) { onDispose { if (engine !== engineOverride) engine?.close() } }
    fun downloadModels() {
        val tags = missingModels
        downloading = true
        downloadError = null
        scope.launch {
            for (tag in tags) {
                val ok = runCatching { DigitalInkModels.download(tag) }
                if (ok.isFailure) {
                    downloadError = "받지 못했어요. 인터넷 연결을 확인해 주세요. (${ok.exceptionOrNull()?.message ?: "오류"})"
                    break
                }
                modelReady[tag] = true
            }
            downloading = false
        }
    }

    // 손글씨로 넣은 마지막 글자(또는 단어)와 그 후보들. 후보를 누르면 마지막 글자를 바꾼다.
    var candidates by remember { mutableStateOf<List<String>>(emptyList()) }
    var lastCommit by remember { mutableStateOf("") }
    var hwMessage by remember { mutableStateOf<String?>(null) }

    // 한 글자씩: 두 칸을 번갈아 쓴다. 옆 칸에 쓰기 시작하면 앞 칸을 바로 인식해 붙인다.
    val boxes = remember { listOf(Ink(), Ink()) }
    var activeBox by remember { mutableIntStateOf(0) }
    val wordInk = remember { Ink() }

    fun commitBox(i: Int): Job? {
        val ink = boxes[i]
        if (ink.isEmpty) return null
        val eng = engine
        if (eng == null) { hwMessage = "먼저 위에서 인식기를 준비해 주세요."; ink.clear(); return null }
        val strokes = ink.strokes.toList()
        val area = ink.areaWidth to ink.areaHeight
        val before = text
        ink.clear()
        recognizing = true
        return scope.launch {
            val found = runCatching { eng.recognize(strokes, area, singleChar = true, preContext = before) }.getOrDefault(emptyList())
            if (found.isNotEmpty()) {
                text += found[0]
                lastCommit = found[0]
                candidates = found
                hwMessage = null
            } else {
                hwMessage = "${i + 1}번 칸의 글자를 읽지 못했어요. 다시 써 주세요."
            }
            recognizing = false
        }
    }

    fun commitWord(): Job? {
        if (wordInk.isEmpty) return null
        val eng = engine
        if (eng == null) { hwMessage = "먼저 위에서 인식기를 준비해 주세요."; return null }
        val strokes = wordInk.strokes.toList()
        val area = wordInk.areaWidth to wordInk.areaHeight
        recognizing = true
        return scope.launch {
            val found = runCatching { eng.recognize(strokes, area, singleChar = false, preContext = "") }.getOrDefault(emptyList())
            if (found.isNotEmpty()) {
                text = found[0]
                lastCommit = found[0]
                candidates = found
                hwMessage = null
                wordInk.clear()
            } else {
                hwMessage = "읽지 못했어요. 글씨를 조금 더 크게 써 보거나 '다시 쓰기'를 눌러 주세요."
            }
            recognizing = false
        }
    }

    // 손을 멈추면 자동으로 인식한다. 쓰는 도중(손가락이 닿아 있는 동안)에는 기다린다.
    LaunchedEffect(boxes[0].version, boxes[1].version, method) {
        if (method != InputMethod.OneChar) return@LaunchedEffect
        delay((CHAR_IDLE_MS * AppSettings.handwritingWait.factor).toLong())
        for (i in boxes.indices) if (boxes[i].current.isEmpty()) commitBox(i)
    }
    LaunchedEffect(wordInk.version, method) {
        if (method != InputMethod.Word || wordInk.isEmpty) return@LaunchedEffect
        delay((WORD_IDLE_MS * AppSettings.handwritingWait.factor).toLong())
        if (wordInk.current.isEmpty()) commitWord()
    }

    // 결과 목록: 단어 또는 숙어. 두 단어 이상 넣으면 숙어 목록으로 바뀐다.
    var showIdioms by rememberSaveable { mutableStateOf(false) }
    var idioms by remember { mutableStateOf<List<IdiomHit>>(emptyList()) }
    LaunchedEffect(text) {
        if (text.trim().contains(' ')) showIdioms = true
        delay(120) // 타이핑 중 과도한 조회 방지
        suggestions = vm.suggestions(text, limit = SUGGESTION_LIMIT)
    }
    LaunchedEffect(text, showIdioms) {
        idioms = if (showIdioms && text.isNotBlank()) { delay(150); vm.searchIdioms(text) } else emptyList()
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!said.isNullOrBlank()) text = said.trim().trimEnd('.', '?', '!')
        }
    }
    fun listen(language: String) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (language.startsWith("en")) "영어 단어를 말하세요" else "한국어 단어를 말하세요")
        try {
            voiceLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "이 휴대폰에서는 음성 입력을 쓸 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }

    // 예상 단어 "크게 보기": 손글씨 칸을 잠시 가리고 목록만 크게 보여 준다. 돌아가면 쓰던 그대로다.
    var bigList by rememberSaveable { mutableStateOf(false) }
    if (bigList && text.isNotBlank()) {
        var all by remember { mutableStateOf(suggestions) }
        LaunchedEffect(text) { all = vm.suggestions(text, limit = SUGGESTION_LIMIT_BIG) }
        BackHandler { bigList = false }
        BigSuggestionList(prefix = text, words = all, onOpenWord = onOpenWord, onClose = { bigList = false }, modifier = modifier)
        return
    }

    Column(modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().testTag("query"),
            singleLine = true,
            // 누르면 어느 입력 방법에서든 화면 키보드가 나온다. 손글씨 칸에 쓰기 시작하면 키보드는 내려간다.
            // 안내 문구가 두 줄로 넘어가면 글자를 넣을 때 칸 높이가 바뀌어 화면이 움직이므로 한 줄로 둔다.
            placeholder = { Text("여기에 입력", maxLines = 1) },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Clear, "지우기") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (text.isNotBlank()) onOpenWord(text) }),
        )
        InputMethodRow(method, Modifier.padding(top = 6.dp)) {
            method = it
            prefs.edit().putString(KEY_INPUT, it.name).apply()
            focus.clearFocus()
        }

        when (method) {
            InputMethod.OneChar, InputMethod.Word -> {
                EngineRow(engineKind, Modifier.padding(top = 4.dp)) {
                    engineKind = it
                    prefs.edit().putString(KEY_ENGINE, it.name).apply()
                    downloadError = null
                    hwMessage = null
                }
                if (engineOverride == null && missingModels.isNotEmpty()) {
                    ModelDownloadCard(
                        checking = missingModels.any { it !in modelReady },
                        downloading = downloading,
                        error = downloadError,
                        onDownload = ::downloadModels,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (method == InputMethod.OneChar) {
                    OneCharPad(
                        boxes = boxes,
                        activeBox = activeBox,
                        recognizing = recognizing,
                        message = hwMessage,
                        candidates = candidates,
                        current = lastCommit,
                        onPick = { c -> text = CandidateText.replaceLast(text, lastCommit, c); lastCommit = c },
                        onStart = { i ->
                            focus.clearFocus()
                            hwMessage = null
                            if (i != activeBox) { commitBox(activeBox); activeBox = i }
                        },
                        onBackspace = {
                            if (text.isNotEmpty()) text = text.dropLast(1)
                            candidates = emptyList(); lastCommit = ""
                        },
                        onSpace = { if (text.isNotEmpty() && !text.endsWith(" ")) text += " "; candidates = emptyList() },
                        onSearch = {
                            scope.launch {
                                boxes.indices.mapNotNull { commitBox(it) }.forEach { it.join() }
                                if (text.isNotBlank()) onOpenWord(text)
                            }
                        },
                    )
                } else {
                    WordPad(
                        ink = wordInk,
                        recognizing = recognizing,
                        message = hwMessage,
                        candidates = candidates,
                        current = lastCommit,
                        onPick = { c -> text = CandidateText.replaceLast(text, lastCommit, c); lastCommit = c },
                        onStart = { focus.clearFocus(); hwMessage = null },
                        onClear = { wordInk.clear(); hwMessage = null },
                        onRecognize = { commitWord() },
                        onSearch = {
                            scope.launch {
                                commitWord()?.join()
                                if (text.isNotBlank()) onOpenWord(text)
                            }
                        },
                    )
                }
            }
            InputMethod.Voice -> VoicePanel(onListen = ::listen)
        }

        if (text.isNotBlank()) {
            ResultKindRow(showIdioms, Modifier.padding(top = 2.dp)) { showIdioms = it }
        }
        if (showIdioms && text.isNotBlank()) {
            val idiomState = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize().verticalScrollbar(idiomState), state = idiomState) {
                if (idioms.isEmpty()) {
                    item {
                        Text(
                            "‘${text.trim()}’이(가) 들어간 숙어를 찾지 못했어요.",
                            Modifier.padding(vertical = 16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OnlineSearchButton(text)
                    }
                }
                items(idioms) { h ->
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) { IdiomRow(h, onOpenWord) }
                    HorizontalDivider()
                }
            }
            return@Column
        }
        if (suggestions.isNotEmpty() && text.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(
                    "예상 단어",
                    Modifier.weight(1f).padding(start = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { focus.clearFocus(); bigList = true }, modifier = Modifier.height(36.dp).testTag("bigListOpen")) {
                    Icon(Icons.Filled.OpenInFull, null, Modifier.size(16.dp)); Text(" 크게 보기")
                }
            }
        }
        val listState = rememberLazyListState()
        LaunchedEffect(suggestions) { listState.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxSize().verticalScrollbar(listState), state = listState) {
            if (suggestions.isEmpty() && text.isNotBlank() && !recognizing) {
                item {
                    Text(
                        "‘${text.trim()}’(으)로 시작하는 단어가 없어요.",
                        Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OnlineSearchButton(text)
                }
            }
            items(suggestions) { s ->
                Text(
                    s,
                    Modifier.fillMaxWidth().clickable { onOpenWord(s) }.padding(vertical = 12.dp, horizontal = 4.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                HorizontalDivider()
            }
        }
    }
}

/** 검색 결과 종류: 단어 / 숙어. */
@Composable
internal fun ResultKindRow(idioms: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !idioms, onClick = { onChange(false) }, label = { Text("단어") })
        FilterChip(selected = idioms, onClick = { onChange(true) }, label = { Text("숙어") })
        if (idioms) {
            Text(
                "단어 하나를 넣으면 그 단어가 들어간 숙어를 모두 보여 줘요",
                Modifier.align(androidx.compose.ui.Alignment.CenterVertically),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InputMethodRow(selected: InputMethod, modifier: Modifier = Modifier, onSelect: (InputMethod) -> Unit) {
    val all = InputMethod.entries
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        all.forEachIndexed { i, m ->
            SegmentedButton(
                selected = m == selected,
                onClick = { onSelect(m) },
                shape = SegmentedButtonDefaults.itemShape(i, all.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) { Text(m.label, maxLines = 1) }
        }
    }
}

@Composable
internal fun OneCharPad(
    boxes: List<Ink>,
    activeBox: Int,
    recognizing: Boolean,
    message: String?,
    candidates: List<String>,
    current: String,
    onPick: (String) -> Unit,
    onStart: (Int) -> Unit,
    onBackspace: () -> Unit,
    onSpace: () -> Unit,
    onSearch: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            boxes.forEachIndexed { i, ink ->
                HandwritingBox(
                    ink = ink,
                    guide = "${i + 1}",
                    active = i == activeBox,
                    sample = ONE_CHAR_SAMPLES[i % ONE_CHAR_SAMPLES.size],
                    // 한글은 받침까지 쓰도록 세로로 조금 길게 둔다(가로:세로 = 4:5).
                    modifier = Modifier.weight(1f).aspectRatio(0.8f).testTag("hwbox$i"),
                    onStrokeStart = { onStart(i) },
                )
            }
        }
        PadStatus(recognizing, message, candidates, current, onPick, "한 칸에 한 글자씩. 손을 멈추거나 옆 칸에 쓰면 입력돼요.")
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            OutlinedButton(onClick = onBackspace, Modifier.weight(1f).height(44.dp), contentPadding = pad) {
                Icon(Icons.AutoMirrored.Filled.Backspace, null); Text(" 지우기", maxLines = 1)
            }
            OutlinedButton(onClick = onSpace, Modifier.weight(1f).height(44.dp), contentPadding = pad) { Text("띄어쓰기", maxLines = 1) }
            Button(onClick = onSearch, Modifier.weight(1f).height(44.dp), contentPadding = pad) { Text("찾기", maxLines = 1) }
        }
    }
}

@Composable
internal fun WordPad(
    ink: Ink,
    recognizing: Boolean,
    message: String?,
    candidates: List<String>,
    current: String,
    onPick: (String) -> Unit,
    onStart: () -> Unit,
    onClear: () -> Unit,
    onRecognize: () -> Unit,
    onSearch: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        HandwritingBox(
            ink = ink,
            guide = "단어를 통째로 쓰세요",
            active = true,
            modifier = Modifier.fillMaxWidth().height(160.dp).testTag("hwword"),
            sample = WORD_SAMPLE,
            onStrokeStart = onStart,
        )
        PadStatus(recognizing, message, candidates, current, onPick, "손을 멈추면 자동으로 읽어요. 크게, 한 줄로 쓰세요.")
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClear, Modifier.weight(1f).height(44.dp)) { Text("다시 쓰기") }
            FilledTonalButton(onClick = onRecognize, Modifier.weight(1f).height(44.dp)) { Text("읽기") }
            Button(onClick = onSearch, Modifier.weight(1f).height(44.dp)) { Text("찾기") }
        }
    }
}

@Composable
internal fun VoicePanel(onListen: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onListen("en-US") }, Modifier.weight(1f).height(64.dp)) {
                Icon(Icons.Filled.Mic, null); Text(" 영어로 말하기")
            }
            Button(onClick = { onListen("ko-KR") }, Modifier.weight(1f).height(64.dp)) {
                Icon(Icons.Filled.Mic, null); Text(" 한국어로 말하기")
            }
        }
        Text(
            "휴대폰의 음성 인식을 사용해요. 인터넷이 없을 때는 휴대폰에 해당 언어의 오프라인 음성 인식이 " +
                "설치되어 있어야 해요(설정 → 음성 입력에서 받을 수 있어요).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 손글씨 인식기 고르기. 네 개가 한 줄에 다 보이도록 나눈 버튼으로 둔다(자동·영어·한글은 Digital Ink). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EngineRow(selected: HandwritingEngineKind, modifier: Modifier = Modifier, onSelect: (HandwritingEngineKind) -> Unit) {
    val all = HandwritingEngineKind.entries
    Row(modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(
            "인식기",
            Modifier.padding(end = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SingleChoiceSegmentedButtonRow(Modifier.weight(1f).height(36.dp)) {
            all.forEachIndexed { i, k ->
                SegmentedButton(
                    selected = k == selected,
                    onClick = { onSelect(k) },
                    shape = SegmentedButtonDefaults.itemShape(i, all.size),
                    icon = {},
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) { Text(k.label, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
internal fun ModelDownloadCard(
    checking: Boolean,
    downloading: Boolean,
    error: String?,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (checking) "인식 모델을 확인하는 중…"
                else "Digital Ink 손글씨 모델을 받으면 영어도 잘 읽어요(언어마다 약 20MB, 받은 뒤에는 인터넷 없이 동작). " +
                    "받기 전에는 앱 내장 인식기로 읽어요.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (!checking) {
                Button(onClick = onDownload, enabled = !downloading, modifier = Modifier.fillMaxWidth()) {
                    if (downloading) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("  받는 중…")
                    } else {
                        Text("모델 받기 (Wi-Fi 권장)")
                    }
                }
            }
        }
    }
}

/** 손글씨 칸의 흐린 예시 글자(왼쪽 칸, 오른쪽 칸)와 단어 쓰기 칸의 예시 단어. */
private val ONE_CHAR_SAMPLES = listOf("a", "b")
private const val WORD_SAMPLE = "apple"

/**
 * 손글씨 칸 바로 아래 한 줄: 읽는 중 / 안내·오류 / 인식 후보.
 * 후보가 있으면 안내 문구 대신 후보 글자만 보여 준다(누르면 마지막 글자를 바꾼다). 높이를 고정해 화면이 흔들리지 않게 한다.
 */
@Composable
internal fun PadStatus(
    recognizing: Boolean,
    message: String?,
    candidates: List<String>,
    current: String,
    onPick: (String) -> Unit,
    hint: String,
) {
    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
        when {
            recognizing || message != null || candidates.size < 2 -> Text(
                when {
                    recognizing -> "읽는 중…"
                    message != null -> message
                    else -> hint
                },
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = if (message != null && !recognizing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            else -> CandidateRow(candidates, current, onPick = onPick)
        }
    }
}

/** 인식 후보. 첫 후보가 틀렸을 때 눌러서 바꾼다. "다른 후보" 같은 설명 없이 글자만 보여 준다. */
@Composable
internal fun CandidateRow(candidates: List<String>, current: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("candidates"),
        horizontalArrangement = Arrangement.spacedBy(6.dp, androidx.compose.ui.Alignment.CenterHorizontally),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        candidates.forEach { c ->
            FilterChip(selected = c == current, onClick = { onPick(c) }, label = { Text(c, maxLines = 1) })
        }
    }
}

/** 예상 단어를 화면 가득 크게 보여 준다. 찾는 단어가 없으면 "돌아가기"나 뒤로가기로 쓰던 화면으로 돌아간다. */
@Composable
internal fun BigSuggestionList(
    prefix: String,
    words: List<String>,
    onOpenWord: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("bigListClose")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "돌아가기")
            }
            Text(
                "‘${prefix.trim()}’(으)로 시작하는 단어 ${words.size}${if (words.size >= SUGGESTION_LIMIT_BIG) "+" else ""}개",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
        }
        val state = rememberLazyListState()
        LazyColumn(Modifier.weight(1f).fillMaxWidth().verticalScrollbar(state), state = state) {
            items(words) { w ->
                Text(
                    w,
                    Modifier.fillMaxWidth().clickable { onOpenWord(w) }.padding(vertical = 14.dp, horizontal = 12.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
                HorizontalDivider()
            }
        }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp).padding(top = 6.dp)) {
            Text("찾는 단어가 없어요 · 돌아가기")
        }
    }
}
