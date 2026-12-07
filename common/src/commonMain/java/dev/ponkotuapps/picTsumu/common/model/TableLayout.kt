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

/** Minimum row and column dimensions in logical pixels. */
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

    private fun scale(width: Float, height: Float, limit: ProjectTable.SizeLimit): Float {
        val n = limit.value?.toFloat() ?: return 1f
        val reference = when (limit.mode) {
            ProjectTable.LimitMode.NONE -> return 1f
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
    private fun outputScale(totalW: Float, totalH: Float, limit: ProjectTable.SizeLimit): Pair<Float, Float> {
        val factor = scale(totalW, totalH, limit)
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

    private fun bounds(left: Float, top: Float, width: Float, height: Float) =
        DrawBounds(left, top, left + width, top + height)

    /** Build layout directly from persisted image paths and EXIF-corrected source dimensions. */
    fun plan(
        table: ProjectTable,
        outputPath: String,
        workDir: String,
        options: LayoutOptions = LayoutOptions()
    ): DrawRequest {
        val sources = table.cells.associate { cell ->
            val size = requireNotNull(cell.sourceSize) { "missing image dimensions: ${cell.imageFile}" }
            cell.imageFile to LayoutSource(cell.imageFile, size.width, size.height)
        }
        return plan(table, sources, outputPath, workDir, options)
    }

    fun plan(
        table: ProjectTable,
        sources: Map<String, LayoutSource>,
        outputPath: String,
        workDir: String,
        options: LayoutOptions = LayoutOptions(),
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
        val columns = FloatArray(table.columns) { max(options.emptyColumnWidth, p.left.toFloat() + p.right) }
        val rows = FloatArray(table.rows) { max(options.emptyRowHeight, p.top.toFloat() + p.bottom) }
        for (item in items) {
            val countX = item.endX - item.cell.x + 1
            val countY = item.endY - item.cell.y + 1
            val requiredWidth = item.width / countX + p.left + p.right
            val requiredHeight = item.height / countY + p.top + p.bottom
            for (i in item.cell.x..item.endX) columns[i] = max(columns[i], requiredWidth)
            for (i in item.cell.y..item.endY) rows[i] = max(rows[i], requiredHeight)
        }
        for (i in columns.indices) columns[i] = table.columnSizes[i]?.resolve(columns[i]) ?: columns[i]
        for (i in rows.indices) rows[i] = table.rowSizes[i]?.resolve(rows[i]) ?: rows[i]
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
        val xs = positions(columns, outer.left.toFloat() + inner.left.toFloat(), table.output.horizontalGap)
        val ys = positions(rows, outer.top.toFloat() + inner.top.toFloat(), table.output.verticalGap)
        val totalW = (xs.last() + columns.last() + inner.right.toFloat() + outer.right.toFloat())
        val totalH = (ys.last() + rows.last() + inner.bottom.toFloat() + outer.bottom.toFloat())
        val limit = table.output.sizeLimit
        val (scaleX, scaleY) = outputScale(totalW, totalH, limit)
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
        for (item in items) {
            val x = xs[item.cell.x]
            val y = ys[item.cell.y]
            val cellW = xs[item.endX] + columns[item.endX] - x
            val cellH = ys[item.endY] + rows[item.endY] - y
            commands += DrawCommand.Fill(
                bounds(x * scaleX, y * scaleY, cellW * scaleX, cellH * scaleY),
                item.cell.settings.backgroundArgb.toUInt(),
            )
            val innerW = cellW - p.left - p.right
            val innerH = cellH - p.top - p.bottom
            if (innerW <= 0f || innerH <= 0f) continue
            val settings = item.cell.settings
            val cover = max(innerW / item.width, innerH / item.height)
            val contain = min(innerW / item.width, innerH / item.height)
            val ratio = settings.scaleRatio / 10f
            val requestedFactor = cover * (1f - ratio) + contain * ratio
            val factor = when {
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
            commands += DrawCommand.Image(
                bounds(imageX * scaleX, imageY * scaleY, imageW * scaleX, imageH * scaleY),
                item.source.filePath,
                bounds(innerX * scaleX, innerY * scaleY, innerW * scaleX, innerH * scaleY),
            )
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
            ProjectTable.LimitMode.NONE, ProjectTable.LimitMode.AREA_FIXED -> Unit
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
