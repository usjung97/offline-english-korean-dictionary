package kr.engdict.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.WordbookItem
import android.content.Context
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 단어장 보기: 어느 사전의 단어를 볼지. */
enum class WordbookFilter(val label: String, val lang: String?) { All("모두", null), EnKo("영→한", "en"), KoEn("한→영", "ko") }

/** 단어장 정렬. */
enum class WordbookSort(val label: String) { Newest("최근 추가순"), Oldest("오래된 순"), Alphabet("ABC·가나다순") }

private const val WB_PREFS = "wordbook"

/** 고른 사전·정렬 순서로 단어장을 걸러 정렬한다. ABC·가나다순은 영어 단어 다음에 한글 단어가 온다. */
fun arrangeWordbook(items: List<WordbookItem>, filter: WordbookFilter, sort: WordbookSort): List<WordbookItem> {
    val shown = if (filter.lang == null) items else items.filter { it.lang == filter.lang }
    return when (sort) {
        WordbookSort.Newest -> shown.sortedByDescending { it.addedAt }
        WordbookSort.Oldest -> shown.sortedBy { it.addedAt }
        WordbookSort.Alphabet -> {
            val collator = Collator.getInstance(Locale.KOREAN).apply { strength = Collator.SECONDARY }
            shown.sortedWith(compareBy<WordbookItem> { if (it.lang == "en") 0 else 1 }
                .thenComparator { a, b -> collator.compare(a.word.lowercase(), b.word.lowercase()) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordbookScreen(vm: AppViewModel, onOpenWord: (String) -> Unit, modifier: Modifier = Modifier) {
    val all = vm.wordbookItems
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(WB_PREFS, Context.MODE_PRIVATE) }
    var filter by remember {
        mutableStateOf(runCatching { WordbookFilter.valueOf(prefs.getString("filter", null)!!) }.getOrDefault(WordbookFilter.All))
    }
    var sort by remember {
        mutableStateOf(runCatching { WordbookSort.valueOf(prefs.getString("sort", null)!!) }.getOrDefault(WordbookSort.Newest))
    }
    var sortMenu by remember { mutableStateOf(false) }
    if (all.isEmpty()) {
        Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "단어장이 비어 있어요.\n단어 화면에서 ☆ 를 누르면 여기에 저장돼요.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val items = remember(all, filter, sort) { arrangeWordbook(all, filter, sort) }
    val dateFmt = remember { SimpleDateFormat("yyyy.M.d", Locale.KOREAN) }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("단어장 ${items.size}개", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Box {
                TextButton(onClick = { sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, null); Text(" ${sort.label}")
                }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    WordbookSort.entries.forEach { o ->
                        DropdownMenuItem(
                            text = { Text(o.label) },
                            leadingIcon = { if (o == sort) Icon(Icons.Filled.Check, null) },
                            onClick = {
                                sort = o; sortMenu = false
                                prefs.edit().putString("sort", o.name).apply()
                            },
                        )
                    }
                }
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            WordbookFilter.entries.forEachIndexed { i, f ->
                val count = if (f.lang == null) all.size else all.count { it.lang == f.lang }
                SegmentedButton(
                    selected = f == filter,
                    onClick = { filter = f; prefs.edit().putString("filter", f.name).apply() },
                    shape = SegmentedButtonDefaults.itemShape(i, WordbookFilter.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primary,
                        activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) { Text("${f.label} $count", maxLines = 1) }
            }
        }
        if (items.isEmpty()) {
            Text(
                "여기에 저장한 단어가 없어요.",
                Modifier.fillMaxWidth().padding(24.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(items, key = { it.word }) { item ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenWord(item.word) }
                        .padding(start = 16.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(item.word, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            item.meaning,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val quiz = if (item.correct + item.wrong > 0) " · 퀴즈 정답 ${item.correct} · 오답 ${item.wrong}" else ""
                        Text(
                            (if (item.lang == "en") "영→한" else "한→영") + " · " + dateFmt.format(Date(item.addedAt)) + " 추가" + quiz,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { vm.removeFromWordbook(item.word) }) {
                        Icon(Icons.Filled.Delete, "삭제")
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
