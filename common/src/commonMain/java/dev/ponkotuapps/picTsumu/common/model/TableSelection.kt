package dev.ponkotuapps.picTsumu.common.model

/** 正規化前のセル矩形。単一セルや負座標を含むため、永続化する Merge とは区別する。 */
internal data class TableDestinationRegion(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun ProjectTable.Merge.destinationRegion() = TableDestinationRegion(left, top, right, bottom)

/** 結合セルを含む選択範囲。飛び地を維持し、結合セルは全体を選択済みとして扱う。 */
internal class TableSelection(
    selected: Set<ProjectTable.Point>,
    tableMerges: List<ProjectTable.Merge>,
) {
    private val points: Set<ProjectTable.Point> = selected.toSet()
    val merges: List<ProjectTable.Merge> = tableMerges.filter { merge ->
        points.any { it.x in merge.left..merge.right && it.y in merge.top..merge.bottom }
    }

    val left = minOf(points.minOf { it.x }, merges.minOfOrNull { it.left } ?: Int.MAX_VALUE)
    val top = minOf(points.minOf { it.y }, merges.minOfOrNull { it.top } ?: Int.MAX_VALUE)
    val right = maxOf(points.maxOf { it.x }, merges.maxOfOrNull { it.right } ?: Int.MIN_VALUE)
    val bottom = maxOf(points.maxOf { it.y }, merges.maxOfOrNull { it.bottom } ?: Int.MIN_VALUE)
    val width get() = right - left + 1
    val height get() = bottom - top + 1

    /** 単一論理セルだけを選択した場合はその代表座標を返す。 */
    val singleAnchor: ProjectTable.Point?
        get() = when {
            merges.isEmpty() -> points.singleOrNull()
            merges.size == 1 -> merges.single().let { merge ->
                if (points.all { it.x in merge.left..merge.right && it.y in merge.top..merge.bottom }) {
                    ProjectTable.Point(merge.left, merge.top)
                } else {
                    null
                }
            }

            else -> null
        }

    /** 論理セルごとの矩形（結合セルは一つの矩形）。 */
    fun regions(): List<TableDestinationRegion> = merges.map { it.destinationRegion() } + points.filter { point ->
        merges.none { point.x in it.left..it.right && point.y in it.top..it.bottom }
    }.map { TableDestinationRegion(it.x, it.y, it.x, it.y) }

    /** 明示的に選ばれた座標、または選択された結合セルの内部なら真。 */
    fun isSelected(x: Int, y: Int): Boolean = ProjectTable.Point(x, y) in points ||
        merges.any { x in it.left..it.right && y in it.top..it.bottom }
}
