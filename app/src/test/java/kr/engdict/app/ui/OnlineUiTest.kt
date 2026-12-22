package kr.engdict.app.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.AppSettings
import kr.engdict.app.data.OnlineDictionary
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File

/** 온라인 사전을 켰지만 인터넷이 없을 때: 버튼은 회색으로 누를 수 없고, 못 찾은 단어도 오프라인 화면에 머문다. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class OnlineUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @After fun off() = AppSettings.setOnlineDict(app, OnlineDictionary.Choice.Off)

    private fun settle() { repeat(20) { rule.mainClock.advanceTimeBy(100); Thread.sleep(40) }; rule.waitForIdle() }

    private fun shot(name: String) {
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").mkdirs()
        File("build/screenshots/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun offlineNotFoundStaysOfflineAndButtonIsDisabled() {
        AppSettings.setOnlineDict(app, OnlineDictionary.Choice.Naver)
        assertTrue(!OnlineDictionary.online)
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        rule.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                WordDetailScreen(vm, "qzxwvbnm", onBack = {}, onOpenWord = {})
            }
        }
        settle()
        rule.onNodeWithTag("onlineToggle").assertIsNotEnabled()
        rule.onNodeWithTag("onlineDict").assertDoesNotExist()
        shot("online_offline_word")
    }

    @Test fun searchButtonIsGrayWithoutInternet() {
        AppSettings.setOnlineDict(app, OnlineDictionary.Choice.Naver)
        rule.setContent { MaterialTheme(colorScheme = lightColorScheme()) { Column { OnlineSearchButton("qzxwvbnm") } } }
        settle()
        rule.onNodeWithTag("onlineSearch").assertIsNotEnabled()
        rule.onNodeWithText("인터넷 연결 없음", substring = true).assertExists()
    }

    @Test fun cardButtonIsGrayWithoutInternet() {
        AppSettings.setOnlineDict(app, OnlineDictionary.Choice.Naver)
        rule.setContent { MaterialTheme(colorScheme = lightColorScheme()) { Column { OnlineCardButton("apple") } } }
        settle()
        rule.onNodeWithTag("onlineCard").assertIsNotEnabled()
    }

    @Test fun hiddenWhenOnlineDictionaryIsOff() {
        AppSettings.setOnlineDict(app, OnlineDictionary.Choice.Off)
        rule.setContent { MaterialTheme(colorScheme = lightColorScheme()) { Column { OnlineSearchButton("apple"); OnlineCardButton("apple") } } }
        settle()
        rule.onNodeWithTag("onlineSearch").assertDoesNotExist()
        rule.onNodeWithTag("onlineCard").assertDoesNotExist()
    }

    @Test fun settingsShowsOnlineSection() {
        AppSettings.setOnlineDict(app, OnlineDictionary.Choice.Naver)
        rule.setContent { MaterialTheme(colorScheme = lightColorScheme()) { AboutScreen() } }
        settle()
        rule.onNodeWithText("연결 확인").assertExists()
        rule.onNodeWithText("없는 단어는 온라인으로").assertExists()
        shot("settings_online")
    }
}
