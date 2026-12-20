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

    /** 마지막 글자의 받침을 [from]에서 [to]로 바꾼다(받침 번호: ㄷ=7, ㄹ=8). 해당 받침이 아니면 null. */
    private fun withFinal(stem: String, from: Int, to: Int): String? {
        val c = stem.last()
        if (c !in '가'..'힣') return null
        val code = c - '가'
        if (code % 28 != from) return null
        return stem.dropLast(1) + ('가' + (code - from + to))
    }

    /** 한 글자라도 조사를 떼고 명사로 볼 만한 흔한 단어(나는 → 나, 집에 → 집). */
    val commonShortNouns = setOf(
        "나", "너", "저", "제", "내", "네", "그", "우리", "누구", "뭐", "집", "책", "물", "밥", "돈", "옷", "눈", "손",
        "발", "꽃", "개", "차", "산", "강", "길", "문", "방", "몸", "맛", "힘", "해", "별", "땅", "배", "말", "약",
    )

    // 긴 어미부터 확인한다. 활용형 표(ko_forms)에 없는 형태를 위한 보조 규칙이라 대략적이다.
    private val endings = listOf(
        "었습니다", "았습니다", "였습니다", "으면서", "으니까", "었어요", "았어요", "였어요", "습니다",
        "면서", "니까", "어서", "아서", "어요", "아요", "는데", "지만", "으면", "었다", "았다", "였다",
        "으며", "도록", "려고", "으러", "어도", "아도", "었던", "았던", "겠다", "는", "고", "면", "며", "게", "지", "기", "던", "러", "어", "아",
    )

    /** 어미를 떼고 '다'를 붙인 기본형 후보(먹으면서 → 먹다, 읽었어요 → 읽다). 실제로 사전에 있는지는 호출하는 쪽에서 확인한다. */
    fun verbStems(raw: String): List<String> {
        val word = normalize(raw)
        if (word.length < 2) return emptyList()
        val out = LinkedHashSet<String>()
        for (e in endings) {
            if (word.length > e.length && word.endsWith(e)) {
                val stem = word.dropLast(e.length)
                out += stem + "다"
                // ㄷ 불규칙: 걸어서 → 걷다, 들었다 → 듣다 (모음 어미 앞에서 ㄷ이 ㄹ로 바뀜)
                if (e.first() in "어아으었았") withFinal(stem, from = 8, to = 7)?.let { out += it + "다" }
            }
        }
        return out.toList()
    }
}
