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

    /** 카메라를 켤 때의 배율. [Last]는 마지막으로 손가락으로 맞춘 배율. 켠 뒤에도 두 손가락으로 바꿀 수 있다. */
    enum class CameraZoom(val label: String, val ratio: Float) {
        X1("1배", 1f), X15("1.5배", 1.5f), X2("2배", 2f), X3("3배", 3f), Last("마지막", 0f)
    }

    private const val PREFS = "settings"
    private const val KEY_START = "start_screen"
    private const val KEY_WAIT = "handwriting_wait"
    private const val KEY_THEME = "theme"
    private const val KEY_ZOOM = "camera_zoom"
    private const val KEY_ONLINE = "online_dict"
    private const val KEY_DIM = "camera_dim"
    private const val KEY_AUTO_ONLINE = "online_auto"
    private const val KEY_LAST_ZOOM = "camera_last_zoom"

    var startScreen by mutableStateOf(StartScreen.Camera)
        private set
    var handwritingWait by mutableStateOf(HandwritingWait.Normal)
        private set
    var theme by mutableStateOf(Theme.System)
        private set
    var cameraZoom by mutableStateOf(CameraZoom.X2)
        private set
    /** 카메라 화면에서 조준 칸 밖을 덮는 검은색의 진하기. 조준 칸 안은 그대로 밝다. */
    enum class CameraDim(val label: String, val alpha: Float) {
        Off("끔", 0f), Light("약하게", 0.3f), Normal("보통", 0.5f), Strong("진하게", 0.7f)
    }
    var cameraDim by mutableStateOf(CameraDim.Normal)
        private set
    fun setCameraDim(context: Context, v: CameraDim) { cameraDim = v; save(context, KEY_DIM, v.name) }

    /** 온라인 사전. 기본은 사용 안 함(인터넷을 쓰지 않음). */
    var onlineDict by mutableStateOf(OnlineDictionary.Choice.Off)
        private set
    /** 오프라인 사전에 없는 단어·숙어는 단어 화면에서 온라인 사전을 바로 연다. */
    var autoOnline by mutableStateOf(true)
        private set
    /** 마지막으로 손가락으로 맞춘 카메라 배율. */
    var lastZoom = 2f
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        startScreen = enumOr(p.getString(KEY_START, null), StartScreen.Camera)
        handwritingWait = enumOr(p.getString(KEY_WAIT, null), HandwritingWait.Normal)
        theme = enumOr(p.getString(KEY_THEME, null), Theme.System)
        cameraZoom = enumOr(p.getString(KEY_ZOOM, null), CameraZoom.X2)
        lastZoom = p.getFloat(KEY_LAST_ZOOM, 2f)
        onlineDict = enumOr(p.getString(KEY_ONLINE, null), OnlineDictionary.Choice.Off)
        autoOnline = p.getBoolean(KEY_AUTO_ONLINE, true)
        cameraDim = enumOr(p.getString(KEY_DIM, null), CameraDim.Normal)
    }

    /** 고른 온라인 사전. 사용 안 함이면 null. */
    val onlineProvider: OnlineProvider? get() = onlineDict.provider

    fun setOnlineDict(context: Context, v: OnlineDictionary.Choice) { onlineDict = v; save(context, KEY_ONLINE, v.name) }
    fun setAutoOnline(context: Context, v: Boolean) {
        autoOnline = v
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_ONLINE, v).apply()
    }

    /** 카메라를 켤 때 맞출 배율. */
    fun startZoom(): Float = if (cameraZoom == CameraZoom.Last) lastZoom else cameraZoom.ratio

    fun setCameraZoom(context: Context, v: CameraZoom) { cameraZoom = v; save(context, KEY_ZOOM, v.name) }
    fun rememberZoom(context: Context, ratio: Float) {
        lastZoom = ratio
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(KEY_LAST_ZOOM, ratio).apply()
    }

    fun setStartScreen(context: Context, v: StartScreen) { startScreen = v; save(context, KEY_START, v.name) }
    fun setHandwritingWait(context: Context, v: HandwritingWait) { handwritingWait = v; save(context, KEY_WAIT, v.name) }
    fun setTheme(context: Context, v: Theme) { theme = v; save(context, KEY_THEME, v.name) }

    private fun save(context: Context, key: String, value: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, value).apply()

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        runCatching { enumValueOf<T>(name!!) }.getOrDefault(default)
}
