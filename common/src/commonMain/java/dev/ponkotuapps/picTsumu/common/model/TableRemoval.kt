package dev.ponkotuapps.picTsumu.common.model

/** Remove an image and normalize the remaining images and merge references. */
fun ProjectTable.removeImage(x: Int, y: Int): ProjectTable {
    require(cells.any { it.x == x && it.y == y }) { "cell has no image" }
    return removeImages(setOf(ProjectTable.Point(x, y)))
}

/** Remove all selected images using their original coordinates, then normalize once. */
fun ProjectTable.removeImages(points: Set<ProjectTable.Point>): ProjectTable {
    validate()
    require(revision < Long.MAX_VALUE && points.isNotEmpty())
    require(points.all { it.x in 0 until columns && it.y in 0 until rows })
    val actual = cells.filter { ProjectTable.Point(it.x, it.y) in points }
    require(actual.isNotEmpty()) { "selection has no images" }
    val removedPoints = actual.map { ProjectTable.Point(it.x, it.y) }.toSet()
    val remaining = cells.filterNot { ProjectTable.Point(it.x, it.y) in removedPoints }
    if (remaining.isEmpty()) {
        return copy(
            revision = revision + 1,
            columns = 1,
            rows = 1,
            cells = emptyList(),
            merges = emptyList(),
            rowSizes = emptyMap(),
            columnSizes = emptyMap()
        )
            .also { it.validate() }
    }
    val remainingMerges = merges.map { merge ->
        if (ProjectTable.Point(merge.left, merge.top) in removedPoints) merge.copy(restore = null) else merge
    }
    val minX = minOf(remaining.minOf { it.x }, remainingMerges.minOfOrNull { it.left } ?: columns)
    val minY = minOf(remaining.minOf { it.y }, remainingMerges.minOfOrNull { it.top } ?: rows)
    val maxX = maxOf(remaining.maxOf { it.x }, remainingMerges.maxOfOrNull { it.right } ?: -1)
    val maxY = maxOf(remaining.maxOf { it.y }, remainingMerges.maxOfOrNull { it.bottom } ?: -1)
    val shiftedCells = remaining.map { it.copy(x = it.x - minX, y = it.y - minY) }
    val shiftedMerges = remainingMerges.map { merge ->
        merge.copy(
            left = merge.left - minX,
            top = merge.top - minY,
            right = merge.right - minX,
            bottom = merge.bottom - minY,
            restore = merge.restore?.let { it.copy(x = it.x - minX, y = it.y - minY) }
        )
    }
    return copy(
        revision = revision + 1,
        columns = maxX - minX + 1,
        rows = maxY - minY + 1,
        rowSizes = rowSizes.normalizedAxis(minY, maxY),
        columnSizes = columnSizes.normalizedAxis(minX, maxX),
        cells = shiftedCells,
        merges = shiftedMerges
    ).also { it.validate() }
}
