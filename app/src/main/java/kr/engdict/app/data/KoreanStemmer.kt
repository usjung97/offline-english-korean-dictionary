package kr.engdict.app.data

/**
 * 한국어 어절(예: "학교에서", "친구들과", "먹었다")을 사전 검색용 후보로 바꾼다.
 * 동사·형용사 활용(먹었다 → 먹다)은 DB의 ko_forms 표로 처리하고, 여기서는 조사와 복수 접미사를 뗀다.
 */
object KoreanStemmer {
    // 긴 조사부터 확인해야 "에서"를 "서"로 자르는 일이 없다.
    private val particles = listOf(
        "에서부터", "으로부터", "에게서", "한테서", "이라도", "까지는", "에서는", "에게는", "으로는",
        "까지", "부터", "에서", "에게", "한테", "께서", "으로", "처럼", "보다", "마다", "조차", "마저",
        "이나", "이랑", "하고", "이며", "라도", "에는", "와는", "과는", "로는", "도록",
        "은", "는", "이", "가", "을", "를", "의", "에", "도", "만", "와", "과", "로", "랑", "나", "께", "요",
    )

    fun normalize(raw: String): String =
        raw.trim().replace(Regex("[^가-힣ㄱ-ㅎㅏ-ㅣa-zA-Z0-9 ]"), "").replace(Regex("\\s+"), " ")

    /** 원래 어절을 맨 앞에 두고, 조사·'들'을 뗀 후보를 이어 붙인다. */
    fun candidates(raw: String): List<String> {
        val word = normalize(raw)
        if (word.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        out += word
        var stem = word
        repeat(2) { // "친구들과" → "친구들" → "친구"
            val p = particles.firstOrNull { stem.length > it.length && stem.endsWith(it) }
            if (p != null) {
                stem = stem.dropLast(p.length)
                out += stem
            }
            if (stem.length > 1 && stem.endsWith("들")) {
                stem = stem.dropLast(1)
                out += stem
            }
        }
        // "공부했다", "공부하는" → "공부하다" / "공부"
        val ha = Regex("^(.+?)(했다|했어요|했습니다|합니다|해요|하는|하고|하면|해서|했던|할)$").find(word)
        if (ha != null) {
            out += ha.groupValues[1] + "하다"
            out += ha.groupValues[1]
        }
        return out.toList()
    }
}
