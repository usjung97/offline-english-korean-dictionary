package kr.engdict.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** OCR로 찾은 단어 하나와 사진 속 위치. */
internal data class OcrWord(val text: String, val box: Rect)

sealed interface CamState {
    data object Preview : CamState
    data object Processing : CamState
    class Result internal constructor(val bitmap: Bitmap, internal val words: List<OcrWord>) : CamState
    data class Error(val message: String) : CamState
}

private val WORD_RE = Regex("[A-Za-z][A-Za-z'’-]*[A-Za-z]|[A-Za-z]")

@Composable
fun CameraScreen(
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
            Text("단어를 촬영하려면 카메라 권한이 필요해요.", textAlign = TextAlign.Center)
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }, Modifier.padding(top = 16.dp)) {
                Text("권한 허용")
            }
        }
        return
    }

    var state by stateHolder
    val scope = rememberCoroutineScope()

    when (val s = state) {
        CamState.Preview, CamState.Processing -> CameraPreview(
            modifier = modifier,
            processing = s == CamState.Processing,
            onCapture = { capture ->
                state = CamState.Processing
                scope.launch {
                    state = try {
                        val bitmap = capture()
                        val words = recognize(bitmap)
                        CamState.Result(bitmap, words)
                    } catch (e: Exception) {
                        CamState.Error(e.message ?: "촬영에 실패했어요.")
                    }
                }
            },
        )
        is CamState.Result -> OcrResult(s, onOpenWord, onRetake = { state = CamState.Preview }, modifier)
        is CamState.Error -> Column(
            modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(s.message)
            Button(onClick = { state = CamState.Preview }, Modifier.padding(top = 16.dp)) { Text("다시 찍기") }
        }
    }
}

@Composable
private fun CameraPreview(
    modifier: Modifier,
    processing: Boolean,
    onCapture: (suspend () -> Bitmap) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    }
    var camera by remember { mutableStateOf<Camera?>(null) }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            provider.unbindAll()
            camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
        }, ContextCompat.getMainExecutor(context))
        onDispose { runCatching { future.get().unbindAll() } }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                // 두 손가락으로 확대(작은 글씨 촬영용)
                detectTransformGestures { _, _, zoom, _ ->
                    val cam = camera ?: return@detectTransformGestures
                    val current = cam.cameraInfo.zoomState.value?.zoomRatio ?: 1f
                    cam.cameraControl.setZoomRatio(current * zoom)
                }
            },
        )
        Text(
            "찾을 단어가 화면 안에 선명하게 들어오게 찍으세요 · 두 손가락으로 확대",
            modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
        )
        Box(Modifier.align(Alignment.BottomCenter).padding(24.dp)) {
            if (processing) {
                CircularProgressIndicator(Modifier.size(64.dp), color = Color.White)
            } else {
                FilledIconButton(
                    onClick = { onCapture { takePicture(imageCapture, context) } },
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White),
                ) {
                    Icon(Icons.Filled.CameraAlt, "촬영", tint = Color.Black, modifier = Modifier.size(36.dp))
                }
            }
        }
    }
}

private suspend fun takePicture(imageCapture: ImageCapture, context: android.content.Context): Bitmap {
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
            val rotation = img.imageInfo.rotationDegrees
            // 메모리와 OCR 속도를 위해 긴 변을 2048px 이하로 줄이고, 회전을 바로잡는다.
            val scale = minOf(1f, 2048f / maxOf(raw.width, raw.height))
            val m = Matrix().apply { postScale(scale, scale); postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        }
    }
}

/** 기기 안에 포함된 ML Kit 모델로 글자를 인식한다(인터넷 불필요). */
private suspend fun recognize(bitmap: Bitmap): List<OcrWord> {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        val out = ArrayList<OcrWord>()
        for (block in text.textBlocks) for (line in block.lines) for (el in line.elements) {
            val box = el.boundingBox ?: continue
            val match = WORD_RE.find(el.text) ?: continue
            out += OcrWord(match.value, box)
        }
        return out
    } finally {
        recognizer.close()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OcrResult(
    result: CamState.Result,
    onOpenWord: (String) -> Unit,
    onRetake: () -> Unit,
    modifier: Modifier,
) {
    val bitmap = result.bitmap
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val highlight = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current

    Column(modifier.fillMaxSize()) {
        Text(
            if (result.words.isEmpty()) "글자를 찾지 못했어요. 더 가까이, 밝은 곳에서 찍어 보세요."
            else "사진 속 단어를 누르면 뜻을 볼 수 있어요.",
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val boxW = with(density) { maxWidth.toPx() }
            val boxH = with(density) { maxHeight.toPx() }
            // ContentScale.Fit 과 같은 방식으로 사진 좌표 → 화면 좌표를 계산
            val scale = minOf(boxW / bitmap.width, boxH / bitmap.height)
            val offX = (boxW - bitmap.width * scale) / 2f
            val offY = (boxH - bitmap.height * scale) / 2f

            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            Canvas(
                Modifier.fillMaxSize().pointerInput(result) {
                    detectTapGestures { p ->
                        val x = (p.x - offX) / scale
                        val y = (p.y - offY) / scale
                        // 손가락 크기를 감안해 박스를 약간 넓혀서 판정
                        val pad = (12.dp.toPx() / scale).toInt()
                        result.words.firstOrNull { w ->
                            Rect(w.box).apply { inset(-pad, -pad) }.contains(x.toInt(), y.toInt())
                        }?.let { onOpenWord(it.text) }
                    }
                },
            ) {
                result.words.forEach { w ->
                    drawRect(
                        color = highlight,
                        topLeft = Offset(offX + w.box.left * scale, offY + w.box.top * scale),
                        size = Size(w.box.width() * scale, w.box.height() * scale),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    drawRect(
                        color = highlight.copy(alpha = 0.15f),
                        topLeft = Offset(offX + w.box.left * scale, offY + w.box.top * scale),
                        size = Size(w.box.width() * scale, w.box.height() * scale),
                    )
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
