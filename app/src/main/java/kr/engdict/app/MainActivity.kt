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
import kr.engdict.app.data.DataPack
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
        setContent { AppTheme { Root() } }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Camera("카메라", Icons.Filled.CameraAlt),
    Search("검색", Icons.Filled.Search),
    Wordbook("단어장", Icons.Filled.Bookmarks),
    Quiz("퀴즈", Icons.Filled.Quiz),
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
    // 앱을 열면 카메라로 바로 찾는다.
    var tab by rememberSaveable { mutableStateOf(Tab.Camera) }
    // 단어 상세 화면 스택(유의어를 눌러 이동해도 뒤로가기로 돌아올 수 있게).
    val wordStack = remember { mutableStateListOf<String>() }
    val openWord: (String) -> Unit = { wordStack.add(it) }

    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showData by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = wordStack.isNotEmpty()) { wordStack.removeAt(wordStack.lastIndex) }
    BackHandler(enabled = showAbout && wordStack.isEmpty() && !showData) { showAbout = false }
    BackHandler(enabled = showData && wordStack.isEmpty()) { showData = false }
    // 검색·단어장·퀴즈에서 뒤로가기 → 카메라로
    BackHandler(enabled = !showAbout && wordStack.isEmpty() && tab != Tab.Camera) { tab = Tab.Camera }
    // 카메라에서 뒤로가기 → 한 번 더 누르면 종료
    val context = LocalContext.current
    var lastBack by remember { mutableLongStateOf(0L) }
    BackHandler(enabled = !showAbout && wordStack.isEmpty() && tab == Tab.Camera) {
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
    if (showAbout && wordStack.isEmpty()) {
        AboutScreen(onBack = { showAbout = false }, onDataPack = { showData = true })
        return
    }

    if (wordStack.isNotEmpty()) {
        WordDetailScreen(
            vm = vm,
            word = wordStack.last(),
            onBack = { wordStack.removeAt(wordStack.lastIndex) },
            onOpenWord = openWord,
        )
        return
    }

    // 하루에 한 번 새 버전을 확인해 알려 준다(인터넷이 없으면 조용히 넘어감).
    AppUpdateNotice(onOpen = { showAbout = true })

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
            Tab.Search -> SearchScreen(vm, openWord, onAbout = { showAbout = true }, modifier = m)
            Tab.Camera -> CameraScreen(vm, openWord, m)
            Tab.Wordbook -> WordbookScreen(vm, openWord, m)
            Tab.Quiz -> QuizScreen(vm, m)
        }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}
