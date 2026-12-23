package kr.engdict.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

/**
 * 발음기호에서 강세 음절을 찾는다. 사전의 발음기호(Wiktionary·CMUdict)에 이미 들어 있는
 * 강세 기호(ˈ 1차, ˌ 2차)를 기준으로, 기호 뒤의 한 음절을 강세 음절로 본다.
 *
 * 음절 끝: 다음 강세 기호·음절점(.)·빈칸, 또는 모음 뒤 자음들 중 마지막 하나를 남기고(다음 음절의 첫소리) 끝낸다.
 * 예) /ˈæpəl/ → [æ]가 1차 강세, /bəˈnænə/ → [næ], /ˌɪntəˈnæʃənəl/ → [ɪn] 2차, [næ] 1차.
 */
object StressIpa {
    private const val VOWELS = "aeiouyæɑɒɔəɚɛɜɝɪʊʌɐɨʉøœɘɵɤᵻᵿ"
    private val MARKS = setOf('ˈ', 'ˌ', '\'')
    private val BREAKS = setOf('.', ' ', '/', '[', ']', ',', '(', ')', '‿')

    private fun isVowel(c: Char) = c in VOWELS
    /** 글자에 붙는 표시(길이 ː, 연결선, 비음 등)는 앞 글자와 한 덩어리로 본다. */
    private fun isMark(c: Char) = c == 'ː' || c == 'ˑ' || Character.getType(c) == Character.NON_SPACING_MARK.toInt() || c == '͡' || c == 'ʰ' || c == 'ʲ'

    data class Stressed(val range: IntRange, val primary: Boolean)

    /** 강세 음절들의 위치. 강세 기호가 없으면 빈 목록. */
    fun find(ipa: String): List<Stressed> {
        val out = ArrayList<Stressed>()
        var i = 0
        while (i < ipa.length) {
            val c = ipa[i]
            if (c !in MARKS) { i++; continue }
            val primary = c != 'ˌ'
            val start = i + 1
            var j = start
            // 첫소리 자음들
            while (j < ipa.length && !isVowel(ipa[j]) && ipa[j] !in MARKS && ipa[j] !in BREAKS) j++
            // 모음(이중모음 포함)
            var sawVowel = false
            while (j < ipa.length && (isVowel(ipa[j]) || isMark(ipa[j]))) { sawVowel = true; j++ }
            if (!sawVowel) { i = j; continue }
            // 끝소리 자음들: 뒤에 모음이 또 오면 마지막 자음 하나는 다음 음절로 넘긴다.
            val codaStart = j
            while (j < ipa.length && !isVowel(ipa[j]) && ipa[j] !in MARKS && ipa[j] !in BREAKS) j++
            val nextIsVowel = j < ipa.length && isVowel(ipa[j])
            var end = j
            if (nextIsVowel && end > codaStart) {
                end -= 1
                while (end > codaStart && isMark(ipa[end])) end -= 1 // tʃ의 연결선 등은 함께 넘긴다
                if (end > codaStart && ipa[end - 1] == '͡') end -= 1
            }
            if (end > start) out += Stressed(start until end, primary)
            i = maxOf(j, start)
        }
        return out
    }

    /** 1차 강세는 굵게+밑줄, 2차 강세는 굵게만. */
    fun annotate(ipa: String, accent: Color): AnnotatedString {
        val marks = find(ipa)
        if (marks.isEmpty()) return AnnotatedString(ipa)
        return buildAnnotatedString {
            var at = 0
            for (m in marks.sortedBy { it.range.first }) {
                if (m.range.first < at) continue
                append(ipa.substring(at, m.range.first))
                val style = if (m.primary) SpanStyle(fontWeight = FontWeight.ExtraBold, color = accent, textDecoration = TextDecoration.Underline)
                else SpanStyle(fontWeight = FontWeight.Bold)
                withStyle(style) { append(ipa.substring(m.range.first, m.range.last + 1)) }
                at = m.range.last + 1
            }
            append(ipa.substring(at))
        }
    }

    /**
     * 음절마다 ●(1차 강세) ◐(2차 강세) ○(약하게)를 늘어놓은 강세 모양. 음절이 하나뿐이거나 강세 표시가 없으면 null.
     * 예) banana → ○●○, interesting → ●○○○
     */
    fun pattern(ipa: String): String? {
        val core = ipa.substringBefore(',').substringBefore(" [").trim()
        val marks = find(core)
        if (marks.none { it.primary }) return null
        val out = StringBuilder()
        var i = 0
        var pending: Char? = null
        while (i < core.length) {
            val c = core[i]
            when {
                c == 'ˈ' || c == '\'' -> pending = '●'
                c == 'ˌ' -> if (pending == null) pending = '◐'
                isVowel(c) -> {
                    out.append(pending ?: '○')
                    pending = null
                    while (i + 1 < core.length && (isVowel(core[i + 1]) || isMark(core[i + 1]))) i++
                }
            }
            i++
        }
        return if (out.length < 2) null else out.toString()
    }
}
