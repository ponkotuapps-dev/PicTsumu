package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntRect
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import kotlin.math.floor

/** ビューポート内のドラッグ端点を、表に交差するセル範囲へ変換する。右端・下端は排他的。 */
internal fun rectangleCellBounds(
    start: Offset,
    end: Offset,
    columnOrigin: Int,
    rowOrigin: Int,
    tilePx: Int,
    columns: Int,
    rows: Int,
): IntRect {
    fun index(value: Float, origin: Int) = floor((value - origin) / tilePx).toInt()
    return IntRect(
        index(minOf(start.x, end.x), columnOrigin).coerceIn(0, columns),
        index(minOf(start.y, end.y), rowOrigin).coerceIn(0, rows),
        (index(maxOf(start.x, end.x), columnOrigin) + 1).coerceIn(0, columns),
        (index(maxOf(start.y, end.y), rowOrigin) + 1).coerceIn(0, rows),
    )
}

/** 矩形に一部でも交差する結合セルは、通常セルと同じ論理セルとして全座標を対象にする。 */
internal fun ProjectTable.rectangleSelectionPoints(bounds: IntRect): Set<ProjectTable.Point> {
    require(
        bounds.left in 0..columns && bounds.right in bounds.left..columns &&
            bounds.top in 0..rows && bounds.bottom in bounds.top..rows
    )
    if (bounds.width == 0 || bounds.height == 0) return emptySet()
    val points = mutableSetOf<ProjectTable.Point>()
    for (y in bounds.top until bounds.bottom) for (x in bounds.left until bounds.right) {
        points.add(ProjectTable.Point(x, y))
    }
    for (merge in merges) {
        if (merge.right < bounds.left || merge.left >= bounds.right ||
            merge.bottom < bounds.top || merge.top >= bounds.bottom
        ) {
            continue
        }
        for (y in merge.top..merge.bottom) for (x in merge.left..merge.right) {
            points.add(ProjectTable.Point(x, y))
        }
    }
    return points
}

/** 初期パスでドラッグを横取りし、タップは従来のセル操作へ渡す。複数指・中断では確定しない。 */
internal fun Modifier.rectangleSelectionGesture(
    key: Any,
    onPreview: (Rect?) -> Unit,
    onComplete: (Offset, Offset) -> Unit,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down: PointerInputChange = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
        val start = down.position
        var dragging = false
        var cancelled = false
        try {
            do {
                val event: PointerEvent = awaitPointerEvent(PointerEventPass.Initial)
                val change: PointerInputChange = event.changes.firstOrNull { it.id == down.id }
                    ?: return@awaitEachGesture
                if (event.changes.count { it.pressed } > 1) cancelled = true
                if (!dragging && (change.position - start).getDistance() > viewConfiguration.touchSlop) dragging = true
                if (dragging || cancelled) event.changes.forEach { it.consume() }
                if (cancelled) return@awaitEachGesture
                if (dragging) {
                    if (!change.pressed) {
                        onComplete(start, change.position)
                        return@awaitEachGesture
                    }
                    onPreview(
                        Rect(
                            minOf(start.x, change.position.x),
                            minOf(start.y, change.position.y),
                            maxOf(start.x, change.position.x),
                            maxOf(start.y, change.position.y)
                        )
                    )
                }
            } while (change.pressed)
        } finally {
            onPreview(null)
        }
    }
}
