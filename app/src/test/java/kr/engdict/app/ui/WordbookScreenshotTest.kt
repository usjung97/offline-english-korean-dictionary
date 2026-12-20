package kr.engdict.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.WordbookRepository
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File

/** 단어장(필터·정렬) 화면을 이미지로 저장해 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class WordbookScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun wordbook() {
        val repo = WordbookRepository(ApplicationProvider.getApplicationContext())
        listOf("apple" to "사과", "사과" to "apple", "look forward to" to "기대하다", "bridge" to "다리", "학교" to "school")
            .forEachIndexed { i, (w, m) ->
                repo.add(w, m, if (w[0] in 'a'..'z') "en" else "ko")
                Thread.sleep(5)
            }
        repo.close()
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        Thread.sleep(1500)
        rule.setContent { MaterialTheme(colorScheme = lightColorScheme()) { WordbookScreen(vm, onOpenWord = {}) } }
        rule.waitForIdle()
        Thread.sleep(500)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").mkdirs()
        File("build/screenshots/wordbook.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
