package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.drawScrollIndicator
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors

/** 固定高さの行と四辺の余白を持つ表の、縦横独立のスクロール位置を描画する。 */
@Composable
internal fun Modifier.tableScrollIndicators(
    vertical: LazyListState,
    rows: Int,
    tilePx: Int,
    edgePx: Int,
    paddingPx: Int,
    horizontalMaximum: Float,
    horizontalOffset: () -> Float,
): Modifier {
    val color = appColors().fgTextSub.copy(alpha = 0.6f)
    return drawWithContent {
        drawContent()
        val viewport = vertical.layoutInfo.viewportSize.height
        val verticalMaximum = (rows.toLong() * tilePx + 2L * (edgePx.toLong() + paddingPx) - viewport)
            .coerceAtLeast(0).toFloat()
        val index = vertical.firstVisibleItemIndex
        val preceding = if (edgePx > 0 && index > 0) {
            edgePx.toLong() + (index - 1L) * tilePx
        } else if (edgePx > 0) 0L else index.toLong() * tilePx
        val verticalOffset = (preceding + vertical.firstVisibleItemScrollOffset).toFloat()
        drawScrollIndicator(Orientation.Horizontal, horizontalOffset(), horizontalMaximum, size.width, color)
        // 横インジケーターと右下（RTLでは左下）で重ならないようにする。
        drawScrollIndicator(
            Orientation.Vertical,
            verticalOffset,
            verticalMaximum,
            viewport.toFloat(),
            color,
            endGap = if (horizontalMaximum > 0f) 6.dp.toPx() else 0f
        )
    }
}
