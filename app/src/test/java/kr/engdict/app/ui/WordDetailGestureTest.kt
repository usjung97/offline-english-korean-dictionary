package kr.engdict.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import kr.engdict.app.AppViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File

/** 단어 화면: 길게 눌렀다 떼면 그 단어로, 끌면 선택 + 메뉴, 두 번 누르면 처음 화면으로. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class WordDetailGestureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val opened = mutableListOf<String>()
    private var home = 0

    private fun show(word: String) {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        rule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                WordDetailScreen(vm, word, onBack = {}, onOpenWord = { opened += it }, backLabel = "apple", onHome = { home++ })
            }
        }
        repeat(20) { rule.mainClock.advanceTimeBy(100); Thread.sleep(50) }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").mkdirs()
        File("build/screenshots/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun longPressOpensWordUnderFinger() {
        show("사과")
        // 영어 뜻 "1. apple ..." 의 'apple' 위를 길게 누른다.
        val node = rule.onAllNodesWithText("1. ", substring = true).onFirst()
        node.performTouchInput { longClick(Offset(120f, height / 2f)) }
        rule.waitForIdle()
        assertEquals(1, opened.size)
        assertTrue(opened[0], opened[0].isNotBlank() && !opened[0].contains("1"))
    }

    @Test fun dragSelectsAndShowsMenu() {
        show("look")
        // 첫 번째 뜻 글자(LookupText)를 길게 누른 채 오른쪽으로 끈다.
        val target = rule.onAllNodes(androidx.compose.ui.test.hasClickAction().not() and androidx.compose.ui.test.hasText("보", substring = true)).onFirst()
        target.performTouchInput {
            down(Offset(20f, height / 2f))
            advanceEventTime(800)
            moveTo(Offset(width * 0.8f, height / 2f))
            advanceEventTime(100)
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithText("사전 찾기:", substring = true).assertIsDisplayed()
        shot("word_drag_menu")
        assertEquals(0, opened.size)
    }

    @Test fun doubleTapGoesHome() {
        show("look")
        rule.onNodeWithText("예문").performTouchInput { doubleClick() }
        rule.waitForIdle()
        assertEquals(1, home)
        shot("word_back_label")
    }
}
