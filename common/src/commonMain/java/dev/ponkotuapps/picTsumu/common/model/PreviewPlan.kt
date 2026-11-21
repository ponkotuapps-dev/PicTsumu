package dev.ponkotuapps.picTsumu.common.model

import kotlin.math.max
import kotlin.math.min

/** Build a bounded preview from the same layout and output limits as final rendering. */
fun TableLayout.previewPlan(
    table: ProjectTable,
    outputPath: String,
    workDir: String,
    maxWidth: Int,
    maxHeight: Int,
    options: LayoutOptions = LayoutOptions(),
): DrawRequest {
    require(maxWidth in 1..16_383 && maxHeight in 1..16_383)
    val full = plan(table, outputPath, workDir, options)
    val width = full.commands.maxOf { requireNotNull(it.bounds).right }
    val height = full.commands.maxOf { requireNotNull(it.bounds).bottom }
    val factor = min(1f, min(maxWidth / width, maxHeight / height))
    val scaleX = max(factor, 1f / width)
    val scaleY = max(factor, 1f / height)
    fun bounds(src: DrawBounds) = DrawBounds(src.left * scaleX, src.top * scaleY, src.right * scaleX, src.bottom * scaleY)
    val commands = full.commands.map { command ->
        when (command) {
            is DrawCommand.Fill -> command.copy(bounds = bounds(command.bounds))
            is DrawCommand.Image -> command.copy(bounds = bounds(command.bounds))
            is DrawCommand.Stroke -> command.copy(bounds = bounds(command.bounds), top = command.top * scaleY,
                bottom = command.bottom * scaleY, left = command.left * scaleX, right = command.right * scaleX)
            is DrawCommand.Text -> error("table text preview is not supported")
        }
    }
    return full.copy(commands = commands, format = ProjectTable.OutputFormat.WEBP, webpQuality = 90, pngCompressionLevel = null)
}
