package kr.engdict.app.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp

/**
 * 목록 오른쪽에 늘 보이는 얇은 스크롤 막대. 목록이 화면보다 길 때만 그린다.
 * 아래에 항목이 더 있다는 것을 알 수 있게 스크롤하지 않을 때도 보인다.
 */
fun Modifier.verticalScrollbar(state: LazyListState): Modifier = composed {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val track = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.10f)
    drawWithContent {
        drawContent()
        val info = state.layoutInfo
        val visible = info.visibleItemsInfo
        val total = info.totalItemsCount
        if (visible.isEmpty() || total == 0) return@drawWithContent
        val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
        val avg = visible.sumOf { it.size }.toFloat() / visible.size
        val content = avg * total
        if (content <= viewport + 1f) return@drawWithContent
        val first = visible.first()
        val scrolled = first.index * avg - first.offset
        val width = 4.dp.toPx()
        val x = size.width - width - 1.dp.toPx()
        val thumb = (viewport / content * size.height).coerceAtLeast(24.dp.toPx())
        val top = (scrolled / (content - viewport)).coerceIn(0f, 1f) * (size.height - thumb)
        val r = CornerRadius(width / 2)
        drawRoundRect(track, Offset(x, 0f), Size(width, size.height), r)
        drawRoundRect(color, Offset(x, top), Size(width, thumb), r)
    }
}

