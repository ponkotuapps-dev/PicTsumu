package dev.ponkotuapps.picTsumu.common.model

import kotlin.math.floor
import kotlin.math.sqrt

/** プレビューの既定画素数上限。 */
const val DEFAULT_PREVIEW_MAX_PIXELS = 1_500_000L

/** Build a bounded preview from the same layout and output limits as final rendering. */
fun TableLayout.previewPlan(
    table: ProjectTable,
    outputPath: String,
    workDir: String,
    maxWidth: Int,
    maxHeight: Int,
    options: LayoutOptions = LayoutOptions(),
    maxPixels: Long = DEFAULT_PREVIEW_MAX_PIXELS,
    onImagePlaced: (ProjectTable.Point, Int) -> Unit = { _, _ -> },
): DrawRequest {
    require(maxWidth > 0 && maxHeight > 0 && maxPixels > 0)
    val widthLimit = maxWidth.coerceAtMost(MAX_DISPLAY_IMAGE_EDGE)
    val heightLimit = maxHeight.coerceAtMost(MAX_DISPLAY_IMAGE_EDGE)
    val pixelLimit = maxPixels.coerceAtMost(MAX_PREVIEW_PIXELS)
    // 保存形式の寸法上限は最終出力で検査する。縮小プレビューの論理寸法は形式に依存しない。
    val full =
        plan(
            table.copy(output = table.output.copy(format = ProjectTable.OutputFormat.PNG)),
            outputPath,
            workDir,
            options,
            onImagePlaced,
        )
    val width = full.commands.maxOf { requireNotNull(it.visibleBounds).right }
    val height = full.commands.maxOf { requireNotNull(it.visibleBounds).bottom }
    val (outputWidth, outputHeight) = requireNotNull(full.outputSize())
    val widthFactor = widthLimit.toDouble() / outputWidth
    val heightFactor = heightLimit.toDouble() / outputHeight
    val factor = minOf(
        1.0,
        widthFactor,
        heightFactor,
        sqrt(pixelLimit.toDouble() / (outputWidth.toDouble() * outputHeight))
    )
    // 辺の制限が最小倍率なら、その辺は正確な上限値とする（浮動小数点誤差による1px欠落を防ぐ）。
    // 他の辺は切り下げ、極細画像でも最低1pxを残して総画素数上限を守る。
    val targetWidth = (if (factor == widthFactor) widthLimit.toLong() else floor(outputWidth * factor).toLong())
        .coerceIn(1L, minOf(widthLimit.toLong(), pixelLimit))
    val targetHeight = (if (factor == heightFactor) heightLimit.toLong() else floor(outputHeight * factor).toLong())
        .coerceIn(1L, minOf(heightLimit.toLong(), pixelLimit / targetWidth))
    check(targetWidth * targetHeight <= pixelLimit)
    val scaleX = targetWidth.toFloat() / width
    val scaleY = targetHeight.toFloat() / height
    fun bounds(
        src: DrawBounds
    ) = DrawBounds(src.left * scaleX, src.top * scaleY, src.right * scaleX, src.bottom * scaleY)
    val commands = full.commands.map { command ->
        when (command) {
            is DrawCommand.Fill -> command.copy(bounds = bounds(command.bounds))
            is DrawCommand.Image -> command.copy(
                bounds = bounds(command.bounds),
                clipBounds = command.clipBounds?.let(::bounds),
            )
            is DrawCommand.Stroke -> command.copy(
                bounds = bounds(command.bounds),
                top = command.top * scaleY,
                bottom = command.bottom * scaleY,
                left = command.left * scaleX,
                right = command.right * scaleX
            )
            is DrawCommand.Text -> error("table text preview is not supported")
        }
    }
    return full.copy(
        commands = commands,
        format = ProjectTable.OutputFormat.WEBP,
        webpQuality = 90,
        pngCompressionLevel = null
    )
}
