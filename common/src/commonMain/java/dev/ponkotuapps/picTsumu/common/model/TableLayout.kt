package dev.ponkotuapps.picTsumu.common.model

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val MIN_ROUNDABLE_SIZE = 0.5

/** Source dimensions are after EXIF orientation; the renderer applies EXIF itself. */
data class LayoutSource(val filePath: String, val width: Long, val height: Long) {
    init {
        require(width > 0 && height > 0 && filePath.isNotEmpty())
    }
}

/** Minimum row and column dimensions in logical pixels for automatic sizing. */
data class LayoutOptions(val emptyRowHeight: Float = 0f, val emptyColumnWidth: Float = 0f) {
    init {
        require(emptyRowHeight.isFinite() && emptyRowHeight >= 0f)
        require(emptyColumnWidth.isFinite() && emptyColumnWidth >= 0f)
    }
}

/** Convert the current sparse table to positioned draw commands without touching pixels. */
object TableLayout {
    private data class Item(
        val cell: ProjectTable.Cell,
        val source: LayoutSource,
        val endX: Int,
        val endY: Int,
        val width: Float,
        val height: Float,
    )

    private data class Placement(
        val fill: DrawCommand.Fill,
        val image: DrawCommand.Image?,
        val factor: Float?,
    )

    private fun inputScale(width: Float, height: Float, ratio: Int, placements: List<Placement>): Float {
        val factors = placements.mapNotNull { it.factor }
        val center = 1f / (factors.maxOrNull() ?: 1f)
        val end = 1f / (factors.minOrNull() ?: 1f)
        val start = min(16f / min(width, height), center)
        return when {
            ratio == 0 -> start
            ratio == 10 -> center
            ratio == 20 -> end
            ratio < 10 -> start + (center - start) * (ratio / 10f)
            else -> center + (end - center) * ((ratio - 10) / 10f)
        }
    }

    private fun scale(
        width: Float,
        height: Float,
        limit: ProjectTable.SizeLimit,
        placements: List<Placement>,
    ): Float {
        if (limit.mode == ProjectTable.LimitMode.INPUT_IMAGE) {
            return inputScale(width, height, limit.inputRatio, placements)
        }
        val n = limit.value?.toFloat() ?: return 1f
        val reference = when (limit.mode) {
            ProjectTable.LimitMode.INPUT_IMAGE -> error("handled above")
            ProjectTable.LimitMode.LONG_WITHIN, ProjectTable.LimitMode.LONG_FIXED -> max(width, height)
            ProjectTable.LimitMode.SHORT_WITHIN, ProjectTable.LimitMode.SHORT_FIXED -> min(width, height)
            ProjectTable.LimitMode.AREA_WITHIN, ProjectTable.LimitMode.AREA_FIXED -> width * height
        }
        val factor = when (limit.mode) {
            ProjectTable.LimitMode.AREA_WITHIN, ProjectTable.LimitMode.AREA_FIXED -> sqrt(n / reference)
            else -> n / reference
        }
        require(factor.isFinite() && factor > 0f) { "invalid size limit scale" }
        return when (limit.mode) {
            ProjectTable.LimitMode.LONG_WITHIN, ProjectTable.LimitMode.SHORT_WITHIN,
            ProjectTable.LimitMode.AREA_WITHIN -> min(1f, factor)
            else -> factor
        }
    }

    private fun sourceSize(source: LayoutSource): Pair<Float, Float> {
        require(source.width <= Int.MAX_VALUE && source.height <= Int.MAX_VALUE) {
            "source dimensions exceed supported range"
        }
        return source.width.toFloat() to source.height.toFloat()
    }

    /** Determine final axis scales, including integer area and minimum-pixel constraints. */
    private fun outputScale(
        totalW: Float,
        totalH: Float,
        limit: ProjectTable.SizeLimit,
        placements: List<Placement>,
    ): Pair<Float, Float> {
        val factor = scale(totalW, totalH, limit, placements)
        require(factor.isFinite() && factor > 0f) { "invalid size limit scale" }
        var scaleX = factor
        var scaleY = factor
        if (limit.mode == ProjectTable.LimitMode.AREA_WITHIN) {
            val maxArea = requireNotNull(limit.value).toFloat()
            if (
                factor < 1.0 ||
                (totalW.roundToInt().toDouble() * totalH.roundToInt().toDouble() > maxArea.toDouble())
            ) {
                var targetW = max(1f, floor(totalW * factor))
                var targetH = max(1f, floor(totalH * factor))
                if (targetW * targetH > maxArea) {
                    if (targetW >= targetH) {
                        targetW = floor(maxArea / targetH)
                    } else {
                        targetH = floor(maxArea / targetW)
                    }
                }
                require(targetW >= 1 && targetH >= 1)
                scaleX = targetW / totalW
                scaleY = targetH / totalH
            }
        }
        // Each output dimension must round to at least one pixel. For very thin
        // images this can require independent scaling on the short axis.
        if (totalW * scaleX < MIN_ROUNDABLE_SIZE) scaleX = 1f / totalW
        if (totalH * scaleY < MIN_ROUNDABLE_SIZE) scaleY = 1f / totalH
        return scaleX to scaleY
    }

    /** ウェイト対象の自然寸法と従来の自動寸法を、固定値を適用する前に別々に求める。 */
    private fun axisDimensions(
        table: ProjectTable,
        items: List<Item>,
        options: LayoutOptions,
    ): Pair<FloatArray, FloatArray> {
        val p = table.output.imagePadding
        val paddingX = p.left.toDouble() + p.right
        val paddingY = p.top.toDouble() + p.bottom
        val columns = FloatArray(table.columns) { max(options.emptyColumnWidth, p.left.toFloat() + p.right) }
        val rows = FloatArray(table.rows) { max(options.emptyRowHeight, p.top.toFloat() + p.bottom) }
        val weightColumns = DoubleArray(table.columns)
        val weightRows = DoubleArray(table.rows)
        for (item in items) {
            val countX = item.endX - item.cell.x + 1
            val countY = item.endY - item.cell.y + 1
            // 自動／指定値以上は従来どおり、配分した画像寸法に余白を加える。
            val requiredWidth = item.width / countX + p.left + p.right
            val requiredHeight = item.height / countY + p.top + p.bottom
            // ウェイトは画像と余白を合わせてから配分し、該当するすべての軸に寄与させる。
            val weightWidth = (item.source.width + paddingX) / countX
            val weightHeight = (item.source.height + paddingY) / countY
            for (i in item.cell.x..item.endX) {
                columns[i] = max(columns[i], requiredWidth)
                weightColumns[i] = max(weightColumns[i], weightWidth)
            }
            for (i in item.cell.y..item.endY) {
                rows[i] = max(rows[i], requiredHeight)
                weightRows[i] = max(weightRows[i], weightHeight)
            }
        }
        includeEmptyWeightRequirements(table, items, weightColumns, weightRows)
        distributeWeights(columns, weightColumns, table.columnSizes)
        distributeWeights(rows, weightRows, table.rowSizes)
        return columns to rows
    }

    /** Distribute the sum of weighted tracks' natural dimensions, independent of output scaling. */
    private fun distributeWeights(
        sizes: FloatArray,
        requirements: DoubleArray,
        settings: Map<Int, ProjectTable.AxisSize>,
    ) {
        val default = ProjectTable.AxisSize.default
        val weighted = sizes.indices.filter { (settings[it] ?: default).mode.isWeight }
        for (i in sizes.indices) {
            val setting = settings[i] ?: default
            if (!setting.mode.isWeight) sizes[i] = setting.resolve(sizes[i])
        }
        if (weighted.isEmpty()) return

        val budget = weighted.sumOf { requirements[it] }
        val maxWeight = weighted.maxOf { (settings[it] ?: default).weight }
        // Normalization avoids overflowing even when all weights are very large.
        val totalWeight = weighted.sumOf { (settings[it] ?: default).weight / maxWeight }
        for (i in weighted) {
            val share = ((settings[i] ?: default).weight / maxWeight) / totalWeight
            sizes[i] = (budget * share).toFloat()
            require(sizes[i].isFinite() && (budget == 0.0 || sizes[i] > 0f)) {
                "weighted axis dimension cannot be represented"
            }
        }
    }

    /** 画像なしの論理セルを集計する。結合セルの内部参照は重複せず、全面走査も行わない。 */
    private fun includeEmptyWeightRequirements(
        table: ProjectTable,
        items: List<Item>,
        weightColumns: DoubleArray,
        weightRows: DoubleArray,
    ) {
        val p = table.output.imagePadding
        val paddingX = p.left.toDouble() + p.right
        val paddingY = p.top.toDouble() + p.bottom
        val coveredColumns = IntArray(table.columns)
        val coveredRows = IntArray(table.rows)
        for (item in items) {
            if (item.endX == item.cell.x && item.endY == item.cell.y) {
                coveredColumns[item.cell.x]++
                coveredRows[item.cell.y]++
            }
        }
        val anchors = items.mapTo(mutableSetOf()) { ProjectTable.Point(it.cell.x, it.cell.y) }
        for (merge in table.merges) {
            val countX = merge.right - merge.left + 1
            val countY = merge.bottom - merge.top + 1
            val empty = ProjectTable.Point(merge.left, merge.top) !in anchors
            for (i in merge.left..merge.right) {
                coveredColumns[i] += countY
                if (empty) weightColumns[i] = max(weightColumns[i], paddingX / countX)
            }
            for (i in merge.top..merge.bottom) {
                coveredRows[i] += countX
                if (empty) weightRows[i] = max(weightRows[i], paddingY / countY)
            }
        }
        for (i in weightColumns.indices) {
            if (coveredColumns[i] < table.rows) weightColumns[i] = max(weightColumns[i], paddingX)
        }
        for (i in weightRows.indices) {
            if (coveredRows[i] < table.columns) weightRows[i] = max(weightRows[i], paddingY)
        }
    }

    private fun bounds(left: Float, top: Float, width: Float, height: Float) =
        DrawBounds(left, top, left + width, top + height)

    private fun placement(
        item: Item,
        x: Float,
        y: Float,
        cellW: Float,
        cellH: Float,
        p: ProjectTable.Padding,
        retainedFactor: Float? = null,
    ): Placement {
        val fill = DrawCommand.Fill(
            bounds(x, y, cellW, cellH),
            item.cell.settings.backgroundArgb.toUInt(),
        )
        val innerW = cellW - p.left - p.right
        val innerH = cellH - p.top - p.bottom
        if (innerW <= 0f || innerH <= 0f) return Placement(fill, null, null)
        val settings = item.cell.settings
        val cover = max(innerW / item.width, innerH / item.height)
        val contain = min(innerW / item.width, innerH / item.height)
        val ratio = settings.scaleRatio / 10f
        val requestedFactor = cover * (1f - ratio) + contain * ratio
        val factor = retainedFactor ?: when {
            requestedFactor > 1f && !settings.allowUpscale -> 1f
            requestedFactor < 1f && !settings.allowDownscale -> 1f
            else -> requestedFactor
        }
        val imageW = item.width * factor
        val imageH = item.height * factor
        val innerX = x + p.left
        val innerY = y + p.top
        val imageX = innerX + (innerW - imageW) * settings.horizontalAlign / 10f
        val imageY = innerY + (innerH - imageH) * settings.verticalAlign / 10f
        val image = DrawCommand.Image(
            bounds(imageX, imageY, imageW, imageH),
            item.source.filePath,
            bounds(innerX, innerY, innerW, innerH),
        )
        return Placement(fill, image, factor)
    }

    private fun reduceWhitespace(
        table: ProjectTable,
        items: List<Item>,
        placements: List<Placement>,
        columns: FloatArray,
        rows: FloatArray,
        options: LayoutOptions,
    ) {
        val padding = table.output.imagePadding
        fun constraints(horizontal: Boolean) = items.zip(placements).map { (item, placement) ->
            val first = if (horizontal) item.cell.x else item.cell.y
            val last = if (horizontal) item.endX else item.endY
            val image = placement.image
            val slack = if (image == null) {
                0.0
            } else {
                val cellSize = if (horizontal) placement.fill.bounds.width else placement.fill.bounds.height
                val paddingSize = if (horizontal) {
                    padding.left.toDouble() + padding.right
                } else {
                    padding.top.toDouble() + padding.bottom
                }
                val sourceSize = if (horizontal) item.width else item.height
                val imageSize = sourceSize * requireNotNull(placement.factor)
                (cellSize - paddingSize - imageSize).coerceAtLeast(0.0)
            }
            WhitespaceConstraint(first, last, slack)
        }
        reduceTrackWhitespace(columns, table.columnSizes, options.emptyColumnWidth, constraints(true))
        reduceTrackWhitespace(rows, table.rowSizes, options.emptyRowHeight, constraints(false))
    }

    /** Build layout directly from persisted image paths and EXIF-corrected source dimensions.
     * [onImagePlaced] reports each rendered image's cell and draw-command index for preview hit testing.
     */
    fun plan(
        table: ProjectTable,
        outputPath: String,
        workDir: String,
        options: LayoutOptions = LayoutOptions(),
        onImagePlaced: (ProjectTable.Point, Int) -> Unit = { _, _ -> },
    ): DrawRequest {
        val sources = table.cells.associate { cell ->
            val size = requireNotNull(cell.sourceSize) { "missing image dimensions: ${cell.imageFile}" }
            cell.imageFile to LayoutSource(cell.imageFile, size.width, size.height)
        }
        return plan(table, sources, outputPath, workDir, options, onImagePlaced)
    }

    fun plan(
        table: ProjectTable,
        sources: Map<String, LayoutSource>,
        outputPath: String,
        workDir: String,
        options: LayoutOptions = LayoutOptions(),
        onImagePlaced: (ProjectTable.Point, Int) -> Unit = { _, _ -> },
    ): DrawRequest {
        table.validate()
        require(table.cells.isNotEmpty()) { "cannot plan output without images" }
        val items = table.cells.map { cell ->
            val setting = cell.settings
            require(
                setting.crop == null && setting.quarterTurns == 0 && !setting.flipHorizontal && !setting.flipVertical
            ) {
                "manual crop and image transforms are not supported by this draw contract"
            }
            val src = requireNotNull(sources[cell.imageFile]) { "missing source ${cell.imageFile}" }
            val (width, height) = sourceSize(src)
            val merge = table.merges.firstOrNull { it.left == cell.x && it.top == cell.y }
            Item(
                cell,
                src,
                merge?.right ?: cell.x,
                merge?.bottom ?: cell.y,
                width,
                height,
            )
        }.sortedWith(compareBy({ it.cell.y }, { it.cell.x }))
        val p = table.output.imagePadding
        val (columns, rows) = axisDimensions(table, items, options)
        fun positions(sizes: FloatArray, initial: Float, gap: Long): FloatArray {
            val positions = FloatArray(sizes.size)
            var pos = initial
            for (i in sizes.indices) {
                positions[i] = pos
                pos += sizes[i] + gap.toFloat()
            }
            return positions
        }

        val outer = table.output.outer
        val inner = table.output.innerFrame
        val left = outer.left.toFloat() + inner.left.toFloat()
        val top = outer.top.toFloat() + inner.top.toFloat()
        val verticalThickness = table.output.verticalDivider.effectiveThickness.toFloat()
        val horizontalThickness = table.output.horizontalDivider.effectiveThickness.toFloat()
        fun placeItems(
            xs: FloatArray,
            ys: FloatArray,
            baseline: List<Placement>? = null,
        ) = items.mapIndexed { i, item ->
            val x = xs[item.cell.x]
            val y = ys[item.cell.y]
            placement(
                item,
                x,
                y,
                xs[item.endX] + columns[item.endX] - x,
                ys[item.endY] + rows[item.endY] - y,
                p,
                baseline?.get(i)?.factor,
            )
        }
        var xs = positions(columns, left + verticalThickness, table.output.horizontalSpacing)
        var ys = positions(rows, top + horizontalThickness, table.output.verticalSpacing)
        var placements = placeItems(xs, ys)
        if (
            columns.indices.any { (table.columnSizes[it] ?: ProjectTable.AxisSize.default).reduceWhitespace } ||
            rows.indices.any { (table.rowSizes[it] ?: ProjectTable.AxisSize.default).reduceWhitespace }
        ) {
            reduceWhitespace(table, items, placements, columns, rows, options)
            xs = positions(columns, left + verticalThickness, table.output.horizontalSpacing)
            ys = positions(rows, top + horizontalThickness, table.output.verticalSpacing)
            placements = placeItems(xs, ys, placements)
        }
        val right = xs.last() + columns.last() + verticalThickness
        val bottom = ys.last() + rows.last() + horizontalThickness
        val totalW = right + inner.right.toFloat() + outer.right.toFloat()
        val totalH = bottom + inner.bottom.toFloat() + outer.bottom.toFloat()
        require(totalW.isFinite() && totalH.isFinite() && totalW > 0f && totalH > 0f) {
            "logical output dimensions cannot be represented"
        }
        val limit = table.output.sizeLimit
        val (scaleX, scaleY) = outputScale(totalW, totalH, limit, placements)
        val commands = mutableListOf<DrawCommand>()
        commands += DrawCommand.Fill(
            bounds(0f, 0f, totalW * scaleX, totalH * scaleY),
            table.output.backgroundArgb.toUInt(),
        )
        fun frame(bounds: DrawBounds, padding: ProjectTable.Padding, color: Long) = DrawCommand.Stroke(
            bounds,
            color.toUInt(),
            (padding.top * scaleY),
            (padding.bottom * scaleY),
            (padding.left * scaleX),
            (padding.right * scaleX),
        )
        commands += frame(bounds(0f, 0f, totalW * scaleX, totalH * scaleY), outer, table.output.outerFrameArgb)
        commands += frame(
            bounds(
                outer.left * scaleX, outer.top * scaleY,
                (totalW - outer.left - outer.right) * scaleX, (totalH - outer.top - outer.bottom) * scaleY
            ),
            inner, table.output.innerFrameArgb,
        )
        addTableDividers(
            commands,
            table,
            DividerAxis(xs, columns, scaleX, left, right),
            DividerAxis(ys, rows, scaleY, top, bottom),
        )
        fun scaled(b: DrawBounds) = DrawBounds(
            b.left * scaleX,
            b.top * scaleY,
            b.right * scaleX,
            b.bottom * scaleY,
        )
        for ((index, placement) in placements.withIndex()) {
            commands += placement.fill.copy(bounds = scaled(placement.fill.bounds))
            placement.image?.let { image ->
                val cell = items[index].cell
                onImagePlaced(ProjectTable.Point(cell.x, cell.y), commands.size)
                commands += image.copy(bounds = scaled(image.bounds), clipBounds = image.clipBounds?.let(::scaled))
            }
        }
        val result = DrawRequest(
            outputPath,
            workDir,
            commands,
            table.output.format,
            table.output.jpegQuality,
            table.output.webpQuality,
            table.output.pngCompressionLevel
        )
        val (outW, outH) = requireNotNull(result.outputSize())
        val expectedWidth = (totalW * scaleX).roundToInt()
        val expectedHeight = (totalH * scaleY).roundToInt()
        require(outW == expectedWidth && outH == expectedHeight) {
            "output dimensions cannot be represented accurately by draw coordinates"
        }
        val limitValue = limit.value
        when (limit.mode) {
            ProjectTable.LimitMode.INPUT_IMAGE, ProjectTable.LimitMode.AREA_FIXED -> Unit
            ProjectTable.LimitMode.LONG_WITHIN -> require(max(outW, outH).toLong() <= requireNotNull(limitValue)) {
                "rounded output exceeds long-edge limit"
            }
            ProjectTable.LimitMode.SHORT_WITHIN -> require(min(outW, outH).toLong() <= requireNotNull(limitValue)) {
                "rounded output exceeds short-edge limit"
            }
            ProjectTable.LimitMode.LONG_FIXED -> require(max(outW, outH).toLong() == requireNotNull(limitValue)) {
                "rounded output cannot satisfy fixed long edge"
            }
            ProjectTable.LimitMode.SHORT_FIXED -> require(min(outW, outH).toLong() == requireNotNull(limitValue)) {
                "rounded output cannot satisfy fixed short edge"
            }
            ProjectTable.LimitMode.AREA_WITHIN -> require(outW.toLong() * outH.toLong() <= requireNotNull(limitValue)) {
                "rounded output exceeds area limit"
            }
        }
        return result
    }
}
