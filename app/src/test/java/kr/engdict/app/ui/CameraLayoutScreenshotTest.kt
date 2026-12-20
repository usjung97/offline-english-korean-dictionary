package kr.engdict.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kr.engdict.app.AppViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

/**
 * 카메라 위 조작 화면을 이미지로 저장해 배치를 눈으로 확인한다(카메라 미리보기 대신 회색 배경).
 * 저장 위치: app/build/screenshots/
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class CameraLayoutScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shoot(
        name: String, word: String?, paused: Boolean = false, mode: LangMode = LangMode.Auto, y: Float = 0.30f,
        line: String? = null,
    ) {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val result = word?.let { runBlocking { vm.lookup(it) } }
        val idioms = if (line != null && word != null) {
            val words = line.split(' ')
            runBlocking { vm.idiomsInLine(words, words.indexOf(word)) }
        } else emptyList()
        rule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF8D8D8D), Color(0xFF5A5A5A))))) {
                    LiveControls(
                        vm = vm, onOpenWord = {}, paused = paused, onTogglePause = {},
                        reading = word, shownWord = word, result = result, idioms = idioms, reticleY = y, mode = mode, onMode = {},
                        torch = false, onTorch = {}, onTap = {}, onMove = {}, onMoveEnd = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun english() = shoot("camera_english", "apple")
    @Test fun koreanChoices() = shoot("camera_korean", "나는", mode = LangMode.KoEn)
    @Test fun pausedLongEntry() = shoot("camera_paused_long", "run", paused = true, mode = LangMode.EnKo)
    @Test fun idiomInLine() = shoot("camera_idiom", "forward", mode = LangMode.EnKo, line = "We are looking forward to the trip")
    @Test fun empty() = shoot("camera_empty", null, y = 0.5f)
}
