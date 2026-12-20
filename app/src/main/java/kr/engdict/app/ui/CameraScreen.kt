package kr.engdict.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.os.SystemClock
import android.util.Size as AndroidSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.LookupResult
import kr.engdict.app.data.posLabel
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OCR로 찾은 단어 하나와 사진 속 위치. */
data class OcrWord(val text: String, val box: Rect)

/** 사진 모드의 상태. 단어 화면을 보고 돌아와도 유지되도록 MainActivity에서 보관한다. */
sealed interface CamState {
    data object Preview : CamState
    data object Processing : CamState
    data class Result(val bitmap: Bitmap, val words: List<OcrWord>) : CamState
    data class Error(val message: String) : CamState
}

private enum class CamMode(val label: String) { Live("실시간"), Photo("사진") }

/** 영어 단어 또는 한글 어절. */
private val TOKEN_RE = Regex("[A-Za-z][A-Za-z'’-]*[A-Za-z]|[A-Za-z]|[가-힣]+")

/** 조준 영역: 화면(=분석 이미지의 보이는 부분) 가운데, 가로 70% · 세로 9%. */
private const val RETICLE_W = 0.70f
private const val RETICLE_H = 0.09f
private const val RETICLE_Y = 0.42f

/** 한글+영어를 함께 읽는 ML Kit 한국어 모델(앱에 내장, 인터넷 불필요). */
private fun newRecognizer(): TextRecognizer =
    TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun CameraScreen(
    vm: AppViewModel,
    stateHolder: MutableState<CamState>,
    onOpenWord: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (!granted) {
        Column(
            modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("단어를 비추려면 카메라 권한이 필요해요.", textAlign = TextAlign.Center)
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }, Modifier.padding(top = 16.dp)) {
                Text("권한 허용")
            }
        }
        return
    }

    var mode by rememberSaveable { mutableStateOf(CamMode.Live) }
    var state by stateHolder
    val scope = rememberCoroutineScope()

    Column(modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            CamMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { mode = m },
                    shape = SegmentedButtonDefaults.itemShape(i, CamMode.entries.size),
                ) { Text(m.label) }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                mode == CamMode.Live -> LiveCamera(vm, onOpenWord)
                state is CamState.Result -> OcrResult(state as CamState.Result, onOpenWord, onRetake = { state = CamState.Preview })
                state is CamState.Error -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text((state as CamState.Error).message)
                    Button(onClick = { state = CamState.Preview }, Modifier.padding(top = 16.dp)) { Text("다시 찍기") }
                }
                else -> CameraView(
                    analyzer = null,
                    overlay = { _ -> },
                    bottom = { capture ->
                        if (state == CamState.Processing) {
                            CircularProgressIndicator(Modifier.size(64.dp), color = Color.White)
                        } else {
                            FilledIconButton(
                                onClick = {
                                    state = CamState.Processing
                                    scope.launch {
                                        state = try {
                                            val bitmap = capture()
                                            CamState.Result(bitmap, recognize(bitmap))
                                        } catch (e: Exception) {
                                            CamState.Error(e.message ?: "촬영에 실패했어요.")
                                        }
                                    }
                                },
                                modifier = Modifier.size(72.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White),
                            ) { Icon(Icons.Filled.CameraAlt, "촬영", tint = Color.Black, modifier = Modifier.size(36.dp)) }
                        }
                    },
                    hint = "사진을 찍은 뒤 사진 속 단어를 눌러 찾아요",
                )
            }
        }
    }
}

// --------------------------------------------------------------------------------------------
// 공통 카메라 화면: 미리보기 + (선택) 실시간 분석 + 촬영 + 플래시 + 확대

@Composable
private fun CameraView(
    analyzer: ImageAnalysis.Analyzer?,
    overlay: @Composable (focusAt: (xFraction: Float, yFraction: Float) -> Unit) -> Unit,
    bottom: @Composable (capture: suspend () -> Bitmap) -> Unit,
    hint: String,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, analyzer) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            provider = future.get()
            // 미리보기가 화면에 배치된 뒤에 viewPort를 얻어야 분석 이미지와 화면이 같은 영역을 가리킨다.
            previewView.post {
                val p = provider ?: return@post
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val group = UseCaseGroup.Builder().addUseCase(preview).addUseCase(imageCapture)
                previewView.viewPort?.let { group.setViewPort(it) }
                if (analyzer != null) {
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder().setResolutionStrategy(
                                ResolutionStrategy(AndroidSize(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                            ).build()
                        )
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(analysisExecutor, analyzer)
                    group.addUseCase(analysis)
                }
                runCatching {
                    p.unbindAll()
                    camera = p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, group.build())
                    torch = false
                }
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { provider?.unbindAll() } }
    }
    DisposableEffect(Unit) { onDispose { analysisExecutor.shutdown() } }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    val cam = camera ?: return@detectTransformGestures
                    val current = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                    cam.cameraControl.setZoomRatio(current * zoom)
                }
            },
        )
        overlay { fx, fy ->
            val cam = camera ?: return@overlay
            val point = previewView.meteringPointFactory.createPoint(previewView.width * fx, previewView.height * fy)
            runCatching { cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build()) }
        }
        Text(
            "$hint · 두 손가락으로 확대",
            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp)
                .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
        )
        if (camera?.cameraInfo?.hasFlashUnit() == true) {
            FilledTonalIconButton(
                onClick = { torch = !torch; camera?.cameraControl?.enableTorch(torch) },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 12.dp),
            ) { Icon(if (torch) Icons.Filled.FlashOn else Icons.Filled.FlashOff, if (torch) "플래시 끄기" else "플래시 켜기") }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(16.dp)) {
            bottom { takePicture(imageCapture, context) }
        }
    }
}

// --------------------------------------------------------------------------------------------
// 실시간 조준 모드

/** 회전 전 버퍼 좌표의 사각형을, ML Kit가 돌려주는(바로 세운) 좌표로 바꾼다. */
private fun rotateRect(r: Rect, rotation: Int, w: Int, h: Int): Rect = when (rotation) {
    90 -> Rect(h - r.bottom, r.left, h - r.top, r.right)
    180 -> Rect(w - r.right, h - r.bottom, w - r.left, h - r.top)
    270 -> Rect(r.top, w - r.right, r.bottom, w - r.left)
    else -> Rect(r)
}

private class ReticleAnalyzer(
    private val onCandidate: (String?) -> Unit,
) : ImageAnalysis.Analyzer {
    private val recognizer = newRecognizer()
    @Volatile var paused = false
    private var last = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        val media = image.image
        val now = SystemClock.elapsedRealtime()
        if (paused || media == null || now - last < 250) {
            image.close()
            return
        }
        last = now
        val rotation = image.imageInfo.rotationDegrees
        val visible = rotateRect(image.cropRect, rotation, image.width, image.height)
        val cx = visible.left + visible.width() / 2f
        val cy = visible.top + visible.height() * RETICLE_Y
        val reticle = Rect(
            (cx - visible.width() * RETICLE_W / 2).toInt(), (cy - visible.height() * RETICLE_H / 2).toInt(),
            (cx + visible.width() * RETICLE_W / 2).toInt(), (cy + visible.height() * RETICLE_H / 2).toInt(),
        )
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { text ->
                var best: String? = null
                var bestDist = Float.MAX_VALUE
                for (block in text.textBlocks) for (line in block.lines) for (el in line.elements) {
                    val box = el.boundingBox ?: continue
                    if (!Rect.intersects(box, reticle)) continue
                    val token = TOKEN_RE.find(el.text)?.value ?: continue
                    val d = kotlin.math.hypot(box.exactCenterX() - cx, box.exactCenterY() - cy)
                    if (d < bestDist) { bestDist = d; best = token }
                }
                onCandidate(best)
            }
            .addOnCompleteListener { image.close() }
    }

    fun close() = recognizer.close()
}

@Composable
private fun LiveCamera(vm: AppViewModel, onOpenWord: (String) -> Unit) {
    var paused by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<String?>(null) }      // 지금 조준선 안에서 읽힌 글자
    var shownWord by remember { mutableStateOf<String?>(null) }    // 카드에 보여 주는 단어
    var lookupKey by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<LookupResult?>(null) }
    val pausedState = rememberUpdatedState(paused)
    val shownState = rememberUpdatedState(shownWord)

    // 최근 3번 중 2번 같은 글자가 읽히면 확정한다. 조준선을 눌렀으면 다음에 읽힌 글자를 바로 확정한다.
    val tracker = remember { WordTracker() }
    val analyzer = remember {
        ReticleAnalyzer { cand ->
            if (pausedState.value) return@ReticleAnalyzer
            reading = cand
            val stable = tracker.offer(cand) ?: return@ReticleAnalyzer
            val forced = tracker.consumeForced()
            if (forced || !stable.equals(shownState.value, ignoreCase = true)) {
                shownWord = stable
                lookupKey++
            }
        }
    }
    DisposableEffect(Unit) { onDispose { analyzer.close() } }
    LaunchedEffect(paused) { analyzer.paused = paused }
    LaunchedEffect(lookupKey) {
        val w = shownWord ?: return@LaunchedEffect
        result = vm.lookup(w)   // 사전에 없는 단어여도 결과를 바꿔, 이전 단어가 남아 있지 않게 한다.
    }

    // 조준선을 누르면: 멈춤을 풀고, 그 자리에 초점을 다시 맞추고, 처음부터 다시 읽는다.
    fun refresh(focusAt: (Float, Float) -> Unit) {
        paused = false
        tracker.reset(force = true)
        reading = null
        focusAt(0.5f, RETICLE_Y)
    }

    CameraView(
        analyzer = analyzer,
        overlay = { focusAt -> ReticleOverlay(active = !paused, reading = reading, onTap = { refresh(focusAt) }) },
        bottom = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // 조준선 안의 글자가 카드의 단어와 달라지면 카드를 흐리게 해 '바뀌는 중'임을 보여 준다.
                val updating = !paused && reading != null && !reading.equals(shownWord, ignoreCase = true)
                result?.let { LiveCard(vm, it, onOpenWord, dimmed = updating) }
                FilledTonalIconButton(onClick = { paused = !paused }, modifier = Modifier.padding(top = 8.dp).size(56.dp)) {
                    Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, if (paused) "다시 인식" else "멈추기")
                }
            }
        },
        hint = "단어를 노란 칸에 맞추세요 · 칸을 누르면 다시 읽기",
    )
}

@Composable
private fun ReticleOverlay(active: Boolean, reading: String?, onTap: () -> Unit) {
    val color = if (active) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.5f)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth * RETICLE_W
        val h = maxHeight * RETICLE_H
        val left = (maxWidth - w) / 2
        val top = maxHeight * RETICLE_Y - h / 2
        Canvas(Modifier.fillMaxSize()) {
            val rw = size.width * RETICLE_W
            val rh = size.height * RETICLE_H
            val rl = (size.width - rw) / 2
            val rt = size.height * RETICLE_Y - rh / 2
            drawRoundRect(color, Offset(rl, rt), Size(rw, rh), CornerRadius(12f, 12f), style = Stroke(width = 3.dp.toPx()))
            drawLine(color, Offset(size.width / 2, rt + rh * 0.3f), Offset(size.width / 2, rt + rh * 0.7f), strokeWidth = 2.dp.toPx())
        }
        // 노란 칸(위아래로 조금 넉넉하게)을 누르면 다시 읽는다. 칸 밖은 두 손가락 확대에 쓰인다.
        Box(
            Modifier.offset(x = left, y = top - 12.dp).size(w, h + 24.dp)
                .clickable(onClickLabel = "다시 읽기", onClick = onTap),
        )
        if (active) {
            Text(
                reading?.let { "읽는 중: $it" } ?: "글자를 찾는 중…",
                modifier = Modifier.offset(y = top + h + 6.dp).align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveCard(vm: AppViewModel, result: LookupResult, onOpenWord: (String) -> Unit, dimmed: Boolean) {
    Card(Modifier.fillMaxWidth().alpha(if (dimmed) 0.55f else 1f).clickable {
        when (result) {
            is LookupResult.English -> onOpenWord(result.entry.word)
            is LookupResult.Korean -> onOpenWord(result.entry.word)
            else -> Unit
        }
    }) {
        Column(Modifier.padding(14.dp)) {
            when (result) {
                is LookupResult.English -> {
                    val e = result.entry
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { EnglishHeader(vm, e, big = false) }
                        WordbookStar(vm, e.word, e.senses.firstOrNull()?.ko, "en")
                    }
                    e.senses.take(3).forEach { s ->
                        val label = posLabel(s.pos)
                        Text(
                            (if (label.isNotEmpty()) "[$label] " else "") + s.ko,
                            style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                is LookupResult.Korean -> {
                    val k = result.entry
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(k.word, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        WordbookStar(vm, k.word, k.senses.firstOrNull()?.en, "ko")
                    }
                    if (k.query != k.word) {
                        Text("‘${k.query}’의 기본형", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    k.senses.take(3).forEach { s ->
                        Text(s.en, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (k.alternatives.isNotEmpty()) {
                        Text("이 단어일 수도 있어요", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            k.alternatives.take(3).forEach { (w, _) ->
                                SuggestionChip(onClick = { onOpenWord(w) }, label = { Text(w) })
                            }
                        }
                    }
                }
                is LookupResult.NotFound -> {
                    Text("‘${result.query}’", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("사전에서 찾지 못했어요. 단어 전체가 칸 안에 들어오게 맞춰 보세요.", style = MaterialTheme.typography.bodyMedium)
                    if (result.didYouMean.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            result.didYouMean.take(3).forEach { w -> SuggestionChip(onClick = { onOpenWord(w) }, label = { Text(w) }) }
                        }
                    }
                }
            }
            if (result !is LookupResult.NotFound) {
                Text("눌러서 자세히 보기", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun WordbookStar(vm: AppViewModel, word: String, meaning: String?, lang: String) {
    if (meaning == null) return
    val saved = vm.isInWordbook(word)
    IconButton(onClick = { vm.toggleWordbook(word, meaning, lang) }) {
        Icon(if (saved) Icons.Filled.Star else Icons.Filled.StarBorder, if (saved) "단어장에서 빼기" else "단어장에 추가")
    }
}

// --------------------------------------------------------------------------------------------
// 사진 모드

private suspend fun takePicture(imageCapture: ImageCapture, context: Context): Bitmap {
    val proxy = suspendCancellableCoroutine<ImageProxy> { cont ->
        imageCapture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image)
                override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
            },
        )
    }
    return withContext(Dispatchers.Default) {
        proxy.use { img ->
            val raw = img.toBitmap()
            val scale = minOf(1f, 2048f / maxOf(raw.width, raw.height))
            val m = Matrix().apply { postScale(scale, scale); postRotate(img.imageInfo.rotationDegrees.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        }
    }
}

private suspend fun recognize(bitmap: Bitmap): List<OcrWord> {
    val recognizer = newRecognizer()
    try {
        val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        val out = ArrayList<OcrWord>()
        for (block in text.textBlocks) for (line in block.lines) for (el in line.elements) {
            val box = el.boundingBox ?: continue
            val token = TOKEN_RE.find(el.text)?.value ?: continue
            out += OcrWord(token, box)
        }
        return out
    } finally {
        recognizer.close()
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OcrResult(result: CamState.Result, onOpenWord: (String) -> Unit, onRetake: () -> Unit) {
    val bitmap = result.bitmap
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val highlight = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current

    Column(Modifier.fillMaxSize()) {
        Text(
            if (result.words.isEmpty()) "글자를 찾지 못했어요. 더 가까이, 밝은 곳에서 찍어 보세요."
            else "사진 속 단어를 누르면 뜻을 볼 수 있어요.",
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val boxW = with(density) { maxWidth.toPx() }
            val boxH = with(density) { maxHeight.toPx() }
            val scale = minOf(boxW / bitmap.width, boxH / bitmap.height)
            val offX = (boxW - bitmap.width * scale) / 2f
            val offY = (boxH - bitmap.height * scale) / 2f

            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Canvas(
                Modifier.fillMaxSize().pointerInput(result) {
                    detectTapGestures { p ->
                        val x = (p.x - offX) / scale
                        val y = (p.y - offY) / scale
                        val pad = (12.dp.toPx() / scale).toInt()
                        result.words.firstOrNull { w ->
                            Rect(w.box).apply { inset(-pad, -pad) }.contains(x.toInt(), y.toInt())
                        }?.let { onOpenWord(it.text) }
                    }
                },
            ) {
                result.words.forEach { w ->
                    val tl = Offset(offX + w.box.left * scale, offY + w.box.top * scale)
                    val sz = Size(w.box.width() * scale, w.box.height() * scale)
                    drawRect(highlight, tl, sz, style = Stroke(width = 2.dp.toPx()))
                    drawRect(highlight.copy(alpha = 0.15f), tl, sz)
                }
            }
        }
        val unique = remember(result) { result.words.map { it.text }.distinctBy { it.lowercase() } }
        if (unique.isNotEmpty()) {
            FlowRow(
                Modifier.fillMaxWidth().heightIn(max = 140.dp).verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                unique.forEach { w -> SuggestionChip(onClick = { onOpenWord(w) }, label = { Text(w) }) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
            OutlinedButton(onClick = onRetake) {
                Icon(Icons.Filled.Refresh, null)
                Text("다시 찍기", Modifier.padding(start = 6.dp))
            }
        }
    }
}
