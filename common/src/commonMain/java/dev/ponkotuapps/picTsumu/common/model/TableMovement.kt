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
    private val singleImageIntoMerge: Pair<ProjectTable.Cell, ProjectTable.Merge>? = null,
) {
    private fun isSelected(x: Int, y: Int): Boolean = ProjectTable.Point(x, y) in selected ||
        selectedMerges.any { x in it.left..it.right && y in it.top..it.bottom }

    /** Apply atomically to the snapshot. The caller must obtain confirmation when needed. */
    fun apply(): ProjectTable {
        singleImageIntoMerge?.let { (image, destination) ->
            val target = ProjectTable.Point(destination.left, destination.top)
            val moved = source.cells.mapNotNull { cell ->
                when {
                    cell.x == image.x && cell.y == image.y -> cell.copy(x = target.x, y = target.y)
                    cell.x == target.x && cell.y == target.y -> null
                    else -> cell
                }
            }
            // 単一画像を既存の結合セルへ置く場合は、結合範囲そのものを移動・破壊しない。
            val updatedMerges = source.merges.map { merge ->
                when {
                    merge == destination -> merge.copy(restore = merge.restore ?: target)
                    merge.left == image.x && merge.top == image.y -> merge.copy(restore = null)
                    else -> merge
                }
            }
            return normalize(moved, updatedMerges)
        }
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
        return normalize(moved, updatedMerges)
    }

    /** 移動結果を画像と結合範囲の最小矩形に正規化する。 */
    private fun normalize(moved: List<ProjectTable.Cell>, updatedMerges: List<ProjectTable.Merge>): ProjectTable {
        val minX = minOf(moved.minOf { it.x }, updatedMerges.minOfOrNull { it.left } ?: Int.MAX_VALUE)
        val minY = minOf(moved.minOf { it.y }, updatedMerges.minOfOrNull { it.top } ?: Int.MAX_VALUE)
        val maxX = maxOf(moved.maxOf { it.x }, updatedMerges.maxOfOrNull { it.right } ?: Int.MIN_VALUE)
        val maxY = maxOf(moved.maxOf { it.y }, updatedMerges.maxOfOrNull { it.bottom } ?: Int.MIN_VALUE)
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
 * A selected part of a merge selects the entire merge. Range moves must fully cover destination merges.
 * A single occupied logical cell can instead place its image inside an existing destination merge.
 * A target on an adjacent edge places the whole selection outside the original table on that axis.
 */
fun ProjectTable.prepareMove(selected: Set<ProjectTable.Point>, target: ProjectTable.Point): TableMove {
    validate()
    require(revision < Long.MAX_VALUE && selected.isNotEmpty())
    require(selected.all { it.x in 0 until columns && it.y in 0 until rows })
    val inside = target.x in 0 until columns && target.y in 0 until rows
    val horizontalEdge = (target.x == -1 || target.x == columns) && target.y in 0 until rows
    val verticalEdge = (target.y == -1 || target.y == rows) && target.x in 0 until columns
    require(inside || horizontalEdge || verticalEdge) { "invalid move destination" }
    val selectedMerges = merges.filter { merge -> selected.any { it.x in merge.left..merge.right && it.y in merge.top..merge.bottom } }
    // 複数の論理セルからなる範囲移動とは区別し、単一画像は結合セルを一つの移動先として扱う。
    val singleSource = when {
        selectedMerges.isEmpty() && selected.size == 1 -> selected.single()
        selectedMerges.size == 1 && selected.all { point ->
            selectedMerges.single().let { point.x in it.left..it.right && point.y in it.top..it.bottom }
        } -> selectedMerges.single().let { ProjectTable.Point(it.left, it.top) }
        else -> null
    }
    val singleImage = singleSource?.let { point -> cells.firstOrNull { it.x == point.x && it.y == point.y } }
    val targetMerge = merges.firstOrNull { target.x in it.left..it.right && target.y in it.top..it.bottom }
    if (singleImage != null && targetMerge != null && targetMerge !in selectedMerges) {
        val overwritten = cells.filter { it.x == targetMerge.left && it.y == targetMerge.top }
        return TableMove(detached(), selected.toSet(), selectedMerges, emptySet(), 0, 0, overwritten,
            singleImage to targetMerge)
    }
    val originX = minOf(selected.minOf { it.x }, selectedMerges.minOfOrNull { it.left } ?: columns)
    val originY = minOf(selected.minOf { it.y }, selectedMerges.minOfOrNull { it.top } ?: rows)
    val lastX = maxOf(selected.maxOf { it.x }, selectedMerges.maxOfOrNull { it.right } ?: originX)
    val lastY = maxOf(selected.maxOf { it.y }, selectedMerges.maxOfOrNull { it.bottom } ?: originY)
    // 左・上の外側は選択範囲全体が元の表の外に収まるようにする。
    val dx = if (target.x == -1) -1 - lastX else target.x - originX
    val dy = if (target.y == -1) -1 - lastY else target.y - originY
    fun isSelected(x: Int, y: Int) = ProjectTable.Point(x, y) in selected ||
        selectedMerges.any { x in it.left..it.right && y in it.top..it.bottom }
    fun isDestination(x: Int, y: Int) = isSelected(x - dx, y - dy)
    if (inside) require(selected.all { it.x + dx in 0 until columns && it.y + dy in 0 until rows } &&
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
    return TableMove(detached(), selected.toSet(), selectedMerges.toList(), overwrittenMerges, dx, dy, overwritten).also {
        // 拡張後の最小矩形が寸法上限を超えないことを確認ダイアログ前に検証する。
        if (!inside) it.apply()
    }
}
