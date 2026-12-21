package kr.engdict.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 설정 탭에서 고르는 값들. 화면이 바로 바뀌도록 Compose 상태로 들고 있고, 바꿀 때마다 저장한다.
 * 앱을 켤 때 [load]를 한 번 부른다.
 */
object AppSettings {
    enum class StartScreen(val label: String) { Camera("카메라"), Search("검색") }

    /** 손글씨를 멈춘 뒤 자동으로 읽기까지 기다리는 시간(기본 시간에 곱하는 값). */
    enum class HandwritingWait(val label: String, val factor: Float) {
        Fast("빠르게", 0.7f), Normal("보통", 1f), Slow("느리게", 1.5f)
    }

    enum class Theme(val label: String) { System("휴대폰 설정"), Light("밝게"), Dark("어둡게") }

    private const val PREFS = "settings"
    private const val KEY_START = "start_screen"
    private const val KEY_WAIT = "handwriting_wait"
    private const val KEY_THEME = "theme"

    var startScreen by mutableStateOf(StartScreen.Camera)
        private set
    var handwritingWait by mutableStateOf(HandwritingWait.Normal)
        private set
    var theme by mutableStateOf(Theme.System)
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        startScreen = enumOr(p.getString(KEY_START, null), StartScreen.Camera)
        handwritingWait = enumOr(p.getString(KEY_WAIT, null), HandwritingWait.Normal)
        theme = enumOr(p.getString(KEY_THEME, null), Theme.System)
    }

    fun setStartScreen(context: Context, v: StartScreen) { startScreen = v; save(context, KEY_START, v.name) }
    fun setHandwritingWait(context: Context, v: HandwritingWait) { handwritingWait = v; save(context, KEY_WAIT, v.name) }
    fun setTheme(context: Context, v: Theme) { theme = v; save(context, KEY_THEME, v.name) }

    private fun save(context: Context, key: String, value: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value).apply()

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        runCatching { enumValueOf<T>(name!!) }.getOrDefault(default)
}
