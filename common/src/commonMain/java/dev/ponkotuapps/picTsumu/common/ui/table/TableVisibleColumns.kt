package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.ui.unit.IntRect
import dev.ponkotuapps.picTsumu.common.model.ProjectTable

/** Columns intersecting the viewport plus one column of overscan on either side. */
internal fun tableVisibleColumns(count: Int, scrollPx: Int, viewportPx: Int, tilePx: Int, leadingPx: Int): IntRange {
    require(count > 0 && tilePx > 0 && scrollPx >= 0 && viewportPx >= 0 && leadingPx >= 0)
    val start = ((scrollPx.toLong() - leadingPx).coerceAtLeast(0L) / tilePx - 1).coerceIn(
        0L,
        count.toLong() - 1
    ).toInt()
    val end = ((scrollPx.toLong() + viewportPx - leadingPx).coerceAtLeast(0L) / tilePx + 1).coerceIn(
        0L,
        count.toLong() - 1
    ).toInt()
    return start..maxOf(start, end)
}

/** 横スクロールする表のセル・四辺ボタン・余白を含むコンテンツ座標。 */
internal data class TableHorizontalGeometry(val firstCellPx: Int, val maxScrollPx: Float)

/** コンテンツが収まる場合は中央寄せし、収まらない場合は余白もスクロール対象にする。 */
internal fun tableHorizontalGeometry(
    columns: Int,
    viewportPx: Int,
    tilePx: Int,
    edgePx: Int,
    paddingPx: Int,
): TableHorizontalGeometry {
    require(columns > 0 && viewportPx >= 0 && tilePx > 0 && edgePx >= 0 && paddingPx >= 0)
    val contentWidth = columns.toLong() * tilePx + 2L * (edgePx.toLong() + paddingPx)
    val spare = viewportPx.toLong() - contentWidth
    val firstCell = (spare.coerceAtLeast(0) / 2 + edgePx + paddingPx).coerceAtMost(Int.MAX_VALUE.toLong())
    return TableHorizontalGeometry(firstCell.toInt(), (-spare).coerceAtLeast(0).toFloat())
}

/** 拡大前の指の位置に対応するセル座標を、新しいコンテンツ原点に合わせて維持する。 */
internal fun tableZoomScrollOffset(
    oldOffset: Float,
    centroidPx: Float,
    oldTilePx: Int,
    newTilePx: Int,
    oldGeometry: TableHorizontalGeometry,
    newGeometry: TableHorizontalGeometry,
): Float {
    val cellCoordinate = (oldOffset.coerceIn(0f, oldGeometry.maxScrollPx) + centroidPx - oldGeometry.firstCellPx) /
        oldTilePx
    return (newGeometry.firstCellPx + cellCoordinate * newTilePx - centroidPx).coerceIn(0f, newGeometry.maxScrollPx)
}

/** 結合セルの論理矩形と、実際にコンポーズするビューポート内の矩形。 */
internal data class MergedViewportBounds(
    val full: IntRect,
    val visible: IntRect,
)

/** 代表セルが画面外にある結合も含め、可視領域に限定した操作矩形を得る。 */
internal fun mergedViewportBounds(
    merge: ProjectTable.Merge,
    columnOrigin: Int,
    rowOrigin: Int,
    tilePx: Int,
    viewportWidth: Int,
    viewportHeight: Int,
): MergedViewportBounds? {
    val full = IntRect(
        columnOrigin + merge.left * tilePx,
        rowOrigin + merge.top * tilePx,
        columnOrigin + (merge.right + 1) * tilePx,
        rowOrigin + (merge.bottom + 1) * tilePx,
    )
    val visible = IntRect(
        full.left.coerceAtLeast(0),
        full.top.coerceAtLeast(0),
        full.right.coerceAtMost(viewportWidth),
        full.bottom.coerceAtMost(viewportHeight),
    )
    return if (visible.width > 0 && visible.height > 0) MergedViewportBounds(full, visible) else null
}

/** Extra destination rows are virtual lazy items, so no huge Compose layout is measured. */
internal data class TableVerticalGeometry(
    val rows: Int,
    val tilePx: Int,
    val edgePx: Int,
    val extra: Int,
) {
    val leadingItems get() = extra + 1
    val marginPx get() = extra * tilePx + edgePx

    /** Relative to the first real cell. */
    fun itemTop(index: Int): Int = when {
        index < extra -> (index - extra) * tilePx - edgePx
        index == extra -> -edgePx
        index <= extra + rows -> (index - leadingItems) * tilePx
        index == extra + rows + 1 -> rows * tilePx
        else -> (index - leadingItems - 1) * tilePx + edgePx
    }

    fun contentOffset(index: Int, offset: Int): Int = itemTop(index) + marginPx + offset

    fun itemAt(offset: Int): Pair<Int, Int> {
        val relative = offset - marginPx
        val index = when {
            relative < -edgePx -> offset / tilePx
            relative < 0 -> extra
            relative < rows * tilePx -> leadingItems + relative / tilePx
            relative < rows * tilePx + edgePx -> leadingItems + rows
            else -> leadingItems + rows + 1 + (relative - rows * tilePx - edgePx) / tilePx
        }.coerceIn(0, 2 * extra + rows + 1)
        return index to (relative - itemTop(index)).coerceAtLeast(0)
    }
}
