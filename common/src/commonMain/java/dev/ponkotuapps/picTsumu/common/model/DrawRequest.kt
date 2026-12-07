package dev.ponkotuapps.picTsumu.common.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** 要求 JSON の最大バイト数。 */
const val MAX_RENDER_REQUEST_BYTES = 1024 * 1024

/** Renderer exit status for a cancelled request. */
const val RENDERER_CANCELLED = 4

private const val MAX_TEXT_CODE_UNITS = 20_000
private const val MAX_TEXT_CODE_POINTS = 10_000
private const val MIN_FONT_SIZE = 1f / 64f
private const val MAX_FONT_SIZE = 4096f
private const val MAX_ROUNDED_WIDTH = 1_048_576.5
private const val MAX_ROUNDED_HEIGHT = 2_147_483_647.5
private const val MAX_JPEG_EDGE = 65_000
private const val MAX_WEBP_EDGE = 16_383
private const val MIN_COMMAND_BYTES = 32
private const val MAX_DRAW_COMMANDS = 100_000
private const val HEX_RADIX = 16
private const val ARGB_DIGITS = 8

/**
 * 描画位置
 * - right,bottom は end exclusive とする
 * @property left 左端の X 座標。
 * @property top 上端の Y 座標。
 * @property right 右端の X 座標（範囲外）。
 * @property bottom 下端の Y 座標（範囲外）。
 */
@Serializable
data class DrawBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    /** 右端と左端の差。 */
    val width: Float get() = right - left

    /** 下端と上端の差。 */
    val height: Float get() = bottom - top

    init {
        require(left.isFinite()) { "left must be finite: $left" }
        require(top.isFinite()) { "top must be finite: $top" }
        require(right.isFinite()) { "right must be finite: $right" }
        require(bottom.isFinite()) { "bottom must be finite: $bottom" }
        require(right > left) { "right must be greater than left: $right <= $left" }
        require(bottom > top) { "bottom must be greater than top: $bottom <= $top" }
        require(width.isFinite()) { "bounds width is too large: $left to $right" }
        require(height.isFinite()) { "bounds height is too large: $top to $bottom" }
    }
}

/**
 * 描画コマンド
 */
sealed interface DrawCommand {

    /** 矩形塗りつぶし。
     * @property bounds 塗りつぶす範囲。
     * @property argb 塗りつぶし色。
     */
    data class Fill(
        override val bounds: DrawBounds,
        val argb: UInt,
    ) : DrawCommand

    /** 矩形の内側上下左右にストロークを書く。
     * @property bounds 描画範囲。
     * @property argb ストロークの色。
     * @property top 上側の太さ。
     * @property bottom 下側の太さ。
     * @property left 左側の太さ。
     * @property right 右側の太さ。
     */
    data class Stroke(
        override val bounds: DrawBounds,
        val argb: UInt,
        // 矩形の内側上下左右のストローク太さ
        val top: Float,
        val bottom: Float,
        val left: Float,
        val right: Float,
    ) : DrawCommand {
        init {
            for ((name, value) in listOf("top" to top, "bottom" to bottom, "left" to left, "right" to right)) {
                require(value.isFinite() && value >= 0f) { "stroke $name must be finite and nonnegative: $value" }
            }
        }
    }

    /** テキスト領域内の各行の配置。 */
    enum class TextAlignment { START, CENTER, END }

    /** Box 内で折り返し、各行を alignment に従って配置する。
     * @property text 描画する文字列。
     * @property bounds 文字の折り返しと配置に使う範囲。
     * @property alignment 各行の配置。
     * @property argb 文字色。
     * @property fontSize フォントサイズ（ピクセル）。
     * @property fontPath フォントファイルのパス。
     */
    data class Text(
        val text: String,
        override val bounds: DrawBounds,
        val alignment: TextAlignment,
        val argb: UInt,
        val fontSize: Float,
        val fontPath: String,
    ) : DrawCommand {
        init {
            require(
                text.isNotEmpty() && text.length <= MAX_TEXT_CODE_UNITS && text.count {
                    it !in '\uDC00'..'\uDFFF'
                } <= MAX_TEXT_CODE_POINTS && text.none { it.isISOControl() }
            ) { "text must be a nonempty single line" }
            require(
                listOf(bounds.left, bounds.top, bounds.right, bounds.bottom).all {
                    kotlin.math.abs(it.toDouble()) <= Int.MAX_VALUE.toDouble()
                }
            ) { "invalid text box" }
            require(fontSize.isFinite() && fontSize in MIN_FONT_SIZE..MAX_FONT_SIZE) { "invalid font size: $fontSize" }
            validatePath("fontPath", fontPath)
        }
    }

    /** 画像を描画する。
     * @property bounds 描画先範囲。
     * @property filePath 入力画像ファイルのパス。
     */
    data class Image(
        override val bounds: DrawBounds,
        val filePath: String,
        val clipBounds: DrawBounds? = null,
    ) : DrawCommand {
        override val visibleBounds: DrawBounds get() = clipBounds?.let {
            DrawBounds(
                maxOf(bounds.left, it.left),
                maxOf(bounds.top, it.top),
                minOf(bounds.right, it.right),
                minOf(bounds.bottom, it.bottom),
            )
        } ?: bounds

        init {
            validatePath("filePath", filePath)
            visibleBounds
        }
    }

    /** 描画位置 */
    val bounds: DrawBounds?

    /** Actual visible placement used for output extent; image sampling retains bounds. */
    val visibleBounds: DrawBounds? get() = bounds
}

/**
 * CLIのレンダー情報全体。
 * @property outputPath 出力ファイルのパス。
 * @property workDir 一時作業ディレクトリのパス。
 * @property commands 順に実行する描画コマンド。
 * @property format 出力形式。
 * @property jpegQuality JPEG の品質。
 * @property webpQuality WebP の品質。
 * @property pngCompressionLevel PNG の圧縮レベル。null は既定値。
 */
data class DrawRequest(
    // 出力ファイルパス
    val outputPath: String,
    // 作業フォルダ
    val workDir: String,
    // 描画コマンドのリスト
    val commands: List<DrawCommand>,
    val format: ProjectTable.OutputFormat = ProjectTable.OutputFormat.PNG,
    val jpegQuality: Int = ProjectTable.OutputFormat.JPEG.defaultEncodingValue,
    val webpQuality: Int = ProjectTable.OutputFormat.WEBP.defaultEncodingValue,
    val pngCompressionLevel: Int? = ProjectTable.OutputFormat.PNG.defaultEncodingValue,
) {

    /** フォントメトリクスが必要な text を含む場合は Rust の描画時まで未確定。 */
    fun outputSize(): Pair<Int, Int>? {
        if (commands.any { it is DrawCommand.Text }) return null
        val right = commands.maxOf { requireNotNull(it.visibleBounds).right.toString().toDouble() }
            .coerceAtLeast(0.0)
        val bottom = commands.maxOf { requireNotNull(it.visibleBounds).bottom.toString().toDouble() }
            .coerceAtLeast(0.0)
        require(right < MAX_ROUNDED_WIDTH) { "output width exceeds limit: $right" }
        require(bottom < MAX_ROUNDED_HEIGHT) { "output height exceeds limit: $bottom" }
        val width = right.roundToInt()
        val height = bottom.roundToInt()
        require(width > 0) { "output width must be positive: $width" }
        require(height > 0) { "output height must be positive: $height" }
        val formatLimit = when (format) {
            ProjectTable.OutputFormat.PNG -> null
            ProjectTable.OutputFormat.JPEG -> MAX_JPEG_EDGE
            ProjectTable.OutputFormat.WEBP -> MAX_WEBP_EDGE
        }
        require(formatLimit == null || (width <= formatLimit && height <= formatLimit)) {
            "${format.name} dimensions exceed $formatLimit: ${width}x$height"
        }
        return width to height
    }

    fun toJson(): String {
        // Reject obviously oversized input before constructing the full JSON string.
        var minimumBytes = outputPath.encodeToByteArray().size.toLong() + workDir.encodeToByteArray().size
        for (command in commands) {
            minimumBytes += MIN_COMMAND_BYTES // Every command contains a type and four coordinate fields.
            minimumBytes += when (command) {
                is DrawCommand.Image -> command.filePath.encodeToByteArray().size
                is DrawCommand.Text -> command.text.encodeToByteArray().size + command.fontPath.encodeToByteArray().size
                else -> 0
            }
            require(minimumBytes <= MAX_RENDER_REQUEST_BYTES) { "render request exceeds 1 MiB" }
        }
        val output = when (format) {
            ProjectTable.OutputFormat.PNG -> RenderWireOutput(
                outputPath,
                "png",
                compressionLevel = pngCompressionLevel ?: ProjectTable.OutputFormat.PNG.defaultEncodingValue
            )
            ProjectTable.OutputFormat.JPEG -> RenderWireOutput(outputPath, "jpeg", quality = jpegQuality)
            ProjectTable.OutputFormat.WEBP -> RenderWireOutput(outputPath, "webp", quality = webpQuality)
        }
        val drawCommands = commands.map { command ->
            val bounds = requireNotNull(command.bounds)
            fun wire(
                type: String,
                color: String? = null,
                strokeTop: Float? = null,
                strokeBottom: Float? = null,
                strokeLeft: Float? = null,
                strokeRight: Float? = null,
                filePath: String? = null,
                text: String? = null,
                alignment: String? = null,
                fontSize: Float? = null,
                fontPath: String? = null,
                clipBounds: DrawBounds? = null,
            ) = RenderWireCommand(
                type, bounds.left, bounds.top, bounds.right, bounds.bottom, color,
                strokeTop, strokeBottom, strokeLeft, strokeRight,
                filePath, text, alignment, fontSize, fontPath, clipBounds,
            )
            when (command) {
                is DrawCommand.Fill -> wire("rectFill", color = color(command.argb))
                is DrawCommand.Stroke -> wire(
                    "rectStroke",
                    color = color(command.argb),
                    strokeTop = command.top,
                    strokeBottom = command.bottom,
                    strokeLeft = command.left,
                    strokeRight = command.right
                )
                is DrawCommand.Image -> wire("image", filePath = command.filePath, clipBounds = command.clipBounds)
                is DrawCommand.Text -> wire(
                    "text",
                    color = color(command.argb),
                    text = command.text,
                    alignment = command.alignment.name.lowercase(),
                    fontSize = command.fontSize,
                    fontPath = command.fontPath
                )
            }
        }
        return Json.encodeToString(RenderWireRequest(1, output, workDir, drawCommands)).also {
            require(it.encodeToByteArray().size <= MAX_RENDER_REQUEST_BYTES) { "render request exceeds 1 MiB" }
        }
    }

    private fun color(argb: UInt): String =
        "#${argb.toString(HEX_RADIX).uppercase().padStart(ARGB_DIGITS, '0')}"
    init {
        validatePath("outputPath", outputPath)
        validatePath("workDir", workDir)
        require(commands.isNotEmpty()) { "draw commands must not be empty" }
        require(commands.size <= MAX_DRAW_COMMANDS) { "too many draw commands: ${commands.size}" }
        require(
            jpegQuality in ProjectTable.OutputFormat.JPEG.encodingRange
        ) { "JPEG quality must be in 1..100: $jpegQuality" }
        require(
            webpQuality in ProjectTable.OutputFormat.WEBP.encodingRange
        ) { "WebP quality must be in 0..100: $webpQuality" }
        require(pngCompressionLevel == null || pngCompressionLevel in ProjectTable.OutputFormat.PNG.encodingRange) {
            "PNG compression level must be in 0..9: $pngCompressionLevel"
        }
        // 不正な要求は作成時に拒否する。commands は変更可能な List の場合もあるため値はキャッシュしない。
        outputSize()
    }
}

private fun validatePath(name: String, value: String) {
    require(value.isNotEmpty()) { "$name must not be empty" }
    require(value.encodeToByteArray().size <= ProjectTable.MAX_PATH_BYTES) { "$name exceeds 4096 UTF-8 bytes" }
    require('\u0000' !in value) { "$name must not contain a NUL character" }
}
