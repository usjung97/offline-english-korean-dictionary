package kr.engdict.app.audio

/**
 * 영어 문장을 Piper 음성 모델이 읽는 IPA 기호열로 바꾼다.
 *
 * espeak-ng(GPL-3.0)를 쓰지 않으려고 사전 DB의 발음 표(en_phon, CMUdict에서 만듦)를 찾아 쓰고,
 * 표에 없는 단어는 어미를 떼어 보거나 간단한 철자 규칙으로 읽는다.
 *
 * @param lookup 소문자 단어의 발음기호(en_phon)를 돌려준다. 없으면 null.
 */
class Phonemizer(private val lookup: (String) -> String?) {

    fun phonemize(text: String): String {
        val tokens = tokenize(text)
        val multiWord = tokens.count { it is Token.Word } > 1
        val sb = StringBuilder()
        for (t in tokens) {
            when (t) {
                is Token.Word -> {
                    if (sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(' ')
                    var ph = (if (multiWord) WEAK_FORMS[t.text] else null) ?: word(t.text)
                    if (multiWord && t.text in FUNCTION_WORDS) ph = ph.replace("ˈ", "")
                    sb.append(ph)
                }
                is Token.Punct -> {
                    if (sb.isEmpty()) continue
                    while (sb.endsWith(" ")) sb.setLength(sb.length - 1)
                    sb.append(t.mark).append(' ')
                }
            }
        }
        val out = sb.toString().trim()
        // 끝에 마침표가 없으면 붙인다: 음성 모델이 마지막 소리를 또렷하게 끝맺는다(낱말 하나를 읽을 때 특히).
        return if (out.isEmpty() || out.last() in ".!?") out else "$out."
    }

    /** 한 단어(소문자)의 발음기호. */
    fun word(raw: String): String {
        val w = raw.lowercase().trim('\'')
        if (w.isEmpty()) return ""
        lookup(w)?.let { return it }
        if ('-' in w) return w.split('-').filter { it.isNotEmpty() }.joinToString("") { word(it) }
        if (w.endsWith("'s")) return withS(word(w.dropLast(2)))
        // 어미를 떼고 기본형을 찾은 뒤 어미 소리를 붙인다.
        for ((suffix, sound) in SUFFIXES) {
            if (w.length <= suffix.length + 2 || !w.endsWith(suffix)) continue
            val stem = w.dropLast(suffix.length)
            val stems = listOf(stem, stem + "e", if (stem.endsWith("i")) stem.dropLast(1) + "y" else stem,
                if (stem.length > 2 && stem.last() == stem[stem.length - 2]) stem.dropLast(1) else stem)
            for (s in stems.distinct()) {
                val base = lookup(s) ?: continue
                return when (suffix) {
                    "s", "es" -> withS(base)
                    "ed" -> withEd(base)
                    else -> base + sound
                }
            }
        }
        return spell(w)
    }

    private fun withS(base: String): String {
        val last = base.lastOrNull() ?: return base
        return when {
            base.endsWith("s") || base.endsWith("z") || base.endsWith("ʃ") || base.endsWith("ʒ") ||
                base.endsWith("tʃ") || base.endsWith("dʒ") -> base + "ɪz"
            last in VOICELESS -> base + "s"
            else -> base + "z"
        }
    }

    private fun withEd(base: String): String {
        val last = base.lastOrNull() ?: return base
        return when {
            last == 't' || last == 'd' -> base + "ɪd"
            last in VOICELESS || base.endsWith("tʃ") -> base + "t"
            else -> base + "d"
        }
    }

    /** 사전에 없는 단어: 간단한 철자 규칙으로 읽는다. 첫 모음에 강세를 둔다. */
    internal fun spell(w: String): String {
        val sb = StringBuilder()
        var i = 0
        var stressed = false
        val letters = w.filter { it in 'a'..'z' }
        while (i < letters.length) {
            val rest = letters.substring(i)
            val rule = LETTER_RULES.firstOrNull { rest.startsWith(it.first) }
            if (rule != null) {
                val (pattern, sound) = rule
                // 끝의 묵음 e (make, time)
                if (pattern == "e" && i == letters.length - 1 && i > 1) { i++; continue }
                val isVowel = sound.isNotEmpty() && sound[0] in VOWEL_START
                if (isVowel && !stressed) { sb.append('ˈ'); stressed = true }
                sb.append(sound)
                i += pattern.length
            } else {
                i++
            }
        }
        return sb.toString()
    }

    private sealed interface Token {
        data class Word(val text: String) : Token
        data class Punct(val mark: Char) : Token
    }

    private fun tokenize(text: String): List<Token> {
        val out = mutableListOf<Token>()
        val clean = text.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"')
        val re = Regex("[A-Za-z]+(?:['-][A-Za-z]+)*|\\d+|[,.!?;:]")
        for (m in re.findAll(clean)) {
            val s = m.value
            when {
                s[0].isDigit() -> numberWords(s).split(' ').forEach { out += Token.Word(it) }
                s[0].isLetter() -> out += Token.Word(s.lowercase())
                else -> out += Token.Punct(s[0])
            }
        }
        return out
    }

    companion object {
        private const val VOICELESS = "ptkfθ"
        private const val VOWEL_START = "aeiouæɑɔəɛɪʊʌɜ"

        /** 문장 안에서 강세 없이 읽는 짧은 기능어 (espeak-ng 방식). */
        private val FUNCTION_WORDS = setOf(
            "a", "an", "the", "to", "of", "and", "or", "but", "in", "at", "for", "with", "from",
            "by", "as", "is", "are", "was", "were", "be", "been", "am", "it", "its", "he", "she", "we",
            "they", "you", "i", "me", "him", "her", "us", "them", "my", "your", "his", "our", "their",
            "that", "this", "than", "can", "will", "would", "do", "does", "did", "has", "have", "had",
            "so", "if", "into",
        )

        /** 문장 안에서 약하게 읽는 소리. */
        private val WEAK_FORMS = mapOf(
            "to" to "tə", "for" to "fɚ", "of" to "əv", "a" to "ə", "was" to "wʌz", "from" to "fɹʌm",
        )

        private val SUFFIXES = listOf(
            "ing" to "ɪŋ", "es" to "", "s" to "", "ed" to "", "er" to "ɚ", "ers" to "ɚz",
            "est" to "ɪst", "ly" to "li", "ness" to "nəs", "ful" to "fəl", "less" to "ləs",
            "ment" to "mənt", "able" to "əbəl", "y" to "i",
        )

        /** 길게 맞는 철자부터 찾는다. */
        private val LETTER_RULES = listOf(
            "tion" to "ʃən", "sion" to "ʒən", "ough" to "ʌf", "igh" to "aɪ", "tch" to "tʃ",
            "sh" to "ʃ", "ch" to "tʃ", "th" to "θ", "ph" to "f", "wh" to "w", "ck" to "k", "ng" to "ŋ",
            "qu" to "kw", "ee" to "iː", "ea" to "iː", "oo" to "uː", "ou" to "aʊ", "ow" to "oʊ",
            "ai" to "eɪ", "ay" to "eɪ", "oi" to "ɔɪ", "oy" to "ɔɪ", "au" to "ɔː", "aw" to "ɔː",
            "ar" to "ɑːɹ", "or" to "ɔːɹ", "er" to "ɚ", "ir" to "ɜː", "ur" to "ɜː",
            "a" to "æ", "e" to "ɛ", "i" to "ɪ", "o" to "ɑː", "u" to "ʌ", "y" to "i",
            "b" to "b", "c" to "k", "d" to "d", "f" to "f", "g" to "ɡ", "h" to "h", "j" to "dʒ",
            "k" to "k", "l" to "l", "m" to "m", "n" to "n", "p" to "p", "q" to "k", "r" to "ɹ",
            "s" to "s", "t" to "t", "v" to "v", "w" to "w", "x" to "ks", "z" to "z",
        )

        private val ONES = listOf(
            "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
        )
        private val TENS = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

        /** 0 ~ 999,999 숫자를 영어 단어로. 더 큰 수는 한 자리씩 읽는다. */
        fun numberWords(digits: String): String {
            val n = digits.trimStart('0').ifEmpty { "0" }
            if (n.length > 6) return n.map { ONES[it - '0'] }.joinToString(" ")
            return say(n.toInt())
        }

        private fun say(n: Int): String = when {
            n < 20 -> ONES[n]
            n < 100 -> TENS[n / 10] + if (n % 10 != 0) " " + ONES[n % 10] else ""
            n < 1000 -> ONES[n / 100] + " hundred" + if (n % 100 != 0) " " + say(n % 100) else ""
            else -> say(n / 1000) + " thousand" + if (n % 1000 != 0) " " + say(n % 1000) else ""
        }
    }
}
