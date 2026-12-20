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
