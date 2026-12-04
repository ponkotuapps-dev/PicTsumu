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
    private val singleImageMove: Pair<ProjectTable.Cell, ProjectTable.Point>? = null,
) {
    private fun isSelected(x: Int, y: Int): Boolean = ProjectTable.Point(x, y) in selected ||
        selectedMerges.any { x in it.left..it.right && y in it.top..it.bottom }

    /** Apply atomically to the snapshot. The caller must obtain confirmation when needed. */
    fun apply(): ProjectTable {
        singleImageMove?.let { (image, target) ->
            val moved = source.cells.mapNotNull { cell ->
                when {
                    cell.x == image.x && cell.y == image.y -> cell.copy(x = target.x, y = target.y)
                    cell.x == target.x && cell.y == target.y -> null
                    else -> cell
                }
            }
            // 単一画像では結合範囲を動かさず、移動元の結合は空のまま維持する。
            val updatedMerges = source.merges.map { merge ->
                when {
                    merge.left == target.x && merge.top == target.y -> merge.copy(restore = merge.restore ?: target)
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

/** 表内の座標と四辺の隣接座標を目的地として許可する。角の表外座標はUIにない。 */
internal fun ProjectTable.isDestinationAnchor(target: ProjectTable.Point): Boolean =
    (target.x in 0 until columns && target.y in -1..rows) ||
        (target.y in 0 until rows && target.x in -1..columns)

/** 上・左の外周は選択矩形全体をその方向の表外に接するよう配置する。 */
internal fun destinationStart(coordinate: Int, extent: Int): Int =
    if (coordinate == -1) -extent else coordinate

/** Prepare a move of selected cells relative to their bounding box's top-left corner.
 * A selected part of a merge selects the entire merge. Range moves must fully cover destination merges.
 * A single occupied logical cell moves only its image to the destination representative, preserving both merge shapes.
 * A target on an adjacent edge places the selection outside the original table on that axis.
 */
fun ProjectTable.prepareMove(selected: Set<ProjectTable.Point>, target: ProjectTable.Point): TableMove {
    validate()
    require(revision < Long.MAX_VALUE && selected.isNotEmpty())
    require(selected.all { it.x in 0 until columns && it.y in 0 until rows })
    val inside = target.x in 0 until columns && target.y in 0 until rows
    require(isDestinationAnchor(target)) { "invalid move destination" }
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
    if (singleImage != null) {
        val destination = targetMerge?.let { ProjectTable.Point(it.left, it.top) } ?: target
        val overwritten = cells.filter { it.x == destination.x && it.y == destination.y && it != singleImage }
        return TableMove(detached(), selected.toSet(), selectedMerges, emptySet(), 0, 0, overwritten,
            singleImage to destination).also { if (!inside) it.apply() }
    }
    val originX = minOf(selected.minOf { it.x }, selectedMerges.minOfOrNull { it.left } ?: columns)
    val originY = minOf(selected.minOf { it.y }, selectedMerges.minOfOrNull { it.top } ?: rows)
    val lastX = maxOf(selected.maxOf { it.x }, selectedMerges.maxOfOrNull { it.right } ?: originX)
    val lastY = maxOf(selected.maxOf { it.y }, selectedMerges.maxOfOrNull { it.bottom } ?: originY)
    // 左・上の外側は選択範囲全体が元の表の外に収まるようにする。
    val dx = destinationStart(target.x, lastX - originX + 1) - originX
    val dy = destinationStart(target.y, lastY - originY + 1) - originY
    fun isSelected(x: Int, y: Int) = ProjectTable.Point(x, y) in selected ||
        selectedMerges.any { x in it.left..it.right && y in it.top..it.bottom }
    fun isDestination(x: Int, y: Int) = isSelected(x - dx, y - dy)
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
        if (!inside || lastX + dx >= columns || lastY + dy >= rows) it.apply()
    }
}
