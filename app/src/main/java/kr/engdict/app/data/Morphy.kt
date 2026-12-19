package kr.engdict.app.data

/**
 * WordNet의 morphy 규칙: 활용형(running, mice, bigger)을 기본형 후보로 바꾼다.
 * 불규칙형(ran → run 등)은 DB의 exceptions 테이블로 처리하고, 여기서는 규칙 변화만 다룬다.
 */
object Morphy {
    private val rules = listOf(
        // 명사
        "s" to "", "ses" to "s", "xes" to "x", "zes" to "z", "ches" to "ch",
        "shes" to "sh", "men" to "man", "ies" to "y",
        // 동사
        "es" to "e", "es" to "", "ed" to "e", "ed" to "", "ing" to "e", "ing" to "",
        // 형용사
        "er" to "", "est" to "", "er" to "e", "est" to "e",
    )

    fun candidates(word: String): List<String> {
        val out = LinkedHashSet<String>()
        for ((suffix, repl) in rules) {
            if (word.length > suffix.length + 1 && word.endsWith(suffix)) {
                out += word.dropLast(suffix.length) + repl
            }
        }
        // 자음 중복: running → run, bigger → big, stopped → stop
        for (suffix in listOf("ing", "ed", "er", "est")) {
            if (word.endsWith(suffix)) {
                val stem = word.dropLast(suffix.length)
                if (stem.length >= 3 && stem.last() == stem[stem.length - 2]) out += stem.dropLast(1)
            }
        }
        return out.toList()
    }

    /** OCR/입력 문자열을 사전 검색용으로 정리한다. ("Hello," → "hello", "dog's" → "dog") */
    fun normalize(raw: String): String {
        var w = raw.trim().lowercase()
            .replace('’', '\'')
            .replace(Regex("^[^a-z0-9]+|[^a-z0-9]+$"), "")
        if (w.endsWith("'s")) w = w.dropLast(2)
        return w.replace(Regex("\\s+"), " ")
    }
}
