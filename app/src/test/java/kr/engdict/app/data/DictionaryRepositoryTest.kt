package kr.engdict.app.data

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/** 앱에 들어가는 실제 사전 DB(datapack/files/dictionary.db)로 검색 동작을 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class DictionaryRepositoryTest {
    // Robolectric은 테스트마다 앱 환경을 새로 만들므로 저장소도 테스트마다 새로 연다.
    private val repo by lazy { DictionaryRepository(ApplicationProvider.getApplicationContext()) }

    private fun en(q: String) = (repo.lookup(q) as? LookupResult.English)?.entry
    private fun ko(q: String) = (repo.lookup(q) as? LookupResult.Korean)?.entry

    @Test fun englishWordHasKoreanMeaningIpaAndAudio() {
        val e = en("apple")
        assertNotNull(e)
        assertTrue(e!!.senses.any { "사과" in it.ko })
        assertNotNull(e.ipa)
        assertNotNull(e.audio)
    }

    @Test fun inflectedEnglishFindsBaseForm() {
        assertEquals("run", en("ran")?.word)
        assertEquals("mouse", en("mice")?.word)
        assertEquals("study", en("studied")?.word)
        assertEquals("dog", en("Dogs")?.word)
        assertEquals("go", en("went")?.word)
        // 그 자체로 표제어인 단어는 그대로 보여 주고, 기본형은 따로 안내한다.
        assertEquals("better", en("better")?.word)
        val saw = en("saw")!!
        assertEquals("saw", saw.word)
        assertTrue("see" in saw.baseForms)
    }

    @Test fun rareWordHasMachineTranslation() {
        val e = en("ubiquitous")
        assertNotNull(e)
        assertTrue(e!!.senses.isNotEmpty())
    }

    @Test fun koreanWordAndForms() {
        assertTrue(ko("사과")!!.senses.any { it.en.contains("apple", ignoreCase = true) })
        assertEquals("학교", ko("학교에서")?.word)
        assertEquals("먹다", ko("먹었다")?.word)
        assertEquals("아름답다", ko("아름다운")?.word)
        assertEquals("가다", ko("갔다")?.word)
        assertEquals("예쁘다", ko("예뻐요")?.word)
        assertEquals("친구", ko("친구들과")?.word)
    }

    @Test fun ambiguousKoreanOffersChoices() {
        val juo = ko("주어의")!!
        assertEquals("주어", juo.word)
        assertTrue(juo.alternatives.toString(), juo.alternatives.any { it.first == "주다" })
        val na = ko("나는")!!
        assertEquals("나", na.word)
        assertTrue(na.alternatives.toString(), na.alternatives.any { it.first == "날다" })
        assertEquals("먹다", ko("먹으면서")?.word)
        assertEquals("쓰다", ko("쓴")?.word)
        assertEquals("없다", ko("없었다")?.word)
        assertTrue(ko("걸어서")!!.let { it.word == "걷다" || it.alternatives.any { a -> a.first == "걷다" } })
        assertTrue(ko("사과를")!!.alternatives.none { it.first == "사" })
    }

    @Test fun printKoreanSamples() {
        val words = listOf(
            "주어의", "나는", "보고", "가는", "먹었다", "먹으면서", "읽었어요", "아름다운", "빨간", "공부하는", "달리고",
            "학교에서", "친구들과", "하늘을", "사과를", "집에", "예뻐요", "갔다", "본", "쓴", "썼다", "만들었다", "좋아하는",
            "들었다", "걸어서", "추운", "더워요", "왔어요", "했다", "배가", "말을", "눈이", "싶어요", "있는", "없었다",
        )
        for (w in words) {
            val e = ko(w)
            println("KOSAMPLE $w -> ${e?.word} | ${e?.senses?.firstOrNull()?.en?.take(40)} | alts=${e?.alternatives?.map { it.first }}")
        }
    }

    @Test fun misspellingSuggestsCorrection() {
        val r = repo.lookup("recieve")
        assertTrue(r is LookupResult.NotFound)
        assertTrue((r as LookupResult.NotFound).didYouMean.toString(), "receive" in r.didYouMean)
    }

    @Test fun wrongFirstLetterStillSuggests() {
        val r = repo.lookup("nowledge") as LookupResult.NotFound
        assertTrue(r.didYouMean.toString(), "knowledge" in r.didYouMean)
    }

    @Test fun wordbookRoundTrip() {
        val wb = WordbookRepository(ApplicationProvider.getApplicationContext())
        wb.add("apple", "사과", "en")
        assertTrue(wb.contains("apple"))
        wb.recordAnswer("apple", false)
        assertEquals(1, wb.all().first { it.word == "apple" }.wrong)
        wb.remove("apple")
        assertTrue(!wb.contains("apple"))
    }

    @Test fun autocomplete() {
        assertTrue(repo.suggestions("appl").contains("apple"))
        assertTrue(repo.suggestions("사").contains("사과"))
    }

    @Test fun idiomSearchHandlesInflectionAndPlaceholders() {
        assertEquals("look forward to", repo.searchIdioms("look forward to").first().phrase)
        assertEquals("look forward to", repo.searchIdioms("looked forward to").first().phrase)
        assertEquals("make up one's mind", repo.searchIdioms("made up my mind").first().phrase)
        assertTrue(repo.searchIdioms("take care").any { it.phrase == "take care" })
        // 숙어 문장을 검색하면 바로 그 숙어 화면이 열린다.
        assertEquals("look forward to", en("looking forward to")?.word)
        assertEquals("give up", en("gave up")?.word)
    }

    @Test fun wordPageListsItsIdioms() {
        val look = repo.idiomsWith("look").map { it.phrase }
        assertTrue(look.toString(), "look up" in look && "look forward to" in look && "look after" in look)
        assertTrue(repo.idiomsWith("look").all { it.meaning.isNotBlank() })
    }

    @Test fun idiomFoundInABookLine() {
        val line = "We are looking forward to the trip".split(' ')
        val hits = repo.idiomsInLine(line, line.indexOf("forward")).map { it.phrase }
        assertTrue(hits.toString(), "look forward to" in hits)
        val line2 = "She finally made up her mind".split(' ')
        assertTrue(repo.idiomsInLine(line2, line2.indexOf("mind")).any { it.phrase == "make up one's mind" })
        // 숙어가 아닌 줄
        val line3 = "The cat sat on the mat".split(' ')
        assertTrue(repo.idiomsInLine(line3, 1).none { it.phrase.split(' ').size > 3 })
    }

    @Test fun printIdiomSamples() {
        for (q in listOf("look", "take", "break the ice", "piece of cake", "by the way", "put off", "get along")) {
            println("IDIOM $q -> " + repo.searchIdioms(q, 6).joinToString { "${it.phrase}=${it.meaning.take(20)}" })
        }
    }

    @Test fun moreEnglishIdiomsFromWiktionary() {
        assertEquals("break the ice", repo.searchIdioms("break the ice").first().phrase)
        assertEquals("under the weather", repo.searchIdioms("under the weather").first().phrase)
        val e = en("hit the books")
        assertNotNull(e)
        assertTrue(e!!.senses.isNotEmpty())
        assertEquals("take care of", en("took care of")?.word)
    }

    @Test fun koreanIdioms() {
        assertEquals("발이 넓다", repo.searchIdioms("발이 넓어서").first().phrase)
        assertTrue(repo.searchIdioms("시치미").any { it.phrase == "시치미를 떼다" })
        assertEquals("시치미를 떼다", ko("시치미를 떼다")?.word)
        assertTrue(repo.idiomsWith("발").any { it.phrase == "발이 넓다" })
        assertTrue(repo.searchIdioms("식은 죽 먹기").first().meaning.isNotBlank())
    }

    /** 국립국어원 한국어기초사전: 뜻을 먼저 보여 주고, 관용구 표기 약속(미역국(을) 먹다)을 풀어 찾는다. */
    @Test fun krdictMeaningsAndIdioms() {
        val nun = ko("눈")!!
        assertTrue(nun.senses.first().en, nun.senses.first().en.startsWith("eye — "))
        assertEquals("krdict", nun.senses.first().src)
        assertTrue(repo.searchIdioms("미역국").any { it.phrase == "미역국을 먹다" })
        assertEquals("미역국을 먹다", ko("미역국 먹다")?.word)
        assertEquals("눈이 높다", repo.searchIdioms("눈이 높아서").first().phrase)
        assertTrue(repo.idiomsWith("손").any { it.phrase == "손이 크다" })
        println("KRDICT 미역국을 먹다: " + ko("미역국을 먹다")!!.senses.first().en)
        println("KRDICT examples 학교: " + ko("학교")!!.examples.take(3))
    }
}
