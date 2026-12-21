package kr.engdict.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.engdict.app.data.AppUpdate
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** 앱 정보 화면의 "앱 업데이트" 칸: 확인 → 받기 → 설치 화면 열기. */
@Composable
fun AppUpdateCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<AppUpdate.Release?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var done by remember { mutableLongStateOf(0L) }
    var total by remember { mutableLongStateOf(0L) }
    var apk by remember { mutableStateOf<File?>(null) }
    val cancel = remember { AtomicBoolean(false) }

    val view = LocalView.current
    DisposableEffect(downloading) {
        view.keepScreenOn = downloading
        onDispose { view.keepScreenOn = false }
    }

    fun check() {
        checking = true; error = null; message = null
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { AppUpdate.findLatest() } }
            checking = false
            r.onFailure { error = "확인하지 못했어요. 인터넷 연결을 확인해 주세요. (${it.message})" }
            r.onSuccess { found ->
                AppUpdate.markChecked(context)
                if (found != null && AppUpdate.isNewer(found.version)) release = found
                else message = "최신 버전이에요 (${AppUpdate.currentVersion()})."
            }
        }
    }

    fun install(file: File) {
        if (!AppUpdate.canInstall(context)) {
            message = "처음 한 번은 이 앱이 업데이트를 설치하도록 허용해야 해요. 설정에서 '이 출처 허용'을 켜고 돌아와 '설치'를 다시 눌러 주세요."
            AppUpdate.openInstallPermissionSettings(context)
            return
        }
        runCatching { AppUpdate.install(context, file) }.onFailure { error = "설치 화면을 열지 못했어요: ${it.message}" }
    }

    fun download(r: AppUpdate.Release) {
        cancel.set(false)
        downloading = true; error = null; message = null; done = 0; total = r.sizeBytes
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    AppUpdate.download(context, r, { d, t ->
                        if (d - done > 500_000 || d == t) scope.launch(Dispatchers.Main) { done = d; total = t }
                    }, { cancel.get() })
                }
            }
            downloading = false
            result.onSuccess { apk = it; install(it) }
            result.onFailure { error = it.message ?: it.toString() }
        }
    }

    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("앱 업데이트", style = MaterialTheme.typography.titleSmall)
            val r = release
            when {
                downloading -> {
                    Text("새 버전 ${r?.version} 받는 중")
                    if (total > 0) LinearProgressIndicator(progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("${done / 1_000_000} / ${total / 1_000_000} MB", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { cancel.set(true) }) { Text("취소") }
                }
                apk != null -> {
                    Text("새 버전 ${r?.version}을 받았어요. 설치 화면에서 '설치'를 누르면 업데이트돼요. 단어장은 그대로 남아요.")
                    Button(onClick = { install(apk!!) }, Modifier.fillMaxWidth()) { Text("설치") }
                }
                r != null -> {
                    Text("새 버전 ${r.version}이 있어요 (지금 ${AppUpdate.currentVersion()}, ${r.sizeBytes / 1_000_000}MB).")
                    if (r.notes.isNotBlank()) {
                        Text(r.notes.take(400), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = { download(r) }, Modifier.fillMaxWidth()) { Text("받아서 설치하기 (Wi-Fi 권장)") }
                }
                else -> {
                    Text("지금 버전: ${AppUpdate.currentVersion()}", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = ::check, enabled = !checking, modifier = Modifier.fillMaxWidth()) {
                        Text(if (checking) "확인하는 중…" else "새 버전 확인")
                    }
                }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

/**
 * 앱을 열 때 하루에 한 번 새 버전을 확인하고, 있으면 알려 준다. 인터넷이 없으면 조용히 넘어간다.
 * [onOpen]은 "받기"를 눌렀을 때(앱 정보 화면으로 이동).
 */
@Composable
fun AppUpdateNotice(onOpen: () -> Unit) {
    val context = LocalContext.current
    var found by remember { mutableStateOf<AppUpdate.Release?>(null) }
    LaunchedEffect(Unit) {
        AppUpdate.cleanUp(context)
        if (!AppUpdate.dueForAutoCheck(context)) return@LaunchedEffect
        val r = runCatching { withContext(Dispatchers.IO) { AppUpdate.findLatest() } }.getOrNull() ?: return@LaunchedEffect
        AppUpdate.markChecked(context)
        if (AppUpdate.isNewer(r.version) && AppUpdate.dismissed(context) != r.version) found = r
    }
    val r = found ?: return
    AlertDialog(
        onDismissRequest = { found = null },
        title = { Text("새 버전 ${r.version}") },
        text = { Text("앱의 새 버전이 나왔어요 (${r.sizeBytes / 1_000_000}MB). 앱 정보 화면에서 받아 설치할 수 있어요.") },
        confirmButton = { TextButton(onClick = { found = null; onOpen() }) { Text("받으러 가기") } },
        dismissButton = { TextButton(onClick = { AppUpdate.dismiss(context, r.version); found = null }) { Text("나중에") } },
    )
}
