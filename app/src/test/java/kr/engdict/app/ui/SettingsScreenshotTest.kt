package kr.engdict.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File

/** 아래쪽 메인 메뉴의 "설정" 탭 화면을 이미지로 저장해 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class SettingsScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun settingsTab() {
        val tabs = listOf("카메라" to Icons.Filled.CameraAlt, "검색" to Icons.Filled.Search,
            "단어장" to Icons.Filled.Bookmarks, "퀴즈" to Icons.Filled.Quiz, "설정" to Icons.Filled.Settings)
        rule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Scaffold(bottomBar = {
                    NavigationBar {
                        tabs.forEach { (l, i) ->
                            NavigationBarItem(selected = l == "설정", onClick = {}, icon = { Icon(i, l) }, label = { Text(l) })
                        }
                    }
                }) { p -> AboutScreen(modifier = Modifier.padding(p)) }
            }
        }
        rule.waitForIdle()
        Thread.sleep(500)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").mkdirs()
        File("build/screenshots/settings.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
