package kr.engdict.app.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import kr.engdict.app.AppViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/**
 * 손글씨 입력의 흐름을 가짜 인식기로 확인한다: 왼쪽 칸, 오른쪽 칸, 번갈아 쓰기, 단어 쓰기, 후보 바꾸기.
 * 가짜 인식기는 불린 순서대로 정해 둔 글자를 돌려준다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class HandwritingFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class FakeEngine(vararg answers: List<String>) : HandwritingEngine {
        val queue = ArrayDeque(answers.toList())
        val calls = mutableListOf<Pair<Int, Boolean>>() // (획 수, 한 글자 모드)
        override suspend fun recognize(strokes: List<InkStroke>, area: Pair<Float, Float>, singleChar: Boolean, preContext: String): List<String> {
            calls += strokes.size to singleChar
            check(strokes.all { it.points.size == it.times.size }) { "점마다 시각이 있어야 함" }
            check(area.first > 0 && area.second > 0) { "칸 크기가 있어야 함" }
            return queue.removeFirstOrNull() ?: emptyList()
        }
    }

    private var opened: String? = null

    private fun start(method: InputMethod, engine: FakeEngine) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        app.getSharedPreferences("search", Context.MODE_PRIVATE).edit()
            .putString("input_method", method.name).putString("handwriting_engine", "Ocr").commit()
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        rule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                SearchScreen(vm = vm, onOpenWord = { opened = it }, onAbout = {}, engineOverride = engine)
            }
        }
        rule.waitForIdle()
    }

    /** 칸 안에 'ㄱ' 모양 획 하나를 긋는다. */
    private fun scribble(tag: String) {
        rule.onNodeWithTag(tag).performTouchInput {
            down(Offset(width * 0.3f, height * 0.3f))
            moveTo(Offset(width * 0.7f, height * 0.3f))
            moveTo(Offset(width * 0.7f, height * 0.7f))
            up()
        }
    }

    /** 손을 멈춘 뒤 자동 인식이 끝날 때까지 기다린다. */
    private fun idle() {
        // 한 번에 크게 건너뛰면 도중에 다시 시작된 타이머가 지나쳐 버려 조금씩 나눠 진행한다.
        repeat(16) {
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
        }
        settle()
    }

    /** 인식 코루틴이 결과를 반영할 때까지 기다린다. */
    private fun settle() {
        repeat(3) {
            Thread.sleep(200)
            rule.mainClock.advanceTimeBy(50)
            rule.waitForIdle()
        }
    }

    private fun typed(): String {
        // 검색창의 글자: 읽기 전용 TextField의 EditableText
        val node = rule.onNodeWithTag("query").fetchSemanticsNode()
        return node.config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
    }

    @Test fun leftBoxThenRightBox() {
        val engine = FakeEngine(listOf("c"), listOf("a"), listOf("t"))
        start(InputMethod.OneChar, engine)
        scribble("hwbox0"); idle()
        assertEquals("c", typed())
        scribble("hwbox1")
        idle()
        assertEquals("ca", typed())
        scribble("hwbox0"); idle()
        assertEquals("cat", typed())
        assertEquals(listOf(1 to true, 1 to true, 1 to true), engine.calls)
    }

    @Test fun switchingBoxCommitsPreviousImmediately() {
        val engine = FakeEngine(listOf("d"), listOf("o"), listOf("g"))
        start(InputMethod.OneChar, engine)
        scribble("hwbox0")
        scribble("hwbox1") // 기다리지 않고 바로 옆 칸
        settle()
        assertEquals("d", typed())
        scribble("hwbox0")
        settle()
        assertEquals("do", typed())
        idle()
        assertEquals("dog", typed())
    }

    @Test fun rightBoxFirst() {
        val engine = FakeEngine(listOf("가"), listOf("방"))
        start(InputMethod.OneChar, engine)
        scribble("hwbox1"); idle()
        scribble("hwbox0"); idle()
        assertEquals("가방", typed())
    }

    @Test fun failedCharShowsMessageAndCandidatesReplace() {
        val engine = FakeEngine(emptyList(), listOf("l", "i", "1"))
        start(InputMethod.OneChar, engine)
        scribble("hwbox0"); idle()
        assertEquals("", typed())
        rule.onNodeWithText("1번 칸의 글자를 읽지 못했어요. 다시 써 주세요.").assertExists()
        scribble("hwbox0"); idle()
        assertEquals("l", typed())
        rule.onNodeWithText("i").performClick()
        rule.waitForIdle()
        assertEquals("i", typed())
    }

    @Test fun searchButtonWaitsForLastChar() {
        val engine = FakeEngine(listOf("u"), listOf("p"))
        start(InputMethod.OneChar, engine)
        scribble("hwbox0"); idle()
        scribble("hwbox1")
        rule.onNodeWithText("찾기").performClick()
        settle()
        assertEquals("up", opened)
    }

    @Test fun wordMode() {
        val engine = FakeEngine(emptyList(), listOf("apple", "appie"))
        start(InputMethod.Word, engine)
        scribble("hwword"); idle()
        assertEquals("", typed())
        rule.onNodeWithText("읽지 못했어요", substring = true).assertExists()
        // 못 읽은 글씨는 지우지 않고 남겨 둔다. 한 획 더 쓰면 전체를 다시 읽는다.
        scribble("hwword"); idle()
        assertEquals("apple", typed())
        assertEquals(listOf(1 to false, 2 to false), engine.calls)
        rule.onNodeWithText("appie").performClick()
        rule.waitForIdle()
        assertEquals("appie", typed())
    }

    @Test fun mergeKoreanAndEnglishCandidates() {
        assertEquals(listOf("가", "7f", "rt"), DigitalInkEngine.merge(listOf(listOf("7f", "rt"), listOf("가"))))
        assertEquals(listOf("cat", "ca", "c4t"), DigitalInkEngine.merge(listOf(listOf("cat", "ca"), listOf("cat", "c4t"))))
        assertEquals("가방", CandidateText.replaceLast("가반", "반", "방"))
        // 한글만 고르면 알파벳 후보를, 영어만 고르면 한글 후보를 뺀다.
        assertEquals(listOf("우", "오"), DigitalInkEngine.onlyScript(listOf("o", "우", "오", "0x"), listOf("ko")))
        assertEquals(listOf("o", "a"), DigitalInkEngine.onlyScript(listOf("o", "오", "a"), listOf("en-US")))
        assertEquals(listOf("o", "오"), DigitalInkEngine.onlyScript(listOf("o", "오"), listOf("en-US", "ko")))
    }
}
