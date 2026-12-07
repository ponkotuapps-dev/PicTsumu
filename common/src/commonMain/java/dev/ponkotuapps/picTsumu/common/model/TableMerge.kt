package dev.ponkotuapps.picTsumu.common.model

/** A validated merge can be inspected before potentially removing images. */
class TableMerge internal constructor(
    private val source: ProjectTable,
    private val bounds: ProjectTable.Merge,
    private val includedMerges: Set<ProjectTable.Merge>,
    val removedImages: List<ProjectTable.Cell>,
) {
    fun apply(): ProjectTable {
        val removedPoints = removedImages.map { it.x to it.y }.toSet()
        val retained = source.cells.filterNot { (it.x to it.y) in removedPoints }.map { cell ->
            if (cell.x in bounds.left..bounds.right && cell.y in bounds.top..bounds.bottom) {
                cell.copy(x = bounds.left, y = bounds.top)
            } else {
                cell
            }
        }
        return source.withNormalizedContents(retained, source.merges.filterNot { it in includedMerges } + bounds)
    }
}

/** Select complete existing merges and require the resulting cell set to be rectangular. */
fun ProjectTable.prepareMerge(selected: Set<ProjectTable.Point>): TableMerge {
    validate()
    require(revision < Long.MAX_VALUE && selected.isNotEmpty())
    require(selected.all { it.x in 0 until columns && it.y in 0 until rows })
    val selectedMerges = merges.filter { merge ->
        selected.any {
            it.x in merge.left..merge.right && it.y in merge.top..merge.bottom
        }
    }
    val covered = BooleanArray(columns * rows)
    selected.forEach { covered[it.y * columns + it.x] = true }
    for (merge in selectedMerges) for (y in merge.top..merge.bottom) for (x in merge.left..merge.right) covered[
        y *
            columns + x
    ] = true
    val left = minOf(selected.minOf { it.x }, selectedMerges.minOfOrNull { it.left } ?: columns)
    val top = minOf(selected.minOf { it.y }, selectedMerges.minOfOrNull { it.top } ?: rows)
    val right = maxOf(selected.maxOf { it.x }, selectedMerges.maxOfOrNull { it.right } ?: -1)
    val bottom = maxOf(selected.maxOf { it.y }, selectedMerges.maxOfOrNull { it.bottom } ?: -1)
    require(left != right || top != bottom) { "select at least two cells" }
    for (y in top..bottom) for (x in left..right) require(covered[y * columns + x]) { "selection is not rectangular" }
    require(
        selectedMerges.size != 1 || selectedMerges.single().let {
            it.left != left || it.top != top || it.right != right || it.bottom != bottom
        }
    ) { "selection is already merged" }
    val images = cells.filter { it.x in left..right && it.y in top..bottom }.sortedWith(compareBy({ it.y }, { it.x }))
    val first = images.firstOrNull()
    val restore = first?.let { cell ->
        merges.firstOrNull { it.left == cell.x && it.top == cell.y }?.restore ?: ProjectTable.Point(cell.x, cell.y)
    }
    return TableMerge(
        detached(),
        ProjectTable.Merge(left, top, right, bottom, restore),
        selectedMerges.toSet(),
        images.drop(1)
    )
}

/** Restore a merged image to its recorded cell and normalize the remaining table. */
fun ProjectTable.unmergeAt(x: Int, y: Int): ProjectTable {
    validate()
    require(revision < Long.MAX_VALUE)
    val merge = requireNotNull(
        merges.firstOrNull {
            x in it.left..it.right && y in it.top..it.bottom
        }
    ) { "cell is not merged" }
    return withNormalizedContents(cellsAfterUnmerging(listOf(merge)), merges - merge)
}

/** 結合解除位置へ画像を戻す。配置計画で使うため、まだ座標正規化は行わない。 */
internal fun ProjectTable.cellsAfterUnmerging(regions: Collection<ProjectTable.Merge>): List<ProjectTable.Cell> {
    val restores = regions.associateBy { ProjectTable.Point(it.left, it.top) }
    return cells.map { cell ->
        val merge = restores[ProjectTable.Point(cell.x, cell.y)]
        if (merge != null) {
            val restore = requireNotNull(merge.restore)
            cell.copy(x = restore.x, y = restore.y)
        } else {
            cell
        }
    }
}

private fun ProjectTable.withNormalizedContents(
    newCells: List<ProjectTable.Cell>,
    newMerges: List<ProjectTable.Merge>
): ProjectTable {
    if (newCells.isEmpty()) {
        return copy(
            revision = revision + 1,
            columns = 1,
            rows = 1,
            cells = emptyList(),
            merges = emptyList(),
            rowSizes = emptyMap(),
            columnSizes = emptyMap()
        ).also {
            it.validate()
        }
    }
    val minX = minOf(newCells.minOf { it.x }, newMerges.minOfOrNull { it.left } ?: columns)
    val minY = minOf(newCells.minOf { it.y }, newMerges.minOfOrNull { it.top } ?: rows)
    val maxX = maxOf(newCells.maxOf { it.x }, newMerges.maxOfOrNull { it.right } ?: -1)
    val maxY = maxOf(newCells.maxOf { it.y }, newMerges.maxOfOrNull { it.bottom } ?: -1)
    return copy(
        revision = revision + 1,
        columns = maxX - minX + 1,
        rows = maxY - minY + 1,
        rowSizes = rowSizes.normalizedAxis(minY, maxY),
        columnSizes = columnSizes.normalizedAxis(minX, maxX),
        cells = newCells.map { it.copy(x = it.x - minX, y = it.y - minY) },
        merges = newMerges.map { merge ->
            merge.copy(
                left = merge.left - minX,
                right = merge.right - minX,
                top = merge.top - minY,
                bottom = merge.bottom - minY,
                restore = merge.restore?.let { it.copy(x = it.x - minX, y = it.y - minY) }
            )
        },
    ).also { it.validate() }
}
