package dev.ponkotuapps.picTsumu.common.model

/** 画像・結合範囲を含む最小矩形へ、座標と結合解除位置をまとめて正規化する。 */
internal fun ProjectTable.withNormalizedImages(
    images: List<ProjectTable.Cell>,
    regions: List<ProjectTable.Merge>,
): ProjectTable {
    require(images.isNotEmpty() && revision < Long.MAX_VALUE)
    val minX = minOf(images.minOf { it.x }, regions.minOfOrNull { it.left } ?: Int.MAX_VALUE)
    val minY = minOf(images.minOf { it.y }, regions.minOfOrNull { it.top } ?: Int.MAX_VALUE)
    val maxX = maxOf(images.maxOf { it.x }, regions.maxOfOrNull { it.right } ?: Int.MIN_VALUE)
    val maxY = maxOf(images.maxOf { it.y }, regions.maxOfOrNull { it.bottom } ?: Int.MIN_VALUE)
    return copy(
        revision = revision + 1,
        columns = maxX - minX + 1,
        rows = maxY - minY + 1,
        rowSizes = rowSizes.normalizedAxis(minY, maxY),
        columnSizes = columnSizes.normalizedAxis(minX, maxX),
        cells = images.map { it.copy(x = it.x - minX, y = it.y - minY) },
        merges = regions.map {
            it.copy(
                left = it.left - minX,
                right = it.right - minX,
                top = it.top - minY,
                bottom = it.bottom - minY,
                restore = it.restore?.let { p -> p.copy(x = p.x - minX, y = p.y - minY) }
            )
        },
    ).also { it.validate() }
}

/** 確認・取込み時に同じ配置を使用するための不変な計画。座標は拡張前の表に対する相対座標。 */
class TableDropPlacement internal constructor(
    val source: ProjectTable,
    val targets: List<ProjectTable.Point>,
    val overwrittenCount: Int,
    val mergesToUnmerge: List<ProjectTable.Merge>,
) {
    /** 準備済みの先頭画像だけを配置し、表の拡張と置換を一括確定する。 */
    fun apply(images: List<ProjectTable.Cell>): ProjectTable {
        require(images.size in 1..targets.size)
        val completedTargets = targets.take(images.size)
        val targetSet = completedTargets.toSet()
        // 全件完了時は確認済みの矩形全体を解除する。中断時は実際に配置したセルと
        // 交差する結合だけを解除し、未処理部分には触れない。
        val unmerging = if (images.size == targets.size) {
            mergesToUnmerge
        } else {
            mergesToUnmerge.filter { merge ->
                completedTargets.any { it.x in merge.left..merge.right && it.y in merge.top..merge.bottom }
            }
        }
        val originalCells = source.cellsAfterUnmerging(unmerging)
        val old = originalCells.associateBy { ProjectTable.Point(it.x, it.y) }
        val placed = completedTargets.zip(images).map { (point, image) ->
            image.copy(x = point.x, y = point.y, settings = old[point]?.settings ?: image.settings)
        }
        val remaining = originalCells.filterNot { ProjectTable.Point(it.x, it.y) in targetSet }
        val regions = source.merges.filterNot { it in unmerging }.map { merge ->
            val point = ProjectTable.Point(merge.left, merge.top)
            if (point in targetSet && merge.restore == null) merge.copy(restore = point) else merge
        }
        return source.withNormalizedImages(remaining + placed, regions)
    }
}

/** ドロップ位置から行優先の配置と結合解除を計画し、寸法・画像数を検証する。 */
fun ProjectTable.prepareDropPlacement(x: Int, y: Int, count: Int, wrapColumns: Int): TableDropPlacement {
    validate()
    require(count in 1..ProjectTable.MAX_IMAGE_COUNT && wrapColumns in 1..count && revision < Long.MAX_VALUE)
    val inside = x in 0 until columns && y in 0 until rows
    val beside = (x == -1 || x == columns) && y in 0 until rows ||
        (y == -1 || y == rows) && x in 0 until columns
    require(inside || beside)
    val height = (count + wrapColumns - 1) / wrapColumns
    val right = x + wrapColumns - 1
    val bottom = y + height - 1
    val unmerging = if (count > 1) {
        merges.filter {
            it.left <= right && it.right >= x && it.top <= bottom && it.bottom >= y
        }
    } else {
        emptyList()
    }
    val targets = if (count == 1) {
        val merge = merges.firstOrNull { x in it.left..it.right && y in it.top..it.bottom }
        listOf(merge?.let { ProjectTable.Point(it.left, it.top) } ?: ProjectTable.Point(x, y))
    } else {
        List(count) { ProjectTable.Point(x + it % wrapColumns, y + it / wrapColumns) }
    }
    val targetSet = targets.toSet()
    val replaced = cellsAfterUnmerging(unmerging).count { ProjectTable.Point(it.x, it.y) in targetSet }
    require(cells.size - replaced + count <= ProjectTable.MAX_IMAGE_COUNT) { "table image limit exceeded" }
    val plan = TableDropPlacement(detached(), targets, replaced, unmerging)
    // 仮データで最小矩形と構造を検証。実ファイルはまだ開かない。
    plan.apply(List(count) { ProjectTable.Cell(0, 0, "/drop-validation-$it") })
    return plan
}
