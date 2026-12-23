package kr.engdict.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.TextButton
import kr.engdict.app.data.IdiomHit
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.EnglishEntry
import kr.engdict.app.data.KoreanEntry
import kr.engdict.app.data.LookupResult
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import kr.engdict.app.data.OnlineDictionary
import kr.engdict.app.data.AppSettings
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import kr.engdict.app.data.posLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordDetailScreen(
    vm: AppViewModel,
    word: String,
    onBack: () -> Unit,
    onOpenWord: (String) -> Unit,
    /** 뒤로 가면 보일 단어. 다른 단어에서 이동해 왔을 때 "← apple"처럼 보여 준다. */
    backLabel: String? = null,
    /** 두 번 누르면 단어 화면을 모두 닫고 카메라·검색으로 돌아간다. */
    onHome: () -> Unit = onBack,
    /** 처음부터 온라인 사전으로 연다(검색·카메라의 "온라인 사전에서 찾기"). */
    startOnline: Boolean = false,
) {
    val result by produceState<LookupResult?>(null, word) { value = vm.lookup(word) }

    // 온라인 사전: 설정에서 켰을 때만. 인터넷이 없으면 버튼은 회색으로 누를 수 없다.
    val provider = AppSettings.onlineProvider
    val canOnline = provider != null && OnlineDictionary.online
    var showOnline by rememberSaveable(word) { mutableStateOf(startOnline && provider != null) }
    LaunchedEffect(result) {
        // 오프라인 사전에 없으면 설정에 따라 온라인 사전을 바로 연다.
        if (result is LookupResult.NotFound && provider != null && AppSettings.autoOnline && OnlineDictionary.online) showOnline = true
    }
    val onlineNav = remember(word) { OnlineNav() }
    // 뒤로가기: 웹 화면 안에서 이동했으면 그 안에서 먼저, 오프라인 화면에서 켠 온라인이면 오프라인으로 먼저 돌아간다.
    val back: () -> Unit = {
        when {
            showOnline && onlineNav.canGoBack -> onlineNav.goBack()
            showOnline && !startOnline && result !is LookupResult.NotFound -> showOnline = false
            else -> onBack()
        }
    }
    BackHandler(enabled = showOnline && (onlineNav.canGoBack || (!startOnline && result !is LookupResult.NotFound))) { back() }

    val (headword, meaning, lang) = when (val r = result) {
        is LookupResult.English -> Triple(r.entry.word, r.entry.senses.firstOrNull()?.ko, "en")
        is LookupResult.Korean -> Triple(r.entry.word, r.entry.senses.firstOrNull()?.en, "ko")
        else -> Triple(word.trim(), null, "")
    }
    val saved = vm.isInWordbook(headword)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(headword, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (backLabel == null) {
                        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                    } else {
                        TextButton(onClick = back, modifier = Modifier.widthIn(max = 150.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로")
                            Text(" $backLabel", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                actions = {
                    if (provider != null) {
                        OnlineToggle(showOnline = showOnline, enabled = canOnline || showOnline) { showOnline = !showOnline }
                    }
                    if (meaning != null) {
                        IconButton(onClick = { vm.toggleWordbook(headword, meaning, lang) }) {
                            Icon(
                                if (saved) Icons.Filled.Star else Icons.Filled.StarBorder,
                                if (saved) "단어장에서 빼기" else "단어장에 추가",
                                tint = if (saved) StarYellow else LocalContentColor.current,
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        // 빈 곳이나 글자를 두 번 누르면 처음(카메라·검색)으로. 버튼·숙어는 한 번 누르기로 그대로 열린다.
        val modifier = Modifier.fillMaxSize().padding(padding)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onHome() }) }
        if (showOnline && provider != null) {
            OnlineDictView(provider, word.trim(), Modifier.fillMaxSize().padding(padding), onlineNav)
            return@Scaffold
        }
        when (val r = result) {
            null -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(48.dp))
                CircularProgressIndicator()
            }
            is LookupResult.English -> EnglishContent(vm, r.entry, onOpenWord, modifier)
            is LookupResult.Korean -> KoreanContent(vm, r.entry, onOpenWord, modifier)
            is LookupResult.NotFound -> NotFoundContent(r, onOpenWord, modifier)
        }
    }
}

/** 표제어 + 발음기호 + 발음 버튼. 카메라 실시간 카드에서도 쓴다. */
@Composable
fun EnglishHeader(vm: AppViewModel, entry: EnglishEntry, big: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f, fill = false)) {
            Text(
                entry.word,
                style = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            entry.ipa?.let { ipa ->
                // 강세 음절은 굵게·밑줄(1차), 굵게(2차). 큰 화면에서는 강세 모양(○●○)도 함께 보여 준다.
                Text(
                    StressIpa.annotate(ipa, MaterialTheme.colorScheme.tertiary),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (big) {
                    StressIpa.pattern(ipa)?.let { p ->
                        Text(
                            "강세 $p",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("stressPattern"),
                        )
                    }
                }
            }
        }
        FilledTonalIconButton(onClick = { vm.play(entry.word, entry.audio) }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, "발음 듣기")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnglishContent(vm: AppViewModel, entry: EnglishEntry, onOpenWord: (String) -> Unit, modifier: Modifier) {
    var idioms by remember(entry.word) { mutableStateOf<List<IdiomHit>>(emptyList()) }
    var showAllIdioms by remember(entry.word) { mutableStateOf(false) }
    LaunchedEffect(entry.word) { idioms = vm.idiomsWith(entry.word) }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            EnglishHeader(vm, entry)
            if (entry.query != entry.word.lowercase()) {
                Text(
                    "‘${entry.query}’의 기본형",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (entry.baseForms.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    entry.baseForms.forEach { base ->
                        AssistChip(onClick = { onOpenWord(base) }, label = { Text("기본형: $base") })
                    }
                }
            }
        }
        // 품사별로 묶어서 보여 준다.
        entry.senses.groupBy { it.pos }.forEach { (pos, senses) ->
            item {
                val label = posLabel(pos)
                if (label.isNotEmpty()) PosHeader(label)
                senses.forEachIndexed { i, s ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("${i + 1}. ", style = MaterialTheme.typography.bodyLarge)
                        Column {
                            LookupText(s.ko, onOpenWord)
                            if (s.isMachineTranslated) {
                                Text(
                                    "자동 번역",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (entry.examples.isNotEmpty()) {
            item { HorizontalDivider(); PosHeader("예문") }
            entry.examples.forEach { ex ->
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            LookupText(ex.first, onOpenWord, fontStyle = FontStyle.Italic)
                            LookupText(ex.second, onOpenWord, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.speak(ex.first) }) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, "예문 듣기")
                        }
                    }
                }
            }
        }
        // 이 단어가 들어간 숙어 (look → look up, look after, look forward to …)
        if (idioms.isNotEmpty()) {
            item { HorizontalDivider(); PosHeader("숙어 ${idioms.size}개") }
            val shown = if (showAllIdioms) idioms else idioms.take(IDIOMS_PREVIEW)
            shown.forEach { h -> item { IdiomRow(h, onOpenWord) } }
            if (!showAllIdioms && idioms.size > IDIOMS_PREVIEW) {
                item {
                    TextButton(onClick = { showAllIdioms = true }) { Text("숙어 모두 보기 (${idioms.size}개)") }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private const val IDIOMS_PREVIEW = 8

@Composable
fun IdiomRow(h: IdiomHit, onOpenWord: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable { onOpenWord(h.phrase) }.padding(vertical = 4.dp),
    ) {
        Text(h.phrase, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary)
        if (h.meaning.isNotBlank()) {
            Text(h.meaning, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KoreanContent(vm: AppViewModel, entry: KoreanEntry, onOpenWord: (String) -> Unit, modifier: Modifier) {
    var idioms by remember(entry.word) { mutableStateOf<List<IdiomHit>>(emptyList()) }
    var showAllIdioms by remember(entry.word) { mutableStateOf(false) }
    LaunchedEffect(entry.word) { idioms = vm.idiomsWith(entry.word) }
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(entry.word, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            if (entry.query != entry.word) {
                Text(
                    "‘${entry.query}’에서 찾은 단어",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // 조사·어미 때문에 다른 단어일 수도 있으면 골라 볼 수 있게 한다(나는 → 나 / 날다).
        if (entry.alternatives.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("‘${entry.query}’은(는) 이 단어일 수도 있어요", style = MaterialTheme.typography.labelLarge)
                        entry.alternatives.forEach { (w, meaning) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onOpenWord(w) }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(w, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "  $meaning", style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
        entry.senses.groupBy { it.pos }.forEach { (pos, senses) ->
            item {
                val label = posLabel(pos)
                if (label.isNotEmpty()) PosHeader(label)
                senses.forEachIndexed { i, s ->
                    LookupText("${i + 1}. ${s.en}", onOpenWord, modifier = Modifier.padding(vertical = 3.dp))
                    if (s.isMachineTranslated) {
                        Text("자동 번역", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
        // 영어 뜻 단어를 눌러 영한 사전으로 이동
        item {
            val words = entry.senses.flatMap { s ->
                s.en.removePrefix("to ").split(',', ';').map { it.trim().removePrefix("to ").removePrefix("be ") }
            }.filter { it.isNotEmpty() && it.length <= 20 && !it.contains('(') && it.all { c -> c.code < 0x80 } }
                .distinct().take(8)
            if (words.isNotEmpty()) {
                PosHeader("영어 단어 찾아보기")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    words.forEach { w -> SuggestionChip(onClick = { onOpenWord(w) }, label = { Text(w) }) }
                }
            }
        }
        if (entry.examples.isNotEmpty()) {
            item { HorizontalDivider(); PosHeader("예문") }
            entry.examples.forEach { ex ->
                item {
                    Column {
                        LookupText(ex.first, onOpenWord)
                        if (ex.second.isNotBlank()) {
                            LookupText(ex.second, onOpenWord, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        // 이 단어가 들어간 한국어 숙어 (눈 → 눈이 높다, 눈에 띄다)
        if (idioms.isNotEmpty()) {
            item { HorizontalDivider(); PosHeader("숙어 ${idioms.size}개") }
            val shown = if (showAllIdioms) idioms else idioms.take(IDIOMS_PREVIEW)
            shown.forEach { h -> item { IdiomRow(h, onOpenWord) } }
            if (!showAllIdioms && idioms.size > IDIOMS_PREVIEW) {
                item { TextButton(onClick = { showAllIdioms = true }) { Text("숙어 모두 보기 (${idioms.size}개)") } }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotFoundContent(r: LookupResult.NotFound, onOpenWord: (String) -> Unit, modifier: Modifier) {
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "사전에서 ‘${r.query}’을(를) 찾지 못했어요.",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (r.didYouMean.isNotEmpty()) {
            Text("혹시 이 단어인가요?", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                r.didYouMean.forEach { w -> AssistChip(onClick = { onOpenWord(w) }, label = { Text(w) }) }
            }
        } else {
            Text(
                "철자를 확인하거나 다시 촬영해 보세요.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PosHeader(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

/**
 * 위쪽 막대의 [온라인] / [사전] 전환 버튼. 인터넷이 없으면 회색으로 누를 수 없다.
 */
@Composable
fun OnlineToggle(showOnline: Boolean, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 10.dp),
        modifier = Modifier.height(36.dp).testTag("onlineToggle"),
    ) {
        Icon(if (showOnline) Icons.AutoMirrored.Filled.MenuBook else Icons.Filled.Public, null, Modifier.size(18.dp))
        Text(if (showOnline) " 앱 사전" else " 온라인", maxLines = 1)
    }
}
