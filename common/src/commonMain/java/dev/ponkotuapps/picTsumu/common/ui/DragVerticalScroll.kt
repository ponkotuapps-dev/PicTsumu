package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors

/** 標準のタッチ・ホイール・nested scrollにマウスドラッグと非操作型スクロールインジケーターを追加する。 */
@Composable
internal fun Modifier.dragVerticalScroll(state: ScrollState = rememberScrollState()): Modifier =
    verticalScrollIndicator(state).pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val started = awaitVerticalTouchSlopOrCancellation(down.id) { change, beyond ->
                state.dispatchRawDelta(-beyond)
                change.consume()
            }
            if (started != null) {
                verticalDrag(started.id) { change ->
                    state.dispatchRawDelta(-change.positionChange().y)
                    change.consume()
                }
            }
        }
    }.verticalScroll(state)

/** コンテンツの可視割合・スクロール位置をビューポート右端（RTLでは左端）に描画する。 */
@Composable
private fun Modifier.verticalScrollIndicator(state: ScrollState): Modifier {
    val color = appColors().fgBorder.copy(alpha = 0.5f)
    return drawWithContent {
        drawContent()
        val maximum = state.maxValue
        val viewport = state.viewportSize
        if (maximum <= 0 || maximum == Int.MAX_VALUE || viewport <= 0) return@drawWithContent
        drawScrollIndicator(Orientation.Vertical, state.value.toFloat(), maximum.toFloat(), viewport.toFloat(), color)
    }
}

/** レイアウトやポインター入力を変更せず、指定軸の可視割合と位置だけを描画する。 */
internal fun DrawScope.drawScrollIndicator(
    orientation: Orientation,
    offset: Float,
    maximum: Float,
    viewport: Float,
    color: Color,
    endGap: Float = 0f,
) {
    if (maximum <= 0f || viewport <= 0f) return
    val vertical = orientation == Orientation.Vertical
    val thickness = 4.dp.toPx()
    val inset = 2.dp.toPx()
    val trackLength = (if (vertical) size.height else size.width) - 2 * inset - endGap
    val crossLength = if (vertical) size.width else size.height
    if (trackLength <= 0f || crossLength < thickness + inset) return
    val thumbLength = (trackLength * viewport / (viewport + maximum))
        .coerceIn(minOf(24.dp.toPx(), trackLength), trackLength)
    val start = inset + (trackLength - thumbLength) * (offset / maximum).coerceIn(0f, 1f)
    val cross = crossLength - inset - thickness
    val rtl = layoutDirection == LayoutDirection.Rtl
    drawRoundRect(
        color,
        topLeft = if (vertical) {
            Offset(if (rtl) inset else cross, start)
        } else {
            Offset(if (rtl) size.width - start - thumbLength else start, cross)
        },
        size = if (vertical) Size(thickness, thumbLength) else Size(thumbLength, thickness),
        cornerRadius = CornerRadius(thickness / 2),
    )
}
