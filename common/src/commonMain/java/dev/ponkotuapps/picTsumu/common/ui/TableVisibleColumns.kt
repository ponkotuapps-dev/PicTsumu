package dev.ponkotuapps.picTsumu.common.ui

/** Columns intersecting the viewport plus one column of overscan on either side. */
internal fun tableVisibleColumns(count: Int, scrollPx: Int, viewportPx: Int, tilePx: Int, leadingPx: Int): IntRange {
    require(count > 0 && tilePx > 0 && scrollPx >= 0 && viewportPx >= 0 && leadingPx >= 0)
    val start = ((scrollPx.toLong() - leadingPx).coerceAtLeast(0L) / tilePx - 1).coerceIn(0L, count.toLong() - 1).toInt()
    val end = ((scrollPx.toLong() + viewportPx - leadingPx).coerceAtLeast(0L) / tilePx + 1).coerceIn(0L, count.toLong() - 1).toInt()
    return start..maxOf(start, end)
}
