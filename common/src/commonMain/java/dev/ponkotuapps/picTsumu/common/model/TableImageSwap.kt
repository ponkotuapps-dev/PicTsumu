package dev.ponkotuapps.picTsumu.common.model

/** 交換対象を表変更前の論理セル同士の対応として保持する。 */
class TableSwap internal constructor(
    private val source: ProjectTable,
    internal val pairs: List<Pair<ProjectTable.Point, ProjectTable.Point>>,
    private val addedMerges: List<ProjectTable.Merge> = emptyList(),
) {
    /** 画像情報だけを同時に交換し、画像があるセル同士では描画設定を維持する。 */
    fun apply(): ProjectTable {
        val old = source.cells.associateBy { ProjectTable.Point(it.x, it.y) }
        val exchange = buildMap<ProjectTable.Point, ProjectTable.Point> {
            for ((a, b) in pairs) {
                put(a, b)
                put(b, a)
            }
        }
        val images = source.cells.mapNotNull { cell ->
            val counterpart = exchange[ProjectTable.Point(cell.x, cell.y)]
            if (counterpart == null) {
                cell
            } else {
                old[counterpart]?.let { incoming ->
                    cell.copy(
                        imageFile = incoming.imageFile,
                        sourceSize = incoming.sourceSize,
                        warnings = incoming.warnings.toList(),
                    )
                }
            }
        } + exchange.mapNotNull { (point, counterpart) ->
            // 空セルに固有の描画設定はないため、画像と一緒に設定も引き継ぐ。
            if (point in old) null else old[counterpart]?.copy(x = point.x, y = point.y)
        }
        val occupied = images.mapTo(mutableSetOf()) { ProjectTable.Point(it.x, it.y) }
        val regions = (source.merges + addedMerges).map { merge ->
            val point = ProjectTable.Point(merge.left, merge.top)
            if (point !in exchange) {
                merge
            } else {
                merge.copy(restore = if (point in occupied) merge.restore ?: point else null)
            }
        }
        return source.withNormalizedImages(images, regions)
    }
}

/** 候補セルを繰り返し検査する際、結合セルの索引と元範囲を再利用する。 */
internal class TableSwapSelection(
    private val source: ProjectTable,
    selected: Set<ProjectTable.Point>,
) {
    private val mergeIndex = IntArray(source.columns * source.rows) { -1 }
    private val validTargets = ByteArray((source.columns + 2) * (source.rows + 2))
    private val imagePoints = source.cells.mapTo(mutableSetOf()) { ProjectTable.Point(it.x, it.y) }
    private val representatives = mutableSetOf<ProjectTable.Point>()
    private val left: Int
    private val top: Int
    private val width: Int
    private val height: Int
    private val hasImages: Boolean

    private fun isInside(point: ProjectTable.Point) = point.x in 0 until source.columns &&
        point.y in 0 until source.rows

    private fun mergeAt(point: ProjectTable.Point): ProjectTable.Merge? =
        if (isInside(point)) source.merges.getOrNull(mergeIndex[point.y * source.columns + point.x]) else null

    private fun representative(point: ProjectTable.Point): ProjectTable.Point =
        mergeAt(point)?.let { ProjectTable.Point(it.left, it.top) } ?: point

    /** 選択元の論理セル代表かどうか。 */
    fun containsSource(point: ProjectTable.Point) = point in representatives

    /** 目的地に対応する範囲の左上。単一論理セルは結合の代表位置に対応する。 */
    private fun targetOrigin(target: ProjectTable.Point): ProjectTable.Point =
        if (representatives.size == 1) {
            representative(target)
        } else {
            ProjectTable.Point(destinationStart(target.x, width), destinationStart(target.y, height))
        }

    /** 対応する既存結合を検査する。完全に表外の新領域だけには同形の結合を追加できる。 */
    private fun visitPairs(
        target: ProjectTable.Point,
        visit: (ProjectTable.Point, ProjectTable.Point, ProjectTable.Merge?) -> Unit,
    ): Boolean {
        if (!source.isDestinationAnchor(target)) return false
        val origin = targetOrigin(target)
        if (representatives.size == 1) {
            val a = representatives.single()
            val valid = a != origin && (hasImages || origin in imagePoints)
            if (valid) visit(a, origin, null)
            return valid
        }
        val dx = origin.x - left
        val dy = origin.y - top
        var anyImage = hasImages
        val allValid = representatives.all { a ->
            val b = ProjectTable.Point(a.x + dx, a.y + dy)
            if (b in representatives) return@all false
            val fromMerge = mergeAt(a)
            val toMerge = mergeAt(b)
            var addedMerge: ProjectTable.Merge? = null
            if (fromMerge == null) {
                if (toMerge != null) return@all false
            } else {
                val right = b.x + fromMerge.right - fromMerge.left
                val bottom = b.y + fromMerge.bottom - fromMerge.top
                if (right < 0 || b.x >= source.columns || bottom < 0 || b.y >= source.rows) {
                    // 既存セルの形状は変更しない。新しく拡張した部分だけ同形にする。
                    addedMerge = ProjectTable.Merge(b.x, b.y, right, bottom, null)
                } else if (toMerge == null || toMerge.left != b.x || toMerge.top != b.y ||
                    toMerge.right != right || toMerge.bottom != bottom
                ) {
                    return@all false
                }
            }
            anyImage = anyImage || b in imagePoints
            visit(a, b, addedMerge)
            true
        }
        return allValid && anyImage
    }

    /** 表外を含む候補もキャッシュし、寸法上限の可能性がある場合だけ確定結果を検証する。 */
    fun isTargetAllowed(target: ProjectTable.Point): Boolean {
        if (!source.isDestinationAnchor(target)) return false
        val index = (target.y + 1) * (source.columns + 2) + target.x + 1
        if (validTargets[index] == 0.toByte()) {
            val origin = targetOrigin(target)
            val targetWidth = if (representatives.size == 1) 1 else width
            val targetHeight = if (representatives.size == 1) 1 else height
            val maxWidth = maxOf(source.columns, origin.x + targetWidth) - minOf(0, origin.x)
            val maxHeight = maxOf(source.rows, origin.y + targetHeight) - minOf(0, origin.y)
            val valid = if (maxWidth > ProjectTable.MAX_GRID_EDGE || maxHeight > ProjectTable.MAX_GRID_EDGE) {
                // 空になった外周は正規化で縮む可能性があるので、元の表との外接矩形だけで拒否しない。
                runCatching { buildPlan(target).apply() }.isSuccess
            } else {
                visitPairs(target) { _, _, _ -> }
            }
            validTargets[index] = if (valid) 2 else 1
        }
        return validTargets[index] == 2.toByte()
    }

    /** 候補のプレビューに論理セルが含まれるか。全対象座標の複製は不要。 */
    fun containsTarget(target: ProjectTable.Point, point: ProjectTable.Point): Boolean {
        if (!isTargetAllowed(target)) return false
        val origin = targetOrigin(target)
        if (representatives.size == 1) return origin == point
        return ProjectTable.Point(point.x - origin.x + left, point.y - origin.y + top) in representatives
    }

    private fun buildPlan(target: ProjectTable.Point): TableSwap {
        val pairs = mutableListOf<Pair<ProjectTable.Point, ProjectTable.Point>>()
        val addedMerges = mutableListOf<ProjectTable.Merge>()
        require(
            visitPairs(target) { a, b, newMerge ->
                if (a in imagePoints || b in imagePoints) pairs.add(a to b)
                newMerge?.let(addedMerges::add)
            }
        ) { "invalid exchange destination" }
        return TableSwap(source.detached(), pairs, addedMerges)
    }

    /** 現在のスナップショットに対する交換計画を生成する。 */
    fun plan(target: ProjectTable.Point): TableSwap {
        require(isTargetAllowed(target)) { "invalid exchange destination" }
        return buildPlan(target)
    }

    init {
        require(selected.isNotEmpty() && selected.all(::isInside))
        for ((index, merge) in source.merges.withIndex()) {
            for (y in merge.top..merge.bottom) for (x in merge.left..merge.right) {
                mergeIndex[y * source.columns + x] = index
            }
        }
        selected.mapTo(representatives, ::representative)
        left = representatives.minOf { it.x }
        top = representatives.minOf { it.y }
        width = representatives.maxOf { mergeAt(it)?.right ?: it.x } - left + 1
        height = representatives.maxOf { mergeAt(it)?.bottom ?: it.y } - top + 1
        hasImages = representatives.any { it in imagePoints }
    }
}

/** 表の整合性を検査して交換元の論理セル集合を作る。 */
internal fun ProjectTable.prepareSwapSelection(selected: Set<ProjectTable.Point>): TableSwapSelection {
    validate()
    require(revision < Long.MAX_VALUE)
    return TableSwapSelection(this, selected)
}

/** 同形の範囲交換を計画する。単一論理セルでは異なる結合形状との交換も可能。 */
fun ProjectTable.prepareSwap(selected: Set<ProjectTable.Point>, target: ProjectTable.Point): TableSwap =
    prepareSwapSelection(selected).plan(target)

/** 既存の単一画像交換も同じ交換計画を利用する。 */
fun ProjectTable.swapImages(first: ProjectTable.Point, second: ProjectTable.Point): ProjectTable =
    prepareSwap(setOf(first), second).apply()
