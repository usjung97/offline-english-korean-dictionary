package kr.engdict.app.ui

import kr.engdict.app.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxWithConstraints
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** 손가락으로 쓴 획 하나. [times]는 각 점을 찍은 시각(ms)으로, Digital Ink 인식기가 쓴다. */
class InkStroke(val points: List<Offset>, val times: List<Long>)

/** 손가락으로 쓴 획들. */
class Ink {
    val strokes = mutableStateListOf<InkStroke>()
    var current by mutableStateOf<List<Offset>>(emptyList())
        private set
    private var currentTimes: List<Long> = emptyList()
    /** 획이 끝날 때마다 1씩 늘어난다(자동 인식 타이머용). */
    var version by mutableStateOf(0)
        private set
    /** 손글씨 칸의 크기(px). Digital Ink에 쓰는 칸 크기를 알려 주는 데 쓴다. */
    var areaWidth = 0f
    var areaHeight = 0f

    val isEmpty get() = strokes.isEmpty() && current.isEmpty()

    fun start(p: Offset, t: Long) { current = listOf(p); currentTimes = listOf(t) }
    fun move(p: Offset, t: Long) { current = current + p; currentTimes = currentTimes + t }
    fun end() {
        if (current.isNotEmpty()) strokes += InkStroke(current, currentTimes)
        current = emptyList()
        currentTimes = emptyList()
        version++
    }

    fun clear() {
        strokes.clear()
        current = emptyList()
        currentTimes = emptyList()
    }
}

/**
 * 손글씨 칸. [onStrokeStart]는 이 칸에서 새 획을 시작할 때 불린다
 * (한 글자씩 모드에서 옆 칸에 쓰기 시작하면 앞 칸을 바로 인식하는 데 쓴다).
 */
@Composable
fun HandwritingBox(
    ink: Ink,
    guide: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    /** 손으로 쓴 것 같은 흐린 예시 글자(워터마크). 한 획이라도 쓰기 시작하면 사라진다. */
    sample: String? = null,
    onStrokeStart: () -> Unit = {},
) {
    val outline = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val pen = MaterialTheme.colorScheme.onSurface
    // pointerInput은 칸이 처음 그려질 때 한 번만 시작되므로, 최신 콜백을 따로 붙들어 둔다.
    val strokeStart by rememberUpdatedState(onStrokeStart)
    Box(
        modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp))
            .border(if (active) 2.dp else 1.dp, outline, RoundedCornerShape(12.dp))
            .onSizeChanged { ink.areaWidth = it.width.toFloat(); ink.areaHeight = it.height.toFloat() }
            .pointerInput(ink) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    strokeStart()
                    ink.start(down.position, down.uptimeMillis)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        if (change.positionChange() != Offset.Zero) {
                            ink.move(change.position, change.uptimeMillis)
                            change.consume()
                        }
                    }
                    ink.end()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (ink.isEmpty) {
            if (sample != null) {
                BoxWithConstraints(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                    // 칸 높이에 맞추되, 긴 예시(단어)는 칸 너비를 넘지 않게 줄인다. Caveat 글자 폭은 대략 글자 크기의 0.45배.
                    val byHeight = maxHeight * if (sample.length == 1) 0.62f else 0.55f
                    val byWidth = maxWidth * 0.85f / (sample.length * 0.45f)
                    val size = with(LocalDensity.current) { minOf(byHeight, byWidth).toSp() }
                    Text(
                        sample,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.13f),
                        fontFamily = HandwritingGuideFont,
                        fontSize = size,
                        lineHeight = size,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Text(
                    guide,
                    Modifier.align(Alignment.TopStart).padding(horizontal = 10.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
            } else {
                Text(guide, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Canvas(Modifier.matchParentSize()) {
            val width = max(6f, size.minDimension / 28f)
            val all = ink.strokes.map { it.points } + listOf(ink.current)
            for (s in all) {
                if (s.isEmpty()) continue
                if (s.size == 1) {
                    drawCircle(pen, radius = width / 2, center = s[0])
                    continue
                }
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s[0].x, s[0].y)
                    for (p in s.drop(1)) lineTo(p.x, p.y)
                }
                drawPath(path, pen, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** 손글씨 칸의 흐린 예시 글자에 쓰는 손글씨 느낌의 글꼴(Caveat, OFL. 영문만 넣어 두었다). */
private val HandwritingGuideFont = FontFamily(Font(R.font.handwriting_guide))

object HandwritingImage {
    /**
     * 글자 인식기에 넣을 그림: 흰 바탕에 검은 글씨, 쓴 부분만 잘라 글자 높이를 [targetHeight]로 맞추고
     * 둘레에 넉넉한 여백을 둔다. 손글씨 굵기와 상관없이 같은 굵기로 다시 그린다.
     */
    fun render(strokes: List<List<Offset>>, targetHeight: Int = 160): Bitmap? {
        val points = strokes.flatten()
        if (points.isEmpty()) return null
        val minX = points.minOf { it.x }; val maxX = points.maxOf { it.x }
        val minY = points.minOf { it.y }; val maxY = points.maxOf { it.y }
        val w = max(maxX - minX, 1f); val h = max(maxY - minY, 1f)
        // 'ㅡ'나 '-'처럼 납작한 글씨가 지나치게 커지지 않도록 긴 변 기준으로도 제한한다.
        val scale = minOf(targetHeight / h, targetHeight * 3f / w)
        val margin = targetHeight / 2
        val bw = (w * scale).toInt() + margin * 2
        val bh = (h * scale).toInt() + margin * 2
        val bmp = Bitmap.createBitmap(max(bw, 2 * targetHeight), max(bh, targetHeight + margin * 2), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        val ox = (bmp.width - w * scale) / 2 - minX * scale
        val oy = (bmp.height - h * scale) / 2 - minY * scale
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = max(4f, targetHeight / 14f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (s in strokes) {
            if (s.isEmpty()) continue
            if (s.size == 1) {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(s[0].x * scale + ox, s[0].y * scale + oy, paint.strokeWidth / 2, paint)
                paint.style = Paint.Style.STROKE
                continue
            }
            val path = Path()
            path.moveTo(s[0].x * scale + ox, s[0].y * scale + oy)
            for (p in s.drop(1)) path.lineTo(p.x * scale + ox, p.y * scale + oy)
            canvas.drawPath(path, paint)
        }
        return bmp
    }
}

object HandwritingText {
    private val LOOKALIKE = mapOf('0' to 'o', '1' to 'l', '5' to 's', '|' to 'l', '!' to 'l', '$' to 's', '€' to 'e')

    /**
     * 인식 결과를 사전 검색어로 다듬는다. 한글이 있으면 한글만, 없으면 영어 글자만 남긴다.
     * 손글씨에서 자주 헷갈리는 숫자·기호(0→o, 1→l)는 영어 글자로 바꾼다.
     */
    fun clean(raw: String, singleChar: Boolean): String {
        val text = raw.replace('\n', ' ').trim()
        if (text.isEmpty()) return ""
        val hangul = text.filter { it in '가'..'힣' || it == ' ' }.trim()
        if (hangul.any { it != ' ' }) {
            val h = hangul.replace(Regex("\\s+"), " ")
            return if (singleChar) h.first { it != ' ' }.toString() else h
        }
        val latin = text.map { LOOKALIKE[it] ?: it }
            .filter { it in 'a'..'z' || it in 'A'..'Z' || it == ' ' || it == '\'' || it == '-' }
            .joinToString("").trim().replace(Regex("\\s+"), " ")
        if (latin.isEmpty()) return ""
        // 한 글자씩 쓸 때 'I'와 'l', 'O'와 'o'처럼 대소문자 구분이 어려워 소문자로 통일한다.
        return if (singleChar) latin.first { it != ' ' }.lowercaseChar().toString() else latin.lowercase()
    }
}
