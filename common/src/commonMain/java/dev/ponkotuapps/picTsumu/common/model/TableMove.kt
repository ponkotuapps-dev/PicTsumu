package dev.ponkotuapps.picTsumu.common.model

/** A prepared move uses original coordinates and can be inspected before it is applied. */
class TableMove internal constructor(
    private val source: ProjectTable,
    private val selection: TableSelection,
    private val overwrittenMerges: Set<ProjectTable.Merge>,
    private val dx: Int,
    private val dy: Int,
    val overwrittenImages: List<ProjectTable.Cell>,
    private val singleImageMove: Pair<ProjectTable.Cell, ProjectTable.Point>? = null,
) {
    /** 正規化前の目的地をプレビューする。 */
    internal fun destinationRegions(): List<TableDestinationRegion> = singleImageMove?.second?.let { target ->
        listOf(
            source.merges.firstOrNull { it.left == target.x && it.top == target.y }?.destinationRegion()
                ?: TableDestinationRegion(target.x, target.y, target.x, target.y),
        )
    } ?: selection.regions().map {
        TableDestinationRegion(it.left + dx, it.top + dy, it.right + dx, it.bottom + dy)
    }

    /** Apply atomically to the snapshot. The caller must obtain confirmation when needed. */
    fun apply(): ProjectTable {
        val single = singleImageMove
        return if (single != null) moveSingle(single.first, single.second) else moveGroup()
    }

    private fun moveSingle(image: ProjectTable.Cell, target: ProjectTable.Point): ProjectTable {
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

    private fun moveGroup(): ProjectTable {
        val moved = source.cells.mapNotNull { cell ->
            when {
                selection.isSelected(cell.x, cell.y) -> cell.copy(x = cell.x + dx, y = cell.y + dy)
                selection.isSelected(cell.x - dx, cell.y - dy) -> null
                else -> cell
            }
        }
        if (moved.isEmpty()) {
            return source.copy(
                revision = source.revision + 1,
                columns = 1,
                rows = 1,
                cells = emptyList(),
                merges = emptyList(),
                rowSizes = emptyMap(),
                columnSizes = emptyMap(),
            ).also { it.validate() }
        }
        val updatedMerges = source.merges.mapNotNull { merge ->
            when (merge) {
                in selection.merges -> merge.copy(
                    left = merge.left + dx,
                    right = merge.right + dx,
                    top = merge.top + dy,
                    bottom = merge.bottom + dy,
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
            columns = axisExtent(minX, maxX),
            rows = axisExtent(minY, maxY),
            rowSizes = source.rowSizes.normalizedAxis(minY, maxY),
            columnSizes = source.columnSizes.normalizedAxis(minX, maxX),
            cells = moved.map { it.copy(x = it.x - minX, y = it.y - minY) },
            merges = updatedMerges.map { merge ->
                merge.copy(
                    left = merge.left - minX,
                    right = merge.right - minX,
                    top = merge.top - minY,
                    bottom = merge.bottom - minY,
                    restore = merge.restore?.let { it.copy(x = it.x - minX, y = it.y - minY) },
                )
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

/** 同じ移動元について候補を繰り返し検査する際、選択範囲と検査結果を再利用する。 */
internal class TableMoveSelection(
    private val source: ProjectTable,
    selected: Set<ProjectTable.Point>,
) {
    private val selection = TableSelection(selected, source.merges)
    private val selectedRegions = selection.regions()
    private val otherMerges = selection.merges.toSet().let { selectedMerges ->
        source.merges.filterNot { it in selectedMerges }
    }
    private val validTargets = mutableMapOf<ProjectTable.Point, Boolean>()
    private val singleImage = selection.singleAnchor?.let { point ->
        source.cells.firstOrNull { it.x == point.x && it.y == point.y }
    }

    private fun inside(target: ProjectTable.Point) =
        target.x in 0 until source.columns && target.y in 0 until source.rows

    private fun targetOrigin(target: ProjectTable.Point): ProjectTable.Point =
        if (singleImage != null) {
            source.merges.firstOrNull { target.x in it.left..it.right && target.y in it.top..it.bottom }
                ?.let { ProjectTable.Point(it.left, it.top) } ?: target
        } else {
            ProjectTable.Point(
                destinationStart(target.x, selection.width),
                destinationStart(target.y, selection.height),
            )
        }

    /** 移動元以外の結合を一部分だけ上書きする候補を検出する。 */
    private fun visitOverwrittenMerges(dx: Int, dy: Int, visit: (ProjectTable.Merge) -> Unit): Boolean {
        for (merge in otherMerges) {
            if (merge.right < selection.left + dx || merge.left > selection.right + dx ||
                merge.bottom < selection.top + dy || merge.top > selection.bottom + dy
            ) {
                continue
            }
            val covered = selectedRegions.sumOf { region ->
                val width = minOf(merge.right.toLong(), region.right.toLong() + dx) -
                    maxOf(merge.left.toLong(), region.left.toLong() + dx) + 1
                val height = minOf(merge.bottom.toLong(), region.bottom.toLong() + dy) -
                    maxOf(merge.top.toLong(), region.top.toLong() + dy) + 1
                width.coerceAtLeast(0) * height.coerceAtLeast(0)
            }
            val size = (merge.right.toLong() - merge.left + 1) * (merge.bottom.toLong() - merge.top + 1)
            if (covered != 0L && covered != size) return false
            if (covered == size) visit(merge)
        }
        return true
    }

    /** 表外の候補も疎にキャッシュする。 */
    fun isTargetAllowed(target: ProjectTable.Point): Boolean {
        if (!source.isDestinationAnchor(target)) return false
        return validTargets.getOrPut(target) {
            val origin = targetOrigin(target)
            val width = if (singleImage != null) 1 else selection.width
            val height = if (singleImage != null) 1 else selection.height
            val fits = origin.x.toLong() + width - 1 <= Int.MAX_VALUE &&
                origin.y.toLong() + height - 1 <= Int.MAX_VALUE
            val maxWidth = maxOf(source.columns.toLong(), origin.x.toLong() + width) - minOf(0, origin.x)
            val maxHeight = maxOf(source.rows.toLong(), origin.y.toLong() + height) - minOf(0, origin.y)
            when {
                !fits -> false
                maxWidth > Int.MAX_VALUE || maxHeight > Int.MAX_VALUE -> runCatching { plan(target).apply() }.isSuccess
                else ->
                    singleImage != null ||
                        visitOverwrittenMerges(origin.x - selection.left, origin.y - selection.top) {}
            }
        }
    }

    /** 単一画像は結合の形状を維持し、範囲移動では選択範囲をそのまま移す。 */
    fun plan(target: ProjectTable.Point): TableMove {
        require(source.isDestinationAnchor(target)) { "invalid move destination" }
        val origin = targetOrigin(target)
        val width = if (singleImage != null) 1 else selection.width
        val height = if (singleImage != null) 1 else selection.height
        require(origin.x.toLong() + width - 1 <= Int.MAX_VALUE && origin.y.toLong() + height - 1 <= Int.MAX_VALUE)
        val image = singleImage
        if (image != null) {
            val overwritten = source.cells.filter { it.x == origin.x && it.y == origin.y && it != image }
            return TableMove(
                source.detached(),
                selection,
                emptySet(),
                0,
                0,
                overwritten,
                image to origin,
            ).also { if (!inside(target)) it.apply() }
        }
        val dx = origin.x - selection.left
        val dy = origin.y - selection.top
        val overwrittenMerges = mutableSetOf<ProjectTable.Merge>()
        require(visitOverwrittenMerges(dx, dy, overwrittenMerges::add)) { "move partially overwrites merged cells" }
        val overwritten = source.cells.filter {
            selection.isSelected(it.x - dx, it.y - dy) && !selection.isSelected(it.x, it.y)
        }
        return TableMove(
            source.detached(),
            selection,
            overwrittenMerges,
            dx,
            dy,
            overwritten,
        ).also {
            if (!inside(target) || selection.right + dx >= source.columns || selection.bottom + dy >= source.rows) {
                it.apply()
            }
        }
    }
}

/** 表の整合性を検査し、移動元に対する候補検査を用意する。 */
internal fun ProjectTable.prepareMoveSelection(selected: Set<ProjectTable.Point>): TableMoveSelection {
    validate()
    require(revision < Long.MAX_VALUE && selected.isNotEmpty())
    require(selected.all { it.x in 0 until columns && it.y in 0 until rows })
    return TableMoveSelection(this, selected)
}

/** Prepare a move relative to the selection's bounding box, preserving the single-image merge semantics. */
fun ProjectTable.prepareMove(
    selected: Set<ProjectTable.Point>,
    target: ProjectTable.Point,
): TableMove = prepareMoveSelection(selected).plan(target)
