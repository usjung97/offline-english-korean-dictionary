package kr.engdict.app.data

/**
 * 영어 단어의 한국어 뜻 하나. [src]: wikt(Wiktionary) · kowikt(한국어 Wiktionary) · mt(자동 번역) · kengdic
 * · wikt-idiom(숙어의 Wiktionary 번역) · mt-idiom(숙어 뜻풀이 자동 번역)
 */
data class KoSense(val pos: String, val ko: String, val src: String) {
    val isMachineTranslated: Boolean get() = src.startsWith("mt")
}

/** 한국어 단어의 영어 뜻 하나. */
data class EnSense(val pos: String, val en: String, val src: String) {
    val isMachineTranslated: Boolean get() = src.startsWith("mt")
}

data class Example(val first: String, val second: String)

/** 앱에 들어 있는 발음 파일 위치(assets/audio.bin 안의 구간). 없으면 기기에서 음성을 합성한다. */
data class AudioRef(val offset: Long, val length: Long)

data class EnglishEntry(
    val word: String,
    val query: String,
    val ipa: String?,
    val senses: List<KoSense>,
    val examples: List<Example>,
    val audio: AudioRef?,
    /** 표제어와 다른 기본형 후보(예: running → run). */
    val baseForms: List<String> = emptyList(),
)

data class KoreanEntry(
    val word: String,
    val query: String,
    val senses: List<EnSense>,
    val examples: List<Example>,
    /** 입력한 어절이 가리킬 수 있는 다른 표제어와 첫 뜻(예: 주어의 → 주어 외에 주다). 사용자가 골라 볼 수 있다. */
    val alternatives: List<Pair<String, String>> = emptyList(),
)

/** 검색 결과: 영어 단어, 한국어 단어, 또는 못 찾음(철자 교정 후보 포함). */
sealed interface LookupResult {
    data class English(val entry: EnglishEntry) : LookupResult
    data class Korean(val entry: KoreanEntry) : LookupResult
    data class NotFound(val query: String, val didYouMean: List<String>) : LookupResult
}

data class WordbookItem(
    val word: String,
    val meaning: String,
    val lang: String,          // "en" 또는 "ko"
    val addedAt: Long,
    val correct: Int,
    val wrong: Int,
)

fun posLabel(pos: String): String = when (pos.lowercase()) {
    "n", "noun", "name" -> "명사"
    "v", "verb" -> "동사"
    "a", "s", "adj", "adjective" -> "형용사"
    "r", "adv", "adverb" -> "부사"
    "pron", "pronoun" -> "대명사"
    "prep", "preposition" -> "전치사"
    "conj", "conjunction" -> "접속사"
    "intj", "interjection" -> "감탄사"
    "num" -> "수사"
    "det" -> "한정사"
    "part", "particle" -> "조사"
    "phrase" -> "구"
    "prefix" -> "접두사"
    "suffix" -> "접미사"
    else -> ""
}

object Script {
    private val hangul = Regex("[가-힣ㄱ-ㅎㅏ-ㅣ]")
    fun isKorean(text: String): Boolean = hangul.containsMatchIn(text)
}
