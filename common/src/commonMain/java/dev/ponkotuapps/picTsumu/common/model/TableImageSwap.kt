package dev.ponkotuapps.picTsumu.common.model

/** 交換対象を表変更前の論理セル同士の対応として保持する。 */
class TableSwap internal constructor(
    private val source: ProjectTable,
    internal val pairs: List<Pair<ProjectTable.Point, ProjectTable.Point>>,
    private val addedMerges: List<ProjectTable.Merge> = emptyList(),
) {
    /** 画像と描画設定を同時に交換する。 */
    fun apply(): ProjectTable {
        val old = source.cells.associateBy { ProjectTable.Point(it.x, it.y) }
        val exchange = buildMap {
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
                        settings = incoming.settings,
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
class TableSwapSelection internal constructor(
    private val source: ProjectTable,
    selected: Set<ProjectTable.Point>,
) {
    private val validTargets = mutableMapOf<ProjectTable.Point, Boolean>()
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
        source.merges.firstOrNull { point.x in it.left..it.right && point.y in it.top..it.bottom }

    private fun representative(point: ProjectTable.Point): ProjectTable.Point =
        mergeAt(point)?.let { ProjectTable.Point(it.left, it.top) } ?: point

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

    /** 表外を含む候補も疎にキャッシュする。 */
    fun isTargetAllowed(target: ProjectTable.Point): Boolean {
        if (!source.isDestinationAnchor(target)) return false
        return validTargets.getOrPut(target) {
            val origin = targetOrigin(target)
            val targetWidth = if (representatives.size == 1) 1 else width
            val targetHeight = if (representatives.size == 1) 1 else height
            val fits = origin.x.toLong() + targetWidth - 1 <= Int.MAX_VALUE &&
                origin.y.toLong() + targetHeight - 1 <= Int.MAX_VALUE
            val maxWidth = maxOf(source.columns.toLong(), origin.x.toLong() + targetWidth) - minOf(0, origin.x)
            val maxHeight = maxOf(source.rows.toLong(), origin.y.toLong() + targetHeight) - minOf(0, origin.y)
            when {
                !fits -> false
                maxWidth > Int.MAX_VALUE || maxHeight > Int.MAX_VALUE ->
                    runCatching { buildPlan(target).apply() }.isSuccess
                else -> visitPairs(target) { _, _, _ -> }
            }
        }
    }

    /** 交換先の実際の論理セル矩形。空セル・新規結合も含める。 */
    fun destinationRegions(target: ProjectTable.Point): List<TableDestinationRegion> = buildList {
        require(isTargetAllowed(target))
        visitPairs(target) { _, b, added ->
            add((added ?: mergeAt(b))?.destinationRegion() ?: TableDestinationRegion(b.x, b.y, b.x, b.y))
        }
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
        selected.mapTo(representatives, ::representative)
        left = representatives.minOf { it.x }
        top = representatives.minOf { it.y }
        width = representatives.maxOf { mergeAt(it)?.right ?: it.x } - left + 1
        height = representatives.maxOf { mergeAt(it)?.bottom ?: it.y } - top + 1
        hasImages = representatives.any { it in imagePoints }
    }
}

/** 表の整合性を検査して交換元の論理セル集合を作る。 */
fun ProjectTable.prepareSwapSelection(selected: Set<ProjectTable.Point>): TableSwapSelection {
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
