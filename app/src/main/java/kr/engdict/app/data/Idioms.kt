package kr.engdict.app.data

/** 숙어 하나와 첫 한국어 뜻. */
data class IdiomHit(val phrase: String, val meaning: String)

/**
 * 숙어 맞추기 규칙. 사전의 숙어는 기본형으로 적혀 있고(look forward to, make up one's mind),
 * 자리 표시어 one's · someone · something은 실제 문장의 소유격·목적어·명사구와 맞는다.
 * 입력이나 책의 단어는 활용형일 수 있으므로 각 단어의 기본형 후보 묶음(Set)으로 비교한다.
 */
object Idioms {
    private val POSSESSIVES = setOf("my", "your", "his", "her", "its", "our", "their", "one's", "someone's", "somebody's")
    private val OBJECTS = setOf("me", "you", "him", "her", "us", "them", "it", "someone", "somebody")

    /** 검색어·책의 단어 → 비교용 소문자 형태. */
    fun clean(word: String): String =
        word.lowercase().replace('’', '\'').trim { !it.isLetterOrDigit() && it != '\'' }

    /** 숙어의 한 단어가 입력 단어(기본형 후보 묶음)와 맞는지. */
    fun tokenMatches(idiomToken: String, alts: Set<String>): Boolean = when (idiomToken) {
        "one's" -> alts.any { it in POSSESSIVES || it.endsWith("'s") }
        "oneself" -> alts.any { it.endsWith("self") || it.endsWith("selves") }
        "someone" -> alts.any { it in OBJECTS } || idiomToken in alts
        else -> idiomToken in alts
    }

    /**
     * 검색어의 단어들이 숙어 안에 순서대로 들어 있는지. 맞으면 숙어에서 남는 단어 수(0이면 꼭 맞음),
     * 안 맞으면 -1. 예: "take care" → "take care of"(1), "make up my mind" → "make up one's mind"(0).
     */
    fun subsequence(query: List<Set<String>>, idiom: List<String>): Int {
        var qi = 0
        for (t in idiom) {
            if (qi < query.size && tokenMatches(t, query[qi])) qi++
        }
        return if (qi == query.size) idiom.size - query.size else -1
    }

    /**
     * 책의 한 줄(line)에서 [index]번째 단어를 포함해 숙어가 이어져 나오는지.
     * someone·something 자리는 줄의 단어 1~3개와 맞는다(take care of the dog은 take care of에서 끝나므로 상관없음).
     */
    fun inLine(line: List<Set<String>>, idiom: List<String>, index: Int): Boolean {
        for (start in maxOf(0, index - idiom.size - 3)..index) {
            val end = matchFrom(line, idiom, start, 0) ?: continue
            if (index in start until end) return true
        }
        return false
    }

    /** line[li..]가 idiom[ii..]와 맞으면 끝난 위치(배타), 아니면 null. */
    private fun matchFrom(line: List<Set<String>>, idiom: List<String>, li: Int, ii: Int): Int? {
        if (ii == idiom.size) return li
        if (li >= line.size) return null
        val t = idiom[ii]
        if (t == "something" || (t == "someone" && !tokenMatches(t, line[li]))) {
            for (span in 1..3) {
                if (li + span > line.size) break
                matchFrom(line, idiom, li + span, ii + 1)?.let { return it }
            }
            return null
        }
        return if (tokenMatches(t, line[li])) matchFrom(line, idiom, li + 1, ii + 1) else null
    }
}
