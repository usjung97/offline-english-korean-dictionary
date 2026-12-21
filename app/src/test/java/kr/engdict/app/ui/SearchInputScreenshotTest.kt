package kr.engdict.app.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import kr.engdict.app.AppViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File

/** 검색 화면의 입력 방법(한 글자씩·단어 쓰기·말하기, 검색창은 키보드) 배치를 이미지로 저장해 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class SearchInputScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun save(bmp: Bitmap, name: String) {
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun shoot(name: String, method: InputMethod, query: String? = null) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        app.getSharedPreferences("search", Context.MODE_PRIVATE).edit().putString("input_method", method.name)
            .putString("handwriting_engine", "InkAuto").commit()
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        rule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                SearchScreen(vm = vm, onOpenWord = {})
            }
        }
        rule.waitForIdle()
        if (query != null) rule.onNodeWithTag("query").performTextInput(query)
        // 검색어 제안·사전 준비가 백그라운드에서 끝날 때까지 기다린다(다음 테스트로 새어 나가지 않게).
        rule.mainClock.advanceTimeBy(500)
        Thread.sleep(1500)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        save(bmp, name)
    }

    @Test fun suggestionsWithScrollbar() = shoot("search_suggestions", InputMethod.OneChar, "app")
    @Test fun oneChar() = shoot("search_one_char", InputMethod.OneChar)

    /** 예상 단어 "크게 보기"를 열었다가 돌아오면 손글씨 칸과 검색어가 그대로다. */
    @Test fun bigSuggestionListOpensAndCloses() {
        shoot("search_one_char_typed", InputMethod.OneChar, "app")
        rule.onNodeWithTag("bigListOpen").performClick()
        rule.waitForIdle()
        Thread.sleep(800)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        save(bmp, "search_big_list")
        rule.onNodeWithTag("hwbox0").assertDoesNotExist()
        rule.onNodeWithTag("bigListClose").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("hwbox0").assertExists()
        rule.onNodeWithTag("query").assert(hasText("app"))
    }
    @Test fun word() = shoot("search_word", InputMethod.Word)
    @Test fun voice() = shoot("search_voice", InputMethod.Voice)

    /** 인식기에 넣는 그림: 쓴 부분만 잘라 흰 바탕에 검은 글씨로, 여백을 두고 그린다. */
    @Test fun inkIsRenderedForRecognizer() {
        // 'ㄱ'과 'ㅏ' 비슷한 획 + 점 하나
        val strokes = listOf(
            listOf(Offset(100f, 100f), Offset(300f, 100f), Offset(300f, 400f)),
            listOf(Offset(400f, 80f), Offset(400f, 420f)),
            listOf(Offset(400f, 250f), Offset(470f, 250f)),
            listOf(Offset(200f, 500f)),
        )
        val bmp = HandwritingImage.render(strokes)
        assertNotNull(bmp)
        bmp!!
        assertEquals(android.graphics.Color.WHITE, bmp.getPixel(0, 0))
        var dark = 0
        for (x in 0 until bmp.width step 2) for (y in 0 until bmp.height step 2) {
            if (android.graphics.Color.red(bmp.getPixel(x, y)) < 100) dark++
        }
        assertTrue("글씨가 그려져야 함: $dark", dark > 200)
        save(bmp, "handwriting_render")
    }
}

/** 사전 데이터 받기 화면(처음 실행할 때). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class DataSetupScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun firstRun() {
        rule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) { DataSetupScreen(update = false, onReady = {}) }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "data_setup.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
