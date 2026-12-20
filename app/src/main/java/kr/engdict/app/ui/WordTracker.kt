package kr.engdict.app.ui

/** 실시간 인식 결과를 모아 흔들림 없이 '확정된 단어'를 고른다. */
class WordTracker {
    private val recent = ArrayDeque<String?>()
    private var forced = false
    private var forcedPending = false

    /** 새로 읽힌 글자를 넣고, 확정되면 그 단어를 돌려준다. */
    fun offer(cand: String?): String? {
        if (forced) {
            if (cand == null) return null
            forced = false
            forcedPending = true
            recent.clear(); recent.addLast(cand)
            return cand
        }
        recent.addLast(cand)
        while (recent.size > 3) recent.removeFirst()
        if (cand == null) return null
        return cand.takeIf { c -> recent.count { it.equals(c, ignoreCase = true) } >= 2 }
    }

    fun reset(force: Boolean) { recent.clear(); forced = force }

    /** 조준선을 눌러 확정된 경우 한 번만 true (같은 단어라도 다시 찾게 한다). */
    fun consumeForced(): Boolean = forcedPending.also { forcedPending = false }
}
