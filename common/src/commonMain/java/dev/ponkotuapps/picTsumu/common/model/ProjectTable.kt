package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_area_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_input_image
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_within
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_short_within
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource

private const val MAX_QUARTER_TURNS = 3

/**
 * 保存対象の表と出力設定。描画コマンドはレイアウト確定後に別途生成する。
 *
 * @property revision 表の更新番号。
 * @property columns 表の列数。
 * @property rows 表の行数。
 * @property cells 画像を含むセル。
 * @property merges 結合されたセルの範囲。
 * @property output 全体の出力設定。
 * @property pendingCellDefaults 復旧時に適用するセル既定値の更新記録。
 */
@Serializable
data class ProjectTable(
    val revision: Long,
    val columns: Int,
    val rows: Int,
    val cells: List<Cell>,
    val merges: List<Merge>,
    val output: OutputSettings = OutputSettings(),
    /** Recovery record for a committed table/defaults update; consumed before opening the project. */
    val pendingCellDefaults: ImageSettings? = null,
    val rowSizes: Map<Int, AxisSize> = emptyMap(),
    val columnSizes: Map<Int, AxisSize> = emptyMap(),
) {

    companion object {
        /** Maximum table extent and number of imported images. */
        const val MAX_PATH_BYTES = 4096
        const val MAX_NAME_TEMPLATE_LENGTH = 1024
        const val MAX_ARGB = 0xffffffffL

        /** １画像につき保持できる警告の最大数。 */
        const val MAX_WARNINGS_PER_IMAGE = 16

        /** １警告の文字数の上限。 */
        const val MAX_WARNING_LENGTH = 1024

        /** Absolute Unix, Windows drive or UNC path; the platform checks containment before deletion. */
        fun validImageFile(path: String): Boolean =
            path.isNotEmpty() && path.encodeToByteArray().size <= MAX_PATH_BYTES && '\u0000' !in path &&
                (
                    path.startsWith('/') || path.startsWith("\\\\") ||
                        (
                            path.length > 2 && (path[0] in 'a'..'z' || path[0] in 'A'..'Z') && path[1] == ':' &&
                                path[2] in "/\\"
                            )
                    )
    }

    /**
     * 表上の画像セル。
     * @property x 列位置。
     * @property y 行位置。
     * @property imageFile アプリ管理下の画像ファイルのパス。
     * @property settings 画像ごとの設定。
     * @property sourceSize EXIF の向きを反映した元画像の寸法。
     * @property warnings 取込み時に得られた警告。
     */
    @Serializable
    data class Cell(
        val x: Int,
        val y: Int,
        val imageFile: String,
        val settings: ImageSettings = ImageSettings(),
        val sourceSize: SourceSize? = null,
        val warnings: List<String> = emptyList(),
    )

    /** EXIF の向きを反映した画像の元寸法。
     * @property width 幅（ピクセル）。
     * @property height 高さ（ピクセル）。
     */
    @Serializable
    data class SourceSize(val width: Long, val height: Long)

    /** 表上のセル位置。
     * @property x 列位置。
     * @property y 行位置。
     */
    @Serializable
    data class Point(val x: Int, val y: Int)

    /** 結合セルの範囲。右端と下端は範囲に含む。
     * @property left 左端の列。
     * @property top 上端の行。
     * @property right 右端の列。
     * @property bottom 下端の行。
     * @property restore 結合解除時に代表画像を戻す位置。画像がなければ null。
     */
    @Serializable
    data class Merge(val left: Int, val top: Int, val right: Int, val bottom: Int, val restore: Point?)

    /** 画像領域の切出し座標。
     * @property x0 左端。
     * @property y0 上端。
     * @property x1 右端。
     * @property y1 下端。
     */
    @Serializable
    data class Crop(val x0: Long, val y0: Long, val x1: Long, val y1: Long)

    /** 各辺の余白。
     * @property left 左側の余白。
     * @property top 上側の余白。
     * @property right 右側の余白。
     * @property bottom 下側の余白。
     */
    @Serializable
    data class Padding(val left: Long = 0, val top: Long = 0, val right: Long = 0, val bottom: Long = 0)

    /** 画像寸法または面積の制限方法。 */
    enum class LimitMode(val textId: StringResource) {
        INPUT_IMAGE(Res.string.pref_limit_input_image),
        LONG_WITHIN(Res.string.pref_limit_long_within),
        LONG_FIXED(Res.string.pref_limit_long_fixed),
        SHORT_WITHIN(Res.string.pref_limit_short_within),
        SHORT_FIXED(Res.string.pref_limit_short_fixed),
        AREA_WITHIN(Res.string.pref_limit_area_within),
        AREA_FIXED(Res.string.pref_limit_area_fixed),
    }

    /** 論理寸法に適用するサイズ制限。
     * @property mode 制限方法。
     * @property value 制限値。入力画像の場合は null。
     * @property inputRatio 入力画像のスライダー位置（0〜20、既定10）。
     */
    @Serializable
    data class SizeLimit(
        val mode: LimitMode = LimitMode.INPUT_IMAGE,
        val value: Long? = null,
        val inputRatio: Int = 10,
    )

    enum class AxisSizeMode {
        WEIGHT, AUTO, FIXED, AT_LEAST;

        val isWeight: Boolean get() = this == WEIGHT
    }

    @Serializable
    data class AxisSize(
        val mode: AxisSizeMode = AxisSizeMode.WEIGHT,
        val pixels: Long = 0,
        val weight: Double = DEFAULT_WEIGHT,
        val reduceWhitespace: Boolean = mode != AxisSizeMode.FIXED,
    ) {
        companion object {
            const val DEFAULT_WEIGHT = 100.0

            val default = AxisSize()
        }

        val isDefault: Boolean get() = this == default

        fun validate() {
            when (mode) {
                AxisSizeMode.WEIGHT ->
                    require(pixels == 0L && weight.isFinite() && weight > 0.0)
                AxisSizeMode.AUTO -> require(pixels == 0L && weight == DEFAULT_WEIGHT)
                AxisSizeMode.FIXED -> require(pixels > 0 && weight == DEFAULT_WEIGHT && !reduceWhitespace)
                AxisSizeMode.AT_LEAST -> require(pixels > 0 && weight == DEFAULT_WEIGHT)
            }
        }

        fun resolve(auto: Float): Float = when (mode) {
            AxisSizeMode.WEIGHT -> error("weight must be distributed among axes")
            AxisSizeMode.AUTO -> auto
            AxisSizeMode.FIXED -> pixels.toFloat()
            AxisSizeMode.AT_LEAST -> maxOf(auto, pixels.toFloat())
        }
    }

    /** 保存する画像の符号化形式。 */
    enum class OutputFormat(val defaultEncodingValue: Int, val encodingRange: IntRange) {
        PNG(6, 0..9), JPEG(92, 1..100), WEBP(85, 0..100),
    }

    /** 内部の区切り線の太さ（論理ピクセル）と ARGB 色。 */
    @Serializable
    data class Divider(val thickness: Long = 0, val argb: Long = 0) {
        val isVisible: Boolean get() = thickness > 0 && argb ushr 24 != 0L
        val effectiveThickness: Long get() = if (isVisible) thickness else 0

        fun validate() {
            require(thickness >= 0 && argb in 0..MAX_ARGB)
        }
    }

    /** 出力画像全体の背景、余白、形式に関する設定。
     * @property outer 外枠の幅。
     * @property horizontalGap セル間の水平間隔。
     * @property verticalGap セル間の垂直間隔。
     * @property backgroundArgb 全体背景の ARGB 色。
     * @property sizeLimit 出力全体のサイズ制限。
     * @property format 画像形式。
     * @property jpegQuality JPEG 品質。
     * @property nameTemplate 出力ファイル名のテンプレート。
     * @property webpQuality WebP 品質。
     * @property pngCompressionLevel PNG 圧縮レベル。旧設定のnullは既定値6として扱う。
     * @property outerFrameArgb 外枠の色。
     * @property innerFrame 内側の枠の幅。
     * @property innerFrameArgb 内側の枠の色。
     * @property verticalDivider 列の間に描画する縦線。
     * @property horizontalDivider 行の間に描画する横線。
     */
    @Serializable
    data class OutputSettings(
        val outer: Padding = Padding(),
        val horizontalGap: Long = 0,
        val verticalGap: Long = 0,
        val backgroundArgb: Long = 0,
        val sizeLimit: SizeLimit = SizeLimit(),
        val format: OutputFormat = OutputFormat.PNG,
        val jpegQuality: Int = OutputFormat.JPEG.defaultEncodingValue,
        val nameTemplate: String = "PicTsumu-\${datetime}-\${serial}.\${ext}",
        val webpQuality: Int = OutputFormat.WEBP.defaultEncodingValue,
        val pngCompressionLevel: Int? = OutputFormat.PNG.defaultEncodingValue,
        val outerFrameArgb: Long = 0,
        val innerFrame: Padding = Padding(),
        val innerFrameArgb: Long = 0,
        val imagePadding: Padding = Padding(),
        val verticalDivider: Divider = Divider(),
        val horizontalDivider: Divider = Divider(),
    ) {
        val horizontalSpacing: Long get() = maxOf(horizontalGap, verticalDivider.effectiveThickness)
        val verticalSpacing: Long get() = maxOf(verticalGap, horizontalDivider.effectiveThickness)

        /** 設定値を検証する。 */
        fun validate() {
            require(
                horizontalGap >= 0 && verticalGap >= 0 &&
                    jpegQuality in OutputFormat.JPEG.encodingRange && webpQuality in OutputFormat.WEBP.encodingRange &&
                    (pngCompressionLevel == null || pngCompressionLevel in OutputFormat.PNG.encodingRange)
            )
            require(
                nameTemplate.isNotEmpty() && nameTemplate.length <= MAX_NAME_TEMPLATE_LENGTH &&
                    !nameTemplate.contains('\u0000')
            )
            require(listOf(backgroundArgb, outerFrameArgb, innerFrameArgb).all { it in 0..MAX_ARGB })
            verticalDivider.validate()
            horizontalDivider.validate()
            for (padding in listOf(outer, innerFrame, imagePadding)) {
                require(listOf(padding.left, padding.top, padding.right, padding.bottom).all { it >= 0 })
            }
            require(sizeLimit.inputRatio in 0..20)
            require(
                if (sizeLimit.mode == LimitMode.INPUT_IMAGE) sizeLimit.value == null else (sizeLimit.value ?: 0) > 0
            )
        }
    }

    /** 個々の画像セルに保存する描画設定。
     * @property quarterTurns 90 度単位の回転数。
     * @property flipHorizontal 水平方向に反転するか。
     * @property flipVertical 垂直方向に反転するか。
     * @property crop 切出し範囲。null の場合は画像全体。
     * @property backgroundArgb 背景の ARGB 色。
     * @property allowUpscale セル内で元画像より拡大してよいか。
     * @property allowDownscale セル内で元画像より縮小してよいか。
     * @property scaleRatio 余白最小から画像全体への比率（0〜10）。
     * @property verticalAlign 垂直配置比率（0〜10）。
     * @property horizontalAlign 水平配置比率（0〜10）。
     */
    @Serializable
    data class ImageSettings(
        val quarterTurns: Int = 0,
        val flipHorizontal: Boolean = false,
        val flipVertical: Boolean = false,
        val crop: Crop? = null,
        val backgroundArgb: Long = 0,
        val allowUpscale: Boolean = true,
        val allowDownscale: Boolean = true,
        val scaleRatio: Int = 10,
        val verticalAlign: Int = 5,
        val horizontalAlign: Int = 5,
    ) {
        /** 回転数、色、配置比率、範囲を検証する。 */
        fun validate() {
            require(quarterTurns in 0..MAX_QUARTER_TURNS && backgroundArgb in 0..MAX_ARGB)
            require(scaleRatio in 0..10 && verticalAlign in 0..10 && horizontalAlign in 0..10)
            crop?.let { require(it.x0 >= 0 && it.y0 >= 0 && it.x1 > it.x0 && it.y1 > it.y0) }
        }
    }

    /** Check persisted structure; layout and render resource checks are separate. */
    fun validate() {
        require(
            revision >= 0 && columns > 0 && rows > 0
        )
        output.validate()
        require(rowSizes.keys.all { it in 0 until rows } && columnSizes.keys.all { it in 0 until columns })
        (rowSizes.values + columnSizes.values).forEach { it.validate() }
        pendingCellDefaults?.validate()
        require(merges.size.toLong() <= columns.toLong() * rows / 2)
        fun inBounds(x: Int, y: Int) = x in 0 until columns && y in 0 until rows
        val images = mutableMapOf<Pair<Int, Int>, Cell>()
        for (cell in cells) {
            require(inBounds(cell.x, cell.y) && validImageFile(cell.imageFile))
            cell.settings.validate()
            cell.sourceSize?.let { require(it.width > 0 && it.height > 0) }
            require(
                cell.warnings.size <= MAX_WARNINGS_PER_IMAGE && cell.warnings.all {
                    it.isNotEmpty() && it.length <=
                        MAX_WARNING_LENGTH
                }
            ) {
                "invalid image warnings"
            }
            require(images.put(cell.x to cell.y, cell) == null)
        }
        if (cells.isEmpty()) {
            require(columns == 1 && rows == 1 && merges.isEmpty())
            return
        }
        var minX = cells.minOf { it.x }
        var minY = cells.minOf { it.y }
        var maxX = cells.maxOf { it.x }
        var maxY = cells.maxOf { it.y }
        val active = mutableListOf<Merge>()
        for (merge in merges.sortedBy { it.top }) {
            require(inBounds(merge.left, merge.top) && inBounds(merge.right, merge.bottom))
            require(
                merge.left <= merge.right && merge.top <= merge.bottom &&
                    (merge.left != merge.right || merge.top != merge.bottom),
            )
            val representative = merge.left to merge.top
            require((merge.restore != null) == images.containsKey(representative))
            merge.restore?.let { require(it.x in merge.left..merge.right && it.y in merge.top..merge.bottom) }
            active.removeAll { it.bottom < merge.top }
            require(active.none { it.left <= merge.right && it.right >= merge.left })
            active.add(merge)
            require(
                cells.none {
                    it.x in merge.left..merge.right && it.y in merge.top..merge.bottom &&
                        (it.x != merge.left || it.y != merge.top)
                }
            )
            minX = minOf(minX, merge.left)
            minY = minOf(minY, merge.top)
            maxX = maxOf(maxX, merge.right)
            maxY = maxOf(maxY, merge.bottom)
        }
        require(minX == 0 && minY == 0 && maxX == columns - 1 && maxY == rows - 1)
    }

    /** 表が参照する管理画像のパスをセル順に返す。 */
    fun references(): List<String> = cells.map { it.imageFile }

    /** 警告と結合セルを含むコレクションを複製した表を返す。 */
    fun detached(): ProjectTable =
        copy(
            cells = cells.map { it.copy(warnings = it.warnings.toList()) },
            merges = merges.toList(),
            rowSizes = rowSizes.toMap(),
            columnSizes = columnSizes.toMap(),
        )
}
