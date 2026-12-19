package kr.engdict.app.data

data class Sense(
    val pos: String,           // n, v, a, r
    val definition: String,
    val examples: List<String>,
    val synonyms: List<String>,
)

/** 내장(WordNet) 사전 검색 결과. [query]는 사용자가 입력/촬영한 원래 단어. */
data class Entry(
    val lemma: String,
    val query: String,
    val senses: List<Sense>,
    /** 표제어와 다른 기본형 후보(예: running → run). 화면에서 바로 이동할 수 있게 보여준다. */
    val baseForms: List<String> = emptyList(),
)

/** 온라인 API에서 받은 추가 정보(있으면 표시, 없어도 됨). */
data class OnlineInfo(
    val phonetic: String?,
    val meanings: List<OnlineMeaning>,
)

data class OnlineMeaning(
    val partOfSpeech: String,
    val definition: String,
    val example: String?,
)

data class WordbookItem(
    val lemma: String,
    val definition: String,
    val addedAt: Long,
    val correct: Int,
    val wrong: Int,
)

fun posLabel(pos: String): String = when (pos.lowercase()) {
    "n", "noun" -> "명사"
    "v", "verb" -> "동사"
    "a", "s", "adjective" -> "형용사"
    "r", "adverb" -> "부사"
    "pronoun" -> "대명사"
    "preposition" -> "전치사"
    "conjunction" -> "접속사"
    "interjection" -> "감탄사"
    else -> pos
}
