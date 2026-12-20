package kr.engdict.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordTrackerTest {
    @Test fun twoOfThreeConfirms() {
        val t = WordTracker()
        assertNull(t.offer("apple"))
        assertEquals("apple", t.offer("apple"))
        // 다른 단어로 옮기면 두 번째에 바로 바뀐다.
        assertNull(t.offer("banana"))
        assertEquals("banana", t.offer("banana"))
        // 한 번 잘못 읽혀도(banan) 확정이 유지된다.
        assertNull(t.offer("banan"))
        assertEquals("banana", t.offer("banana"))
    }

    @Test fun tapForcesNextReading() {
        val t = WordTracker()
        t.offer("apple"); t.offer("apple")
        t.reset(force = true)
        assertNull(t.offer(null))              // 글자가 없으면 기다린다
        assertEquals("apple", t.offer("apple")) // 같은 단어라도 바로 다시 확정
        assertTrue(t.consumeForced())
        assertFalse(t.consumeForced())
    }
}
