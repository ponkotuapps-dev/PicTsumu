package dev.ponkotuapps.picTsumu.common.model

/** A prepared move uses original coordinates and can be inspected before it is applied. */
class TableMove internal constructor(
    private val source: ProjectTable,
    private val selected: Set<ProjectTable.Point>,
    private val selectedMerges: List<ProjectTable.Merge>,
    private val overwrittenMerges: Set<ProjectTable.Merge>,
    private val dx: Int,
    private val dy: Int,
    val overwrittenImages: List<ProjectTable.Cell>,
) {
    private fun isSelected(x: Int, y: Int): Boolean = ProjectTable.Point(x, y) in selected ||
        selectedMerges.any { x in it.left..it.right && y in it.top..it.bottom }

    /** Apply atomically to the snapshot. The caller must obtain confirmation when needed. */
    fun apply(): ProjectTable {
        val moved = source.cells.mapNotNull { cell ->
            when {
                isSelected(cell.x, cell.y) -> cell.copy(x = cell.x + dx, y = cell.y + dy)
                isSelected(cell.x - dx, cell.y - dy) -> null
                else -> cell
            }
        }
        if (moved.isEmpty()) return source.copy(
            revision = source.revision + 1, columns = 1, rows = 1, cells = emptyList(), merges = emptyList(),
        ).also { it.validate() }
        val updatedMerges = source.merges.mapNotNull { merge ->
            when (merge) {
                in selectedMerges -> merge.copy(
                    left = merge.left + dx, right = merge.right + dx,
                    top = merge.top + dy, bottom = merge.bottom + dy,
                    restore = merge.restore?.let { it.copy(x = it.x + dx, y = it.y + dy) },
                )
                in overwrittenMerges -> null
                else -> merge
            }
        }
        val minX = minOf(moved.minOf { it.x }, updatedMerges.minOfOrNull { it.left } ?: source.columns)
        val minY = minOf(moved.minOf { it.y }, updatedMerges.minOfOrNull { it.top } ?: source.rows)
        val maxX = maxOf(moved.maxOf { it.x }, updatedMerges.maxOfOrNull { it.right } ?: -1)
        val maxY = maxOf(moved.maxOf { it.y }, updatedMerges.maxOfOrNull { it.bottom } ?: -1)
        return source.copy(
            revision = source.revision + 1,
            columns = maxX - minX + 1,
            rows = maxY - minY + 1,
            cells = moved.map { it.copy(x = it.x - minX, y = it.y - minY) },
            merges = updatedMerges.map { merge ->
                merge.copy(left = merge.left - minX, right = merge.right - minX,
                    top = merge.top - minY, bottom = merge.bottom - minY,
                    restore = merge.restore?.let { it.copy(x = it.x - minX, y = it.y - minY) })
            },
        ).also { it.validate() }
    }
}

/** Prepare a move of selected cells relative to their bounding box's top-left corner.
 * A selected part of a merge selects the entire merge. Destination merges must be fully covered.
 */
fun ProjectTable.prepareMove(selected: Set<ProjectTable.Point>, target: ProjectTable.Point): TableMove {
    validate()
    require(revision < Long.MAX_VALUE && selected.isNotEmpty())
    require(selected.all { it.x in 0 until columns && it.y in 0 until rows })
    require(target.x in 0 until columns && target.y in 0 until rows)
    val selectedMerges = merges.filter { merge -> selected.any { it.x in merge.left..merge.right && it.y in merge.top..merge.bottom } }
    val originX = minOf(selected.minOf { it.x }, selectedMerges.minOfOrNull { it.left } ?: columns)
    val originY = minOf(selected.minOf { it.y }, selectedMerges.minOfOrNull { it.top } ?: rows)
    val dx = target.x - originX
    val dy = target.y - originY
    fun isSelected(x: Int, y: Int) = ProjectTable.Point(x, y) in selected ||
        selectedMerges.any { x in it.left..it.right && y in it.top..it.bottom }
    fun isDestination(x: Int, y: Int) = isSelected(x - dx, y - dy)
    require(selected.all { it.x + dx in 0 until columns && it.y + dy in 0 until rows } &&
        selectedMerges.all { it.left + dx >= 0 && it.right + dx < columns && it.top + dy >= 0 && it.bottom + dy < rows }) { "move outside table" }
    val overwrittenMerges = mutableSetOf<ProjectTable.Merge>()
    for (merge in merges) {
        if (merge in selectedMerges) continue
        var covered = 0
        for (y in merge.top..merge.bottom) for (x in merge.left..merge.right) if (isDestination(x, y)) covered++
        val size = (merge.right - merge.left + 1) * (merge.bottom - merge.top + 1)
        require(covered == 0 || covered == size) { "move partially overwrites merged cells" }
        if (covered == size) overwrittenMerges.add(merge)
    }
    val overwritten = cells.filter { isDestination(it.x, it.y) && !isSelected(it.x, it.y) }
    return TableMove(detached(), selected.toSet(), selectedMerges.toList(), overwrittenMerges, dx, dy, overwritten)
}
