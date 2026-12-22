package kr.engdict.app

import android.os.Build
import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import kr.engdict.app.ui.LocalOpenOnline
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import kr.engdict.app.data.AppSettings
import kr.engdict.app.data.DataPack
import kr.engdict.app.data.OnlineDictionary
import kr.engdict.app.ui.AboutScreen
import kr.engdict.app.ui.AppUpdateNotice
import kr.engdict.app.ui.DataSetupScreen
import kr.engdict.app.ui.CameraScreen
import kr.engdict.app.ui.QuizScreen
import kr.engdict.app.ui.SearchScreen
import kr.engdict.app.ui.WordDetailScreen
import kr.engdict.app.ui.WordbookScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 지난번에 받아 둔 새 사전 데이터가 있으면 사전을 열기 전에 바꿔 넣는다.
        runCatching { DataPack.prepare(this) }
        AppSettings.load(this)
        OnlineDictionary.watchNetwork(applicationContext)
        setContent { AppTheme { Root() } }
    }
}

private const val WORD_HISTORY = 20

/** 단어 화면 한 장. [online]이면 처음부터 온라인 사전으로 연다. */
private data class WordPage(val word: String, val online: Boolean)

private enum class Tab(val label: String, val icon: ImageVector) {
    Camera("카메라", Icons.Filled.CameraAlt),
    Search("검색", Icons.Filled.Search),
    Wordbook("단어장", Icons.Filled.Bookmarks),
    Quiz("퀴즈", Icons.Filled.Quiz),
    Settings("설정", Icons.Filled.Settings),
}

/** 사전 데이터가 없으면 먼저 받는 화면을 보여 준다(앱과 사전 데이터는 따로 배포된다). */
@Composable
private fun Root() {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(DataPack.installed(context) != null) }
    if (!ready) {
        DataSetupScreen(update = false, onReady = { ready = true })
    } else {
        App()
    }
}

@Composable
private fun App(vm: AppViewModel = viewModel()) {
    // 앱을 열면 설정에서 고른 첫 화면(기본: 카메라)이 나온다. 뒤로가기도 이 화면으로 돌아온다.
    val home = if (AppSettings.startScreen == AppSettings.StartScreen.Search) Tab.Search else Tab.Camera
    var tab by rememberSaveable { mutableStateOf(home) }
    // 단어 상세 화면 스택(유의어를 눌러 이동해도 뒤로가기로 돌아올 수 있게).
    val wordStack = remember { mutableStateListOf<WordPage>() }
    // 다른 단어로 계속 옮겨 가도 뒤로가기는 최근 20단계까지 기억한다.
    fun push(page: WordPage) {
        if (page.word.isBlank()) return
        wordStack.add(page)
        while (wordStack.size > WORD_HISTORY) wordStack.removeAt(0)
    }
    val openWord: (String) -> Unit = { push(WordPage(it, online = false)) }
    // 오프라인 사전에 없는 단어를 온라인 사전으로 바로 연다(검색·카메라의 버튼).
    val openOnline: (String) -> Unit = { push(WordPage(it, online = true)) }

    var showData by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = wordStack.isNotEmpty()) { wordStack.removeAt(wordStack.lastIndex) }
    BackHandler(enabled = showData && wordStack.isEmpty()) { showData = false }
    // 첫 화면이 아닌 탭에서 뒤로가기 → 첫 화면으로
    BackHandler(enabled = !showData && wordStack.isEmpty() && tab != home) { tab = home }
    // 첫 화면에서 뒤로가기 → 한 번 더 누르면 종료
    val context = LocalContext.current
    var lastBack by remember { mutableLongStateOf(0L) }
    BackHandler(enabled = !showData && wordStack.isEmpty() && tab == home) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBack < 2000) {
            (context as? Activity)?.finish()
        } else {
            lastBack = now
            Toast.makeText(context, "종료하시려면 뒤로가기를 한 번 더 눌러주세요", Toast.LENGTH_SHORT).show()
        }
    }

    if (showData && wordStack.isEmpty()) {
        DataSetupScreen(update = true, onReady = {}, onBack = { showData = false })
        return
    }

    if (wordStack.isNotEmpty()) {
        // 같은 단어를 다시 열어도(오프라인 ↔ 온라인) 화면 상태가 섞이지 않게 쪽마다 따로 둔다.
        key(wordStack.size, wordStack.last()) {
        WordDetailScreen(
            vm = vm,
            word = wordStack.last().word,
            startOnline = wordStack.last().online,
            onBack = { wordStack.removeAt(wordStack.lastIndex) },
            onOpenWord = openWord,
            backLabel = wordStack.getOrNull(wordStack.lastIndex - 1)?.word,
            onHome = { wordStack.clear() },
        )
        }
        return
    }

    // 하루에 한 번 새 버전을 확인해 알려 준다(인터넷이 없으면 조용히 넘어감).
    AppUpdateNotice(onOpen = { tab = Tab.Settings })

    CompositionLocalProvider(LocalOpenOnline provides openOnline) {
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (tab) {
            Tab.Search -> SearchScreen(vm, openWord, modifier = m)
            Tab.Camera -> CameraScreen(vm, openWord, m)
            Tab.Wordbook -> WordbookScreen(vm, openWord, m)
            Tab.Quiz -> QuizScreen(vm, m)
            Tab.Settings -> AboutScreen(onDataPack = { showData = true }, modifier = m)
        }
    }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = when (AppSettings.theme) {
        AppSettings.Theme.System -> isSystemInDarkTheme()
        AppSettings.Theme.Light -> false
        AppSettings.Theme.Dark -> true
    }
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}
