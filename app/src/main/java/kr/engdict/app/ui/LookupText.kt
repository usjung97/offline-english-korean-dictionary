package kr.engdict.app.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle

/**
 * 단어 화면의 뜻·예문 글자.
 * - 길게 눌렀다 그냥 떼면: 손가락 아래 단어의 사전으로 간다.
 * - 길게 누른 채 끌면: 선택이 늘어나고, 떼면 [사전 찾기] [복사] 메뉴가 뜬다(여러 단어 → 숙어 찾기).
 * - 짧게 누르기·두 번 누르기·스크롤은 건드리지 않아 바깥(화면 전체)이 처리한다.
 * 선택은 이 글자 덩어리 안에서만 된다.
 */
@Composable
fun LookupText(
    text: String,
    onLookup: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
    fontStyle: FontStyle? = null,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var selection by remember(text) { mutableStateOf<IntRange?>(null) }
    var menu by remember(text) { mutableStateOf(false) }
    val lookup by rememberUpdatedState(onLookup)
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)

    val shown: AnnotatedString = remember(text, selection, highlight) {
        val sel = selection
        if (sel == null) AnnotatedString(text) else buildAnnotatedString {
            append(text.substring(0, sel.first))
            withStyle(SpanStyle(background = highlight)) { append(text.substring(sel.first, sel.last + 1)) }
            append(text.substring(sel.last + 1))
        }
    }

    Box(modifier) {
        Text(
            shown,
            style = style,
            color = color,
            fontStyle = fontStyle,
            onTextLayout = { layout = it },
            modifier = Modifier.pointerInput(text) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // 길게 누르기를 기다린다. 그 전에 떼거나 움직이면(스크롤) 아무것도 하지 않는다.
                    var gaveUp = false
                    val held = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Main)
                            val c = e.changes.firstOrNull { it.id == down.id }
                            if (c == null || !c.pressed || c.isConsumed ||
                                (c.position - down.position).getDistance() > viewConfiguration.touchSlop
                            ) { gaveUp = true; break }
                        }
                    }
                    if (gaveUp || held != null) return@awaitEachGesture
                    val tl = layout ?: return@awaitEachGesture
                    val anchor = LookupWords.wordAt(text, tl.getOffsetForPosition(down.position)) ?: return@awaitEachGesture
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menu = false
                    selection = anchor
                    var extended = false
                    // 길게 누른 뒤에는 이 글자가 손가락을 맡는다(스크롤·두 번 누르기로 넘기지 않는다).
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Main)
                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        c.consume()
                        if (!c.pressed) break
                        val sel = LookupWords.extend(text, anchor, tl.getOffsetForPosition(clamp(c.position, tl)))
                        if (sel != anchor) extended = true
                        selection = sel
                    }
                    val sel = selection ?: return@awaitEachGesture
                    if (!extended) {
                        selection = null
                        lookup(LookupWords.clean(text.substring(sel.first, sel.last + 1)))
                    } else {
                        menu = true
                    }
                }
            },
        )
        val sel = selection
        if (menu && sel != null) {
            val picked = LookupWords.clean(text.substring(sel.first, sel.last + 1))
            DropdownMenu(expanded = true, onDismissRequest = { menu = false; selection = null }) {
                DropdownMenuItem(
                    text = { Text("사전 찾기: $picked", maxLines = 1) },
                    onClick = { menu = false; selection = null; lookup(picked) },
                )
                DropdownMenuItem(
                    text = { Text("복사") },
                    onClick = { clipboard.setText(AnnotatedString(picked)); menu = false; selection = null },
                )
            }
        }
    }
}

/** 끌다가 글자 칸 밖으로 나가도 마지막 줄·첫 줄에서 선택이 이어지게 한다. */
private fun clamp(p: Offset, tl: TextLayoutResult): Offset =
    Offset(p.x.coerceIn(0f, tl.size.width.toFloat()), p.y.coerceIn(0f, tl.size.height.toFloat() - 1f))

/** 길게 눌러 고르는 단어의 경계. 영어는 알파벳(’, - 포함) 덩어리, 한글은 한글 덩어리. */
object LookupWords {
    private fun isHangul(c: Char) = c in '\uAC00'..'\uD7A3' || c in '\u3131'..'\u318E'
    private fun isLatin(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c.isDigit()
    private fun kind(c: Char) = when {
        isHangul(c) -> 1
        isLatin(c) || c == '\'' || c == '’' || c == '-' -> 2
        else -> 0
    }

    /** [offset] 위치(또는 바로 앞)의 단어 범위. 단어가 없으면 null. */
    fun wordAt(text: String, offset: Int): IntRange? {
        if (text.isEmpty()) return null
        var i = offset.coerceIn(0, text.length - 1)
        if (kind(text[i]) == 0 && i > 0 && kind(text[i - 1]) != 0) i -= 1
        val k = kind(text[i])
        if (k == 0) return null
        var s = i
        var e = i
        while (s > 0 && kind(text[s - 1]) == k) s--
        while (e < text.length - 1 && kind(text[e + 1]) == k) e++
        // 단어 앞뒤에 붙은 ' - 는 뺀다('apple' → apple).
        while (s < e && text[s] in "'’-") s++
        while (e > s && text[e] in "'’-") e--
        return if (kind(text[s]) == 0 || text[s] in "'’-") null else s..e
    }

    /** 처음 고른 단어에서 [offset]까지 단어 단위로 넓힌 범위. */
    fun extend(text: String, anchor: IntRange, offset: Int): IntRange {
        val o = offset.coerceIn(0, (text.length - 1).coerceAtLeast(0))
        val w = wordAt(text, o) ?: (o..o)
        return minOf(anchor.first, w.first)..maxOf(anchor.last, w.last)
    }

    /** 사전에서 찾을 글자로 다듬는다: 앞뒤 문장부호와 겹친 빈칸을 뺀다. */
    fun clean(s: String): String =
        s.trim().trim { !(isHangul(it) || isLatin(it)) }.replace(Regex("\\s+"), " ")
}
