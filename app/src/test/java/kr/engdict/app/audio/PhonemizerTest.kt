package kr.engdict.app.audio

import androidx.test.core.app.ApplicationProvider
import kr.engdict.app.data.DictionaryRepository
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File

/** 실제 사전 DB의 발음 표로 문장을 발음기호로 바꾸는지 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class PhonemizerTest {
    private val repo by lazy { DictionaryRepository(ApplicationProvider.getApplicationContext()) }
    private val ph by lazy { Phonemizer { repo.phonemes(it) } }

    @Test fun wordsComeFromTheTable() {
        assertEquals("ˈæpəl.", ph.phonemize("apple"))
        assertEquals("kˈæt.", ph.phonemize("Cat"))
        // 한 단어만 읽을 때는 기능어도 강세를 유지한다.
        assertEquals("ðˈeɪ.", ph.phonemize("they"))
    }

    @Test fun sentenceKeepsPunctuationAndReducesFunctionWords() {
        assertEquals("ðə kˈæt ɪz ˈɑːn ðə tˈeɪbəl.", ph.phonemize("The cat is on the table."))
        assertEquals("ˈæpəl, bənˈænə!", ph.phonemize("apple, banana!"))
        assertEquals("ˈæpəl, bənˈænə.", ph.phonemize("apple, banana"))
    }

    @Test fun unknownWordsAndNumbersStillProduceSound() {
        assertEquals(ph.phonemize("twenty one"), ph.phonemize("21"))
        assertTrue(ph.phonemize("Zorblax").isNotBlank())
        // 어미 처리: 표에 없는 활용형도 기본형 + 어미 소리
        assertTrue(ph.word("unfriendliest").isNotBlank())
    }

    @Test fun everySymbolIsKnownToTheVoice() {
        val cfg = JSONObject(File("../datapack/files/tts/en_US-norman-medium.onnx.json").readText())
        val map = PiperVoice.phonemeIdMap(cfg)
        val samples = SAMPLES.map { ph.phonemize(it) }
        for (s in samples) {
            val unknown = s.codePoints().toArray().filter { it != ' '.code && it !in map }
            assertTrue("$s: ${unknown.map { Character.toChars(it).concatToString() }}", unknown.isEmpty())
            val ids = PiperVoice.phonemeIds(s, map)
            assertEquals(1L, ids.first()) // ^
            assertEquals(2L, ids.last()) // $
        }
        // 음성 품질 확인용(사람이 듣거나 음성 인식으로 비교): build/phonemes.tsv
        File("build").mkdirs()
        File("build/phonemes.tsv").writeText(SAMPLES.zip(samples).joinToString("\n") { "${it.first}\t${it.second}" })
    }

    companion object {
        val SAMPLES = listOf(
            "apple", "dictionary", "pronunciation", "beautiful", "elephant", "yesterday",
            "I like to read books in the library.",
            "She is going to school with her friends.",
            "The weather was very cold yesterday, so we stayed at home.",
            "Can you help me carry these boxes?",
            "My brother has 3 cats and 12 fish.",
            "We watched a movie about dinosaurs.",
            "He didn't finish his homework.",
            "What time does the train leave?",
        )
    }
}
