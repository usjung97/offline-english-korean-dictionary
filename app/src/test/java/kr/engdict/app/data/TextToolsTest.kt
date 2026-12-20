package kr.engdict.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextToolsTest {
    @Test fun koreanParticlesAreStripped() {
        assertTrue("학교" in KoreanStemmer.candidates("학교에서"))
        assertTrue("친구" in KoreanStemmer.candidates("친구들과"))
        assertTrue("공부하다" in KoreanStemmer.candidates("공부했다"))
        assertEquals("학교에서", KoreanStemmer.candidates("학교에서").first())
    }

    @Test fun spellDistance() {
        assertEquals(1, SpellCorrector.distance("recieve", "receive")) // 자리 바뀜 1회
        assertEquals(1, SpellCorrector.distance("aple", "apple"))
        assertTrue(SpellCorrector.distance("cat", "elephant") > 2)
    }

    @Test fun spellSuggestPrefersFrequentWords() {
        val c = listOf("receive" to 500, "recieved" to 0, "relieve" to 50)
        assertEquals("receive", SpellCorrector.suggest("recieve", c).first())
    }

    @Test fun scriptDetection() {
        assertTrue(Script.isKorean("사과"))
        assertTrue(!Script.isKorean("apple"))
    }

    @Test fun englishMorphy() {
        assertTrue("run" in Morphy.candidates("running"))
        assertTrue("box" in Morphy.candidates("boxes"))
    }
}

class HandwritingTextTest {
    private fun clean(s: String, one: Boolean) = kr.engdict.app.ui.HandwritingText.clean(s, one)

    @org.junit.Test fun singleCharacters() {
        org.junit.Assert.assertEquals("가", clean("가", true))
        org.junit.Assert.assertEquals("l", clean("1", true))
        org.junit.Assert.assertEquals("o", clean("O", true))
        org.junit.Assert.assertEquals("a", clean(" A.", true))
        org.junit.Assert.assertEquals("", clean("…", true))
    }

    @org.junit.Test fun words() {
        org.junit.Assert.assertEquals("apple", clean("Apple", false))
        org.junit.Assert.assertEquals("hello", clean("he11o", false))
        org.junit.Assert.assertEquals("사과", clean("사과.", false))
        org.junit.Assert.assertEquals("look up", clean("Look\nup", false))
    }
}

class WordbookArrangeTest {
    private fun item(w: String, lang: String, t: Long) = WordbookItem(w, "", lang, t, 0, 0)
    private val items = listOf(
        item("banana", "en", 3), item("사과", "ko", 1), item("Apple", "en", 2), item("가방", "ko", 4), item("cherry", "en", 5),
    )
    private fun words(f: kr.engdict.app.ui.WordbookFilter, s: kr.engdict.app.ui.WordbookSort) =
        kr.engdict.app.ui.arrangeWordbook(items, f, s).map { it.word }

    @org.junit.Test fun filterAndSort() {
        org.junit.Assert.assertEquals(listOf("Apple", "banana", "cherry", "가방", "사과"),
            words(kr.engdict.app.ui.WordbookFilter.All, kr.engdict.app.ui.WordbookSort.Alphabet))
        org.junit.Assert.assertEquals(listOf("cherry", "banana", "Apple"),
            words(kr.engdict.app.ui.WordbookFilter.EnKo, kr.engdict.app.ui.WordbookSort.Newest))
        org.junit.Assert.assertEquals(listOf("사과", "가방"),
            words(kr.engdict.app.ui.WordbookFilter.KoEn, kr.engdict.app.ui.WordbookSort.Oldest))
    }
}
