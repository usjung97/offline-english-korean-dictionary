package kr.engdict.app.data

/** 틀린 영어 철자에 대한 "혹시 이 단어?" 후보를 고른다. */
object SpellCorrector {

    /** 제한된 Damerau-Levenshtein 거리(인접 글자 바꿈 포함). [limit]을 넘으면 limit+1을 돌려준다. */
    fun distance(a: String, b: String, limit: Int = 2): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        val n = a.length
        val m = b.length
        var prev2 = IntArray(m + 1)
        var prev = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, prev2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > limit) return limit + 1
            val t = prev2; prev2 = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    /**
     * [candidates]: (단어, 빈도) 목록. 거리가 가까운 순, 같으면 자주 쓰는 단어 순으로 [max]개를 고른다.
     */
    fun suggest(word: String, candidates: List<Pair<String, Int>>, max: Int = 5): List<String> {
        val w = word.lowercase()
        val limit = if (w.length <= 4) 1 else 2
        return candidates.asSequence()
            .map { (c, freq) -> Triple(c, distance(w, c.lowercase(), limit), freq) }
            .filter { it.second in 1..limit }
            .sortedWith(compareBy<Triple<String, Int, Int>> { it.second }.thenByDescending { it.third })
            .map { it.first }
            .distinct()
            .take(max)
            .toList()
    }
}
