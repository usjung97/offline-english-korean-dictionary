package kr.engdict.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 발음기호의 강세 음절 찾기. */
class StressIpaTest {
    private fun primary(ipa: String) = StressIpa.find(ipa).filter { it.primary }.map { ipa.substring(it.range.first, it.range.last + 1) }
    private fun secondary(ipa: String) = StressIpa.find(ipa).filter { !it.primary }.map { ipa.substring(it.range.first, it.range.last + 1) }

    @Test fun stressedSyllables() {
        assertEquals(listOf("æ"), primary("/ˈæpəl/"))
        assertEquals(listOf("næ"), primary("/bəˈnænə/"))
        assertEquals(listOf("wɔ"), primary("/ˈwɔ.tɚ/"))
        assertEquals(listOf("meɪ"), primary("/təˈmeɪ.toʊ/"))
        assertEquals(listOf("laɪ"), primary("/ˈlaɪˌbɹɛɹ.i/"))
        assertEquals(listOf("bɹɛɹ"), secondary("/ˈlaɪˌbɹɛɹ.i/"))
        assertEquals(listOf("kæt"), primary("/kˈæt/".replace("kˈ", "ˈk"))) // 기호가 자음 앞
        assertEquals(listOf("æt"), primary("/kˈæt/")) // espeak식: 기호가 모음 바로 앞
        assertEquals(listOf("ɪn"), primary("/ˈɪntəɹəstɪŋ/"))
        assertEquals(emptyList<String>(), primary("/ðə/"))
    }

    @Test fun patterns() {
        assertEquals("○●○", StressIpa.pattern("/bəˈnænə/"))
        assertEquals("●○", StressIpa.pattern("/ˈæpəl/"))
        assertEquals("●◐○", StressIpa.pattern("/ˈlaɪˌbɹɛɹ.i/"))
        assertEquals("○●○○", StressIpa.pattern("/fəˈtɑ.ɡɹə.fi/"))
        assertNull(StressIpa.pattern("/ɹid/")) // 한 음절
        assertNull(StressIpa.pattern("/ðə/"))
    }
}
