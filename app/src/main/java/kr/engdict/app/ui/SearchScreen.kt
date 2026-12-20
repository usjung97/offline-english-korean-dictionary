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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.IdiomHit
import kr.engdict.app.data.Script

/** 검색어를 넣는 방법. 사용해 보고 마음에 드는 방법을 고르면 다음에도 그 방법으로 열린다. */
enum class InputMethod(val label: String) {
    Keyboard("키보드"), OneChar("한 글자씩"), Word("단어 쓰기"), Voice("말하기")
}

private const val SEARCH_PREFS = "search"
private const val KEY_INPUT = "input_method"

/** 손글씨를 멈춘 뒤 자동으로 인식하기까지 기다리는 시간. 한글은 획이 많아 넉넉히 둔다. */
private const val CHAR_IDLE_MS = 1100L
private const val WORD_IDLE_MS = 1400L

@Composable
fun SearchScreen(vm: AppViewModel, onOpenWord: (String) -> Unit, onAbout: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(SEARCH_PREFS, Context.MODE_PRIVATE) }
    var method by rememberSaveable {
        mutableStateOf(runCatching { InputMethod.valueOf(prefs.getString(KEY_INPUT, null)!!) }.getOrDefault(InputMethod.Keyboard))
    }
    var text by rememberSaveable { mutableStateOf("") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var recognizing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    val recognizer = remember { runCatching { HandwritingRecognizer() }.getOrNull() }
    DisposableEffect(Unit) { onDispose { recognizer?.close() } }

    // 한 글자씩: 두 칸을 번갈아 쓴다. 옆 칸에 쓰기 시작하면 앞 칸을 바로 인식해 붙인다.
    val boxes = remember { listOf(Ink(), Ink()) }
    var activeBox by remember { mutableIntStateOf(0) }
    val wordInk = remember { Ink() }

    fun commitBox(i: Int) {
        val ink = boxes[i]
        if (ink.isEmpty || recognizer == null) return
        val strokes = ink.strokes.toList()
        ink.clear()
        recognizing = true
        scope.launch {
            val ch = runCatching { recognizer.recognize(strokes, singleChar = true) }.getOrDefault("")
            if (ch.isNotEmpty()) text += ch
            recognizing = false
        }
    }

    fun commitWord() {
        if (wordInk.isEmpty || recognizer == null) return
        val strokes = wordInk.strokes.toList()
        recognizing = true
        scope.launch {
            val w = runCatching { recognizer.recognize(strokes, singleChar = false) }.getOrDefault("")
            if (w.isNotEmpty()) { text = w; wordInk.clear() }
            recognizing = false
        }
    }

    // 손을 멈추면 자동으로 인식한다.
    LaunchedEffect(boxes[0].version, boxes[1].version, method) {
        if (method != InputMethod.OneChar) return@LaunchedEffect
        delay(CHAR_IDLE_MS)
        if (boxes[activeBox].current.isEmpty()) commitBox(activeBox) // 쓰는 도중이면 기다린다

    }
    LaunchedEffect(wordInk.version, method) {
        if (method != InputMethod.Word || wordInk.isEmpty) return@LaunchedEffect
        delay(WORD_IDLE_MS)
        if (wordInk.current.isEmpty()) commitWord()
    }

    // 결과 목록: 단어 또는 숙어. 두 단어 이상 넣으면 숙어 목록으로 바뀐다.
    var showIdioms by rememberSaveable { mutableStateOf(false) }
    var idioms by remember { mutableStateOf<List<IdiomHit>>(emptyList()) }
    LaunchedEffect(text) {
        if (text.trim().contains(' ')) showIdioms = true
        delay(120) // 타이핑 중 과도한 조회 방지
        suggestions = vm.suggestions(text)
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

    Column(modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            // 손글씨·말하기 모드에서는 화면 키보드가 손글씨 칸을 가리지 않도록 직접 입력을 막는다.
            readOnly = method != InputMethod.Keyboard,
            placeholder = { Text(if (method == InputMethod.Keyboard) "영어 또는 한글 단어 입력" else "아래에 쓰거나 말하면 여기에 나와요") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (text.isNotEmpty()) IconButton(onClick = { text = "" }) { Icon(Icons.Filled.Clear, "지우기") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (text.isNotBlank()) onOpenWord(text) }),
        )
        InputMethodRow(method, Modifier.padding(top = 8.dp)) {
            method = it
            prefs.edit().putString(KEY_INPUT, it.name).apply()
            if (it != InputMethod.Keyboard) focus.clearFocus()
        }

        when (method) {
            InputMethod.Keyboard -> if (text.isBlank()) {
                Text(
                    "영어 단어를 입력하면 한국어 뜻을, 한글 단어를 입력하면 영어 뜻을 보여 줘요.\n" +
                        "카메라 탭에서 책이나 간판의 단어를 비추면 바로 찾아 줘요. 인터넷 없이도 동작합니다.",
                    modifier = Modifier.padding(top = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onAbout, modifier = Modifier.padding(top = 8.dp)) { Text("앱 정보 · 사전 출처") }
            }
            InputMethod.OneChar -> OneCharPad(
                boxes = boxes,
                activeBox = activeBox,
                recognizing = recognizing,
                onStart = { i ->
                    if (i != activeBox) { commitBox(activeBox); activeBox = i }
                },
                onBackspace = { if (text.isNotEmpty()) text = text.dropLast(1) },
                onSpace = { if (text.isNotEmpty() && !text.endsWith(" ")) text += " " },
                onSearch = { commitBox(activeBox); if (text.isNotBlank()) onOpenWord(text) },
            )
            InputMethod.Word -> WordPad(
                ink = wordInk,
                recognizing = recognizing,
                onClear = { wordInk.clear() },
                onRecognize = { commitWord() },
                onSearch = { if (text.isNotBlank()) onOpenWord(text) },
            )
            InputMethod.Voice -> VoicePanel(onListen = ::listen)
        }

        if (text.isNotBlank() && !Script.isKorean(text)) {
            ResultKindRow(showIdioms, Modifier.padding(top = 8.dp)) { showIdioms = it }
        }
        if (showIdioms && text.isNotBlank() && !Script.isKorean(text)) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (idioms.isEmpty()) {
                    item {
                        Text(
                            "‘${text.trim()}’이(가) 들어간 숙어를 찾지 못했어요.",
                            Modifier.padding(vertical = 16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(idioms) { h ->
                    Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp)) { IdiomRow(h, onOpenWord) }
                    HorizontalDivider()
                }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(suggestions) { s ->
                Text(
                    s,
                    Modifier.fillMaxWidth().clickable { onOpenWord(s) }.padding(vertical = 14.dp, horizontal = 4.dp),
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
    onStart: (Int) -> Unit,
    onBackspace: () -> Unit,
    onSpace: () -> Unit,
    onSearch: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            boxes.forEachIndexed { i, ink ->
                HandwritingBox(
                    ink = ink,
                    guide = "${i + 1}",
                    active = i == activeBox,
                    modifier = Modifier.weight(1f).aspectRatio(1f),
                    onStrokeStart = { onStart(i) },
                )
            }
        }
        Text(
            if (recognizing) "읽는 중…" else "칸에 한 글자씩 쓰세요. 손을 멈추거나 옆 칸에 쓰기 시작하면 글자가 입력돼요.",
            Modifier.fillMaxWidth().padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            OutlinedButton(onClick = onBackspace, Modifier.weight(1f).height(48.dp), contentPadding = pad) {
                Icon(Icons.AutoMirrored.Filled.Backspace, null); Text(" 지우기", maxLines = 1)
            }
            OutlinedButton(onClick = onSpace, Modifier.weight(1f).height(48.dp), contentPadding = pad) { Text("띄어쓰기", maxLines = 1) }
            Button(onClick = onSearch, Modifier.weight(1f).height(48.dp), contentPadding = pad) { Text("찾기", maxLines = 1) }
        }
    }
}

@Composable
internal fun WordPad(
    ink: Ink,
    recognizing: Boolean,
    onClear: () -> Unit,
    onRecognize: () -> Unit,
    onSearch: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        HandwritingBox(
            ink = ink,
            guide = "여기에 단어를 통째로 쓰세요",
            active = true,
            modifier = Modifier.fillMaxWidth().height(180.dp),
        )
        Text(
            if (recognizing) "읽는 중…" else "손을 멈추면 자동으로 읽어요. 글씨를 크게, 한 줄로 쓰면 잘 읽혀요.",
            Modifier.fillMaxWidth().padding(top = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClear, Modifier.weight(1f).height(48.dp)) { Text("다시 쓰기") }
            FilledTonalButton(onClick = onRecognize, Modifier.weight(1f).height(48.dp)) { Text("읽기") }
            Button(onClick = onSearch, Modifier.weight(1f).height(48.dp)) { Text("찾기") }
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
