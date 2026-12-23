package kr.engdict.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import java.util.concurrent.Executors
import kr.engdict.app.AppViewModel
import kr.engdict.app.data.AppSettings
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Path
import kr.engdict.app.data.IdiomHit
import kr.engdict.app.data.LookupResult
import kr.engdict.app.data.posLabel
import kotlin.math.roundToInt

/** 단어장에 저장된 단어의 별 색. */
val StarYellow = Color(0xFFFFC107)

/** 카메라로 찾을 글자 종류. */
enum class LangMode(val label: String, val token: Regex) {
    Auto("자동", Regex("[A-Za-z][A-Za-z'’-]*[A-Za-z]|[A-Za-z]|[가-힣]+")),
    EnKo("영→한", Regex("[A-Za-z][A-Za-z'’-]*[A-Za-z]|[A-Za-z]")),
    KoEn("한→영", Regex("[가-힣]+")),
}

/** 조준 칸: 가로 70% · 세로 9%. 세로 위치(가운데 기준, 화면 높이 비율)는 사용자가 옮길 수 있다. */
private const val RETICLE_W = 0.70f
private const val RETICLE_H = 0.09f
private const val RETICLE_Y_DEFAULT = 0.30f
private const val RETICLE_Y_MIN = 0.10f
private const val RETICLE_Y_MAX = 0.80f

private const val PREFS = "camera"
private const val KEY_Y = "reticle_y"
private const val KEY_MODE = "lang_mode"

/** 한글+영어를 함께 읽는 ML Kit 한국어 모델(앱에 내장, 인터넷 불필요). */
private fun newRecognizer(): TextRecognizer =
    TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())

@Composable
fun CameraScreen(vm: AppViewModel, onOpenWord: (String) -> Unit, modifier: Modifier = Modifier) {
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
    Box(modifier.fillMaxSize()) { LiveCamera(vm, onOpenWord) }
}

// --------------------------------------------------------------------------------------------
// 카메라 미리보기 + 실시간 분석 + 플래시 + 확대

@Composable
private fun CameraView(
    analyzer: ImageAnalysis.Analyzer,
    content: @Composable (focusAt: (xFraction: Float, yFraction: Float) -> Unit, torch: Boolean?, toggleTorch: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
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
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder().setResolutionStrategy(
                            ResolutionStrategy(AndroidSize(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                        ).build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor, analyzer)
                val group = UseCaseGroup.Builder().addUseCase(preview).addUseCase(analysis)
                previewView.viewPort?.let { group.setViewPort(it) }
                runCatching {
                    p.unbindAll()
                    camera = p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, group.build()).also { cam ->
                        // 설정의 기본 배율로 켠다(휴대폰이 지원하는 범위 안으로 맞춤).
                        val zs = cam.cameraInfo.zoomState.value
                        val target = AppSettings.startZoom()
                        val ratio = if (zs != null) target.coerceIn(zs.minZoomRatio, zs.maxZoomRatio) else target
                        runCatching { cam.cameraControl.setZoomRatio(ratio) }
                    }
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
                    val zs = cam.cameraInfo.zoomState.value
                    val current = zs?.zoomRatio ?: 1f
                    val next = if (zs != null) (current * zoom).coerceIn(zs.minZoomRatio, zs.maxZoomRatio) else current * zoom
                    cam.cameraControl.setZoomRatio(next)
                    AppSettings.rememberZoom(context, next)
                }
            },
        )
        content(
            { fx, fy ->
                camera?.let { cam ->
                    val point = previewView.meteringPointFactory.createPoint(previewView.width * fx, previewView.height * fy)
                    runCatching { cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build()) }
                }
            },
            if (camera?.cameraInfo?.hasFlashUnit() == true) torch else null,
            { torch = !torch; camera?.cameraControl?.enableTorch(torch) },
        )
    }
}

// --------------------------------------------------------------------------------------------
// 실시간 조준

/** 회전 전 버퍼 좌표의 사각형을, ML Kit가 돌려주는(바로 세운) 좌표로 바꾼다. */
private fun rotateRect(r: Rect, rotation: Int, w: Int, h: Int): Rect = when (rotation) {
    90 -> Rect(h - r.bottom, r.left, h - r.top, r.right)
    180 -> Rect(w - r.right, h - r.bottom, w - r.left, h - r.top)
    270 -> Rect(r.top, w - r.right, r.bottom, w - r.left)
    else -> Rect(r)
}

private class ReticleAnalyzer(
    /** 칸 안의 단어, 그 단어가 있는 줄의 단어들, 줄에서 몇 번째인지(숙어 찾기용). */
    private val onCandidate: (String?, List<String>, Int) -> Unit,
) : ImageAnalysis.Analyzer {
    private val recognizer = newRecognizer()
    @Volatile var paused = false
    @Volatile var centerY = RETICLE_Y_DEFAULT
    @Volatile var mode = LangMode.Auto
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
        val cy = visible.top + visible.height() * centerY
        val reticle = Rect(
            (cx - visible.width() * RETICLE_W / 2).toInt(), (cy - visible.height() * RETICLE_H / 2).toInt(),
            (cx + visible.width() * RETICLE_W / 2).toInt(), (cy + visible.height() * RETICLE_H / 2).toInt(),
        )
        val token = mode.token
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { text ->
                var best: String? = null
                var bestDist = Float.MAX_VALUE
                var bestLine: List<String> = emptyList()
                var bestIndex = -1
                for (block in text.textBlocks) for (line in block.lines) line.elements.forEachIndexed { i, el ->
                    val box = el.boundingBox ?: return@forEachIndexed
                    if (!Rect.intersects(box, reticle)) return@forEachIndexed
                    val t = token.find(el.text)?.value ?: return@forEachIndexed
                    val d = kotlin.math.hypot(box.exactCenterX() - cx, box.exactCenterY() - cy)
                    if (d < bestDist) {
                        bestDist = d; best = t
                        bestLine = line.elements.map { it.text }; bestIndex = i
                    }
                }
                onCandidate(best, bestLine, bestIndex)
            }
            .addOnCompleteListener { image.close() }
    }

    fun close() = recognizer.close()
}

@Composable
private fun LiveCamera(vm: AppViewModel, onOpenWord: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var paused by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<String?>(null) }      // 지금 조준 칸 안에서 읽힌 글자
    var shownWord by remember { mutableStateOf<String?>(null) }    // 카드에 보여 주는 단어
    var lookupKey by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<LookupResult?>(null) }
    var idioms by remember { mutableStateOf<List<IdiomHit>>(emptyList()) }
    var shownLine by remember { mutableStateOf<Pair<List<String>, Int>>(emptyList<String>() to -1) }
    var reticleY by remember { mutableFloatStateOf(prefs.getFloat(KEY_Y, RETICLE_Y_DEFAULT)) }
    var mode by remember {
        mutableStateOf(runCatching { LangMode.valueOf(prefs.getString(KEY_MODE, null) ?: "") }.getOrDefault(LangMode.Auto))
    }
    val pausedState = rememberUpdatedState(paused)
    val shownState = rememberUpdatedState(shownWord)

    // 최근 3번 중 2번 같은 글자가 읽히면 확정한다. 조준 칸을 눌렀으면 다음에 읽힌 글자를 바로 확정한다.
    val tracker = remember { WordTracker() }
    val analyzer = remember {
        ReticleAnalyzer { cand, line, index ->
            if (pausedState.value) return@ReticleAnalyzer
            reading = cand
            val stable = tracker.offer(cand) ?: return@ReticleAnalyzer
            val forced = tracker.consumeForced()
            if (forced || !stable.equals(shownState.value, ignoreCase = true)) {
                shownWord = stable
                shownLine = line to index
                lookupKey++
            }
        }
    }
    DisposableEffect(Unit) { onDispose { analyzer.close() } }
    LaunchedEffect(paused) { analyzer.paused = paused }
    LaunchedEffect(reticleY) { analyzer.centerY = reticleY }
    LaunchedEffect(mode) {
        if (analyzer.mode != mode) {
            analyzer.mode = mode
            tracker.reset(force = false)
            reading = null
        }
    }
    LaunchedEffect(lookupKey) {
        val w = shownWord ?: return@LaunchedEffect
        val r = vm.lookup(w)
        // 같은 줄에서 이어지는 숙어(look forward to, make up one's mind)도 함께 찾는다.
        idioms = if (r is LookupResult.English) vm.idiomsInLine(shownLine.first, shownLine.second) else emptyList()
        result = r   // 사전에 없는 단어여도 결과를 바꿔, 이전 단어가 남아 있지 않게 한다.
    }

    CameraView(analyzer) { focusAt, torch, toggleTorch ->
        // 조준 칸을 누르면: 멈춤을 풀고, 그 자리에 초점을 다시 맞추고, 처음부터 다시 읽는다.
        val refresh = {
            paused = false
            tracker.reset(force = true)
            reading = null
            focusAt(0.5f, reticleY)
        }
        LiveControls(
            vm = vm, onOpenWord = onOpenWord,
            paused = paused, onTogglePause = { paused = !paused },
            reading = reading, shownWord = shownWord, result = result, idioms = idioms,
            reticleY = reticleY, mode = mode,
            onMode = { mode = it; prefs.edit().putString(KEY_MODE, it.name).apply() },
            torch = torch, onTorch = toggleTorch,
            onTap = refresh,
            onMove = { reticleY = it.coerceIn(RETICLE_Y_MIN, RETICLE_Y_MAX) },
            onMoveEnd = {
                prefs.edit().putFloat(KEY_Y, reticleY).apply()
                refresh()
            },
        )
    }
}

/** 카메라 위에 겹치는 조작 화면(위: 모드·플래시, 가운데: 조준 칸, 아래: 뜻 카드·멈추기). */
@Composable
internal fun LiveControls(
    vm: AppViewModel,
    onOpenWord: (String) -> Unit,
    paused: Boolean,
    onTogglePause: () -> Unit,
    reading: String?,
    shownWord: String?,
    result: LookupResult?,
    idioms: List<IdiomHit> = emptyList(),
    reticleY: Float,
    mode: LangMode,
    onMode: (LangMode) -> Unit,
    torch: Boolean?,
    onTorch: () -> Unit,
    onTap: () -> Unit,
    onMove: (Float) -> Unit,
    onMoveEnd: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxHeight = maxHeight
        ReticleOverlay(
            active = !paused, reading = reading, centerY = reticleY,
            onTap = onTap, onMove = onMove, onMoveEnd = onMoveEnd,
        )
        TopBar(mode = mode, onMode = onMode, torch = torch, onTorch = onTorch, modifier = Modifier.align(Alignment.TopCenter))
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 조준 칸 안의 글자가 카드의 단어와 달라지면 카드를 흐리게 해 '바뀌는 중'임을 보여 준다.
            val updating = !paused && reading != null && !reading.equals(shownWord, ignoreCase = true)
            result?.let { LiveCard(vm, it, idioms, onOpenWord, dimmed = updating, maxHeight = boxHeight * 0.42f) }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onTogglePause,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = if (paused) ButtonDefaults.buttonColors()
                else ButtonDefaults.buttonColors(containerColor = Color.Black.copy(alpha = 0.6f), contentColor = Color.White),
            ) {
                Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null, Modifier.size(28.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (paused) "다시 읽기" else "멈추기", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** 위쪽: 영→한/한→영/자동 선택과 플래시. 현재 고른 모드가 채워진 색과 체크로 보인다. */
@Composable
private fun TopBar(mode: LangMode, onMode: (LangMode) -> Unit, torch: Boolean?, onTorch: () -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SingleChoiceSegmentedButtonRow(
            Modifier.weight(1f).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(50)),
        ) {
            LangMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { onMode(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, LangMode.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = MaterialTheme.colorScheme.primary,
                        activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) { Text(m.label, fontWeight = if (mode == m) FontWeight.Bold else FontWeight.Normal) }
            }
        }
        if (torch != null) {
            FilledTonalIconButton(onClick = onTorch, modifier = Modifier.padding(start = 8.dp)) {
                Icon(if (torch) Icons.Filled.FlashOn else Icons.Filled.FlashOff, if (torch) "플래시 끄기" else "플래시 켜기")
            }
        }
    }
}

/**
 * 노란 조준 칸. 누르면 다시 읽고, 길게 누르면 '이동 모드'(파란 점선)가 되어 위아래로 끌어 옮길 수 있다.
 * 칸 밖은 두 손가락 확대에 쓰인다.
 */
@Composable
private fun ReticleOverlay(
    active: Boolean,
    reading: String?,
    centerY: Float,
    onTap: () -> Unit,
    onMove: (Float) -> Unit,
    onMoveEnd: () -> Unit,
) {
    var moving by remember { mutableStateOf(false) }
    // 터치 처리는 처음 한 번만 설치되므로 최신 콜백을 참조하게 한다.
    val tap by rememberUpdatedState(onTap)
    val move by rememberUpdatedState(onMove)
    val moveEnd by rememberUpdatedState(onMoveEnd)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val centerYState = rememberUpdatedState(centerY)
    val color = when {
        moving -> Color(0xFF42A5F5)
        active -> Color(0xFFFFD54F)
        else -> Color.White.copy(alpha = 0.5f)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heightPx = constraints.maxHeight.toFloat()
        val w = maxWidth * RETICLE_W
        val h = maxHeight * RETICLE_H
        val left = (maxWidth - w) / 2
        val top = maxHeight * centerY - h / 2
        Canvas(Modifier.fillMaxSize()) {
            val rw = size.width * RETICLE_W
            val rh = size.height * RETICLE_H
            val rl = (size.width - rw) / 2
            val rt = size.height * centerY - rh / 2
            // 조준 칸 밖을 어둡게(설정). 칸 모양대로 구멍을 뚫어 칸 안은 그대로 밝게 둔다. 화면을 덮기만 해서 인식·터치에는 영향이 없다.
            val dim = AppSettings.cameraDim.alpha
            if (dim > 0f) {
                val shade = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                    addRoundRect(RoundRect(androidx.compose.ui.geometry.Rect(Offset(rl, rt), Size(rw, rh)), CornerRadius(12f, 12f)))
                }
                drawPath(shade, Color.Black.copy(alpha = dim))
            }
            val stroke = Stroke(
                width = (if (moving) 4.dp else 3.dp).toPx(),
                pathEffect = if (moving) PathEffect.dashPathEffect(floatArrayOf(18f, 12f)) else null,
            )
            drawRoundRect(color, Offset(rl, rt), Size(rw, rh), CornerRadius(12f, 12f), style = stroke)
            drawLine(color, Offset(size.width / 2, rt + rh * 0.3f), Offset(size.width / 2, rt + rh * 0.7f), strokeWidth = 2.dp.toPx())
        }
        // 터치 영역(위아래로 조금 넉넉하게)
        val touchTopPx = with(density) { (top - 14.dp).toPx() }
        Box(
            Modifier
                .offset { IntOffset(with(density) { left.toPx() }.roundToInt(), touchTopPx.roundToInt()) }
                .size(w, h + 28.dp)
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }) }
                .pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            moving = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragEnd = { moving = false; moveEnd() },
                        onDragCancel = { moving = false; moveEnd() },
                        onDrag = { change, drag ->
                            change.consume()
                            move(centerYState.value + drag.y / heightPx)
                        },
                    )
                },
        )
        val label = when {
            moving -> "위아래로 끌어서 옮기세요"
            !active -> "멈춤 · 칸을 누르면 다시 읽어요"
            reading != null -> "읽는 중: $reading"
            else -> "글자를 찾는 중… (칸을 길게 누르면 옮길 수 있어요)"
        }
        Text(
            label,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = top + h + 6.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveCard(
    vm: AppViewModel,
    result: LookupResult,
    idioms: List<IdiomHit>,
    onOpenWord: (String) -> Unit,
    dimmed: Boolean,
    maxHeight: Dp,
) {
    Card(Modifier.fillMaxWidth().heightIn(max = maxHeight).alpha(if (dimmed) 0.55f else 1f).clickable {
        when (result) {
            is LookupResult.English -> onOpenWord(result.entry.word)
            is LookupResult.Korean -> onOpenWord(result.entry.word)
            else -> Unit
        }
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
            when (result) {
                is LookupResult.English -> {
                    val e = result.entry
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { EnglishHeader(vm, e, big = false) }
                        OnlineCardButton(e.word)
                        WordbookStar(vm, e.word, e.senses.firstOrNull()?.ko, "en")
                    }
                    // 줄에서 숙어를 찾았으면 단어 뜻보다 먼저 보여 준다(책에서는 숙어 뜻이 맞는 경우가 많다).
                    if (idioms.isNotEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp)
                                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
                                // 단어 뜻과 구분되도록 테두리를 두르되, 숙어만 튀지 않게 반쯤 연한 색으로 둔다.
                                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text("이 줄의 숙어", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            idioms.take(2).forEach { h ->
                                Column(Modifier.fillMaxWidth().clickable { onOpenWord(h.phrase) }.padding(vertical = 2.dp)) {
                                    Text(h.phrase, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                                    Text(h.meaning, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                            }
                        }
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
                        OnlineCardButton(k.word)
                        WordbookStar(vm, k.word, k.senses.firstOrNull()?.en, "ko")
                    }
                    if (k.query != k.word) {
                        Text("‘${k.query}’에서 찾은 단어", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    OnlineSearchButton(result.query)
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
        Icon(
            if (saved) Icons.Filled.Star else Icons.Filled.StarBorder,
            if (saved) "단어장에서 빼기" else "단어장에 추가",
            tint = if (saved) StarYellow else LocalContentColor.current,
        )
    }
}
