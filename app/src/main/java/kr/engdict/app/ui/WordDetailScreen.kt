package kr.engdict.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.Entry
import kr.engdict.app.data.OnlineInfo
import kr.engdict.app.data.posLabel

private sealed interface LoadState {
    data object Loading : LoadState
    data class Done(val entry: Entry?) : LoadState
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WordDetailScreen(
    vm: AppViewModel,
    word: String,
    onBack: () -> Unit,
    onOpenWord: (String) -> Unit,
) {
    val state by produceState<LoadState>(LoadState.Loading, word) { value = LoadState.Done(vm.lookup(word)) }
    val entry = (state as? LoadState.Done)?.entry
    val headword = entry?.lemma ?: word.trim()
    // 온라인 정보는 있으면 덧붙이고, 오프라인이면 조용히 생략한다.
    val online by produceState<OnlineInfo?>(null, headword) { value = vm.online(headword) }
    val firstDefinition = entry?.senses?.firstOrNull()?.definition
        ?: online?.meanings?.firstOrNull()?.definition
    val saved = vm.isInWordbook(headword)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(headword) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                },
                actions = {
                    if (firstDefinition != null) {
                        IconButton(onClick = { vm.toggleWordbook(headword, firstDefinition) }) {
                            Icon(
                                if (saved) Icons.Filled.Star else Icons.Filled.StarBorder,
                                if (saved) "단어장에서 빼기" else "단어장에 추가",
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (state is LoadState.Loading) {
            Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(48.dp))
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text(headword, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    online?.phonetic?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    if (entry != null && entry.query != entry.lemma.lowercase()) {
                        Text(
                            "‘${entry.query}’의 기본형",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (entry != null && entry.baseForms.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            entry.baseForms.forEach { base ->
                                AssistChip(onClick = { onOpenWord(base) }, label = { Text("기본형: $base") })
                            }
                        }
                    }
                }
            }

            if (entry == null && online == null) {
                item {
                    Text(
                        "사전에서 ‘$word’을(를) 찾지 못했어요. 철자를 확인하거나 다시 촬영해 보세요.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            entry?.let { e ->
                val grouped = e.senses.groupBy { it.pos.replace("s", "a") }
                grouped.forEach { (pos, senses) ->
                    item { PosHeader(posLabel(pos)) }
                    itemsIndexed(senses) { i, sense ->
                        Column {
                            Text("${i + 1}. ${sense.definition}", style = MaterialTheme.typography.bodyLarge)
                            sense.examples.forEach { ex ->
                                Text(
                                    "  · $ex",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (sense.synonyms.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    sense.synonyms.forEach { syn ->
                                        AssistChip(onClick = { onOpenWord(syn) }, label = { Text(syn) })
                                    }
                                }
                            }
                        }
                    }
                }
            }

            online?.let { info ->
                val withExamples = info.meanings.filter { it.example != null }
                val shown = if (entry == null) info.meanings else withExamples
                if (shown.isNotEmpty()) {
                    item {
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (entry == null) "온라인 사전" else "온라인 추가 예문",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    itemsIndexed(shown.take(12)) { _, m ->
                        Column {
                            Text("[${posLabel(m.partOfSpeech)}] ${m.definition}", style = MaterialTheme.typography.bodyMedium)
                            m.example?.let {
                                Text(
                                    "  · $it",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.size(24.dp)) }
        }
    }
}

@Composable
private fun PosHeader(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}
