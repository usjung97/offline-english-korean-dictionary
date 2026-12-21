package kr.engdict.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 단어 화면에서 길게 눌러 고르는 단어의 경계. */
class LookupWordsTest {
    private fun pick(text: String, at: Int) = LookupWords.wordAt(text, at)?.let { text.substring(it.first, it.last + 1) }

    @Test fun englishWords() {
        val t = "He looked after the 'baby'."
        assertEquals("looked", pick(t, 5))
        assertEquals("after", pick(t, t.indexOf("after") + 4))
        assertEquals("baby", pick(t, t.indexOf("baby")))
        assertEquals("baby", pick(t, t.indexOf("baby") + 4)) // 단어 바로 뒤를 눌러도 앞 단어
        assertNull(pick("  ", 1))
        assertEquals("don't", pick("I don't know", 3))
        assertEquals("well-known", pick("a well-known song", 6))
    }

    @Test fun koreanWordsKeepEndings() {
        val t = "1. 그가 사과를 주어의 자리에"
        assertEquals("사과를", pick(t, t.indexOf("사과")))
        assertEquals("주어의", pick(t, t.indexOf("주어의") + 1))
        assertEquals("1", pick(t, 0)) // 숫자는 영어·숫자 덩어리로 본다
    }

    @Test fun extendSelectionByWords() {
        val t = "We look after our dog."
        val anchor = LookupWords.wordAt(t, t.indexOf("look"))!!
        val r = LookupWords.extend(t, anchor, t.indexOf("after") + 2)
        assertEquals("look after", t.substring(r.first, r.last + 1))
        val back = LookupWords.extend(t, anchor, 0)
        assertEquals("We look", t.substring(back.first, back.last + 1))
    }

    @Test fun cleanForLookup() {
        assertEquals("look after", LookupWords.clean(" look  after, "))
        assertEquals("사과를", LookupWords.clean("“사과를”"))
    }
}
