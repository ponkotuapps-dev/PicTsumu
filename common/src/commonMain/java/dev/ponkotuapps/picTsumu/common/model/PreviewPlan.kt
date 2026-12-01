package dev.ponkotuapps.picTsumu.common.model

import kotlin.math.floor
import kotlin.math.sqrt

/** プレビューの既定画素数上限。 */
const val DEFAULT_PREVIEW_MAX_PIXELS = 4096L * 4096L

/** Build a bounded preview from the same layout and output limits as final rendering. */
fun TableLayout.previewPlan(
    table: ProjectTable,
    outputPath: String,
    workDir: String,
    maxWidth: Int,
    maxHeight: Int,
    options: LayoutOptions = LayoutOptions(),
    maxPixels: Long = DEFAULT_PREVIEW_MAX_PIXELS,
): DrawRequest {
    require(maxWidth in 1..16_383 && maxHeight in 1..16_383 && maxPixels > 0)
    // 保存形式の寸法上限は最終出力で検査する。縮小プレビューの論理寸法は形式に依存しない。
    val full = plan(table.copy(output = table.output.copy(format = ProjectTable.OutputFormat.PNG)), outputPath, workDir, options)
    val width = full.commands.maxOf { requireNotNull(it.bounds).right }
    val height = full.commands.maxOf { requireNotNull(it.bounds).bottom }
    val (outputWidth, outputHeight) = requireNotNull(full.outputSize())
    val factor = minOf(1.0, maxWidth.toDouble() / outputWidth, maxHeight.toDouble() / outputHeight,
        sqrt(maxPixels.toDouble() / (outputWidth.toDouble() * outputHeight)))
    // 整数画素に切り下げて上限を厳守する。極端に細長い画像でも最低1pxを残す。
    val targetWidth = floor(outputWidth * factor).toLong().coerceIn(1L, minOf(maxWidth.toLong(), maxPixels))
    val targetHeight = floor(outputHeight * factor).toLong().coerceIn(1L, minOf(maxHeight.toLong(), maxPixels))
    check(targetWidth * targetHeight <= maxPixels)
    val scaleX = targetWidth.toFloat() / width
    val scaleY = targetHeight.toFloat() / height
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
