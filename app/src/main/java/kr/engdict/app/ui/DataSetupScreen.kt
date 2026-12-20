package kr.engdict.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kr.engdict.app.data.DataPack
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 사전 데이터 받기·가져오기 화면.
 * - 처음 실행할 때(사전이 없을 때): [update] = false. 설치가 끝나면 [onReady].
 * - 앱 정보에서 열 때: [update] = true. 새 묶음을 받아 두고, 앱을 다시 시작하면 바뀐다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataSetupScreen(update: Boolean, onReady: () -> Unit, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installed = remember { DataPack.installed(context) }
    val incompatible = remember { DataPack.installedButIncompatible(context) }

    var busy by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("") }
    var done by remember { mutableLongStateOf(0L) }
    var total by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var restartNeeded by remember { mutableStateOf(DataPack.pendingUpdate(context) != null && installed != null) }
    val cancel = remember { AtomicBoolean(false) }

    // 받는 동안 화면이 꺼지지 않게 한다(꺼지면 받기가 멈출 수 있다).
    val view = LocalView.current
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    fun finished() {
        busy = false
        if (DataPack.installed(context) != null && DataPack.pendingUpdate(context) == null && !update) onReady()
        else restartNeeded = true
    }

    fun progress(d: Long, t: Long) {
        // 너무 자주 화면을 다시 그리지 않도록 0.5MB마다 반영한다.
        if (d - done > 500_000 || d == t || d < done) { done = d; total = t }
    }

    fun download() {
        cancel.set(false)
        busy = true; error = null; info = null; phase = "사전 데이터를 찾는 중"; done = 0; total = 0
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val remote = DataPack.findLatest()
                        ?: throw IllegalStateException("아직 GitHub Releases에 이 앱용 사전 데이터가 올라와 있지 않아요.")
                    if (update && installed?.version == remote.version) return@withContext "이미 최신 사전 데이터예요 (${remote.version})."
                    withContext(Dispatchers.Main) { phase = "받는 중 (${remote.version}, ${remote.sizeBytes / 1_000_000}MB)" }
                    DataPack.download(
                        context, remote,
                        onProgress = { d, t -> scope.launch(Dispatchers.Main) { progress(d, t) } },
                        cancelled = { cancel.get() },
                        onPhase = { p -> scope.launch(Dispatchers.Main) { phase = "$p (${remote.version})" } },
                    )
                    null
                }
            }
            result.onSuccess { msg -> if (msg != null) { busy = false; info = msg } else finished() }
            result.onFailure { busy = false; error = it.message ?: it.toString() }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; error = null; info = null; phase = "파일을 풀고 확인하는 중"; done = 0; total = 0
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val size = fileSize(context, uri)
                    context.contentResolver.openInputStream(uri)!!.use { input ->
                        DataPack.installZip(context, input, size) { d, t -> scope.launch(Dispatchers.Main) { progress(d, t) } }
                    }
                }
            }
            result.onSuccess { finished() }
            result.onFailure { busy = false; error = it.message ?: it.toString() }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (update) "사전 데이터" else "사전 데이터 준비") },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = { cancel.set(true); onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                update && installed != null -> Text("지금 쓰는 사전 데이터: ${installed.version} (${installed.totalBytes / 1_000_000}MB)")
                incompatible != null -> Text(
                    "앱이 새 버전으로 바뀌어 사전 데이터도 새로 받아야 해요. (지금 데이터 ${incompatible.version}은 이 앱에서 쓸 수 없어요)",
                )
                else -> Text(
                    "단어 뜻·숙어·발음 데이터(약 290MB)를 한 번 받아야 해요. 받은 뒤에는 인터넷 없이 동작해요.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Text(
                "앱과 사전 데이터는 따로 배포돼요. 앱만 업데이트할 때는 사전 데이터를 다시 받지 않아도 돼요.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (restartNeeded) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("새 사전 데이터(${DataPack.pendingUpdate(context)?.version ?: ""})를 받았어요. 앱을 다시 시작하면 바뀌어요.")
                        Button(onClick = { restartApp(context) }, Modifier.fillMaxWidth()) { Text("지금 다시 시작") }
                    }
                }
            }

            if (busy) {
                Text(phase, style = MaterialTheme.typography.titleSmall)
                if (total > 0) {
                    LinearProgressIndicator(progress = { (done.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text("${done / 1_000_000} / ${total / 1_000_000} MB", style = MaterialTheme.typography.bodySmall)
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text(
                    "다 받을 때까지 이 화면을 켜 두세요. 끊기면 다시 누르면 이어서 받아요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = { cancel.set(true) }) { Text("취소") }
            } else {
                Button(onClick = ::download, Modifier.fillMaxWidth().height(56.dp)) {
                    Text(if (update) "새 사전 데이터 확인하고 받기" else "인터넷으로 받기 (Wi-Fi 권장)")
                }
                OutlinedButton(onClick = { picker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }, Modifier.fillMaxWidth().height(56.dp)) {
                    Text("내려받은 파일에서 가져오기")
                }
                Text(
                    "인터넷이 느리면 컴퓨터나 휴대폰 브라우저로 GitHub Releases에서 engdict-data-….zip 파일을 받은 뒤 " +
                        "'내려받은 파일에서 가져오기'로 고르세요. 한 번 받은 파일은 친구 휴대폰에도 그대로 쓸 수 있어요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DataPack.RELEASES_PAGE))) }
                }) { Text("GitHub Releases 열기") }
            }
            info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

private fun fileSize(context: Context, uri: Uri): Long =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
    } ?: 0L

/** 앱을 다시 시작한다(새로 받은 사전 데이터로 바꾸기 위해). */
fun restartApp(context: Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    context.startActivity(Intent.makeRestartActivityTask(intent.component))
    Runtime.getRuntime().exit(0)
}
