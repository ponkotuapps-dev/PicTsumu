package dev.ponkotuapps.picTsumu.common.pref

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ImageFileFormat
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.MAX_PREVIEW_PIXELS
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.desktop_output_folder
import dev.ponkotuapps.picTsumu.common.resources.output_folder
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_background
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_background_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_bottom
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_left
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_right
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_top
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_mode
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_value
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_value_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_drag_control
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_column_width
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_row_height
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_size_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_language
import dev.ponkotuapps.picTsumu.common.resources.pref_language_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_preview_max_pixels
import dev.ponkotuapps.picTsumu.common.resources.pref_preview_max_pixels_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_theme
import dev.ponkotuapps.picTsumu.common.resources.pref_ui_scale
import dev.ponkotuapps.picTsumu.common.resources.pref_usage_statistics
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality_desc
import dev.ponkotuapps.picTsumu.common.util.koin

/** Language and appearance choices; System follows the device setting. */
enum class AppLanguage { System, English, Japanese }

// Chic は既存の保存値との互換性のため「暗いソフト」を指す。
enum class AppTheme { System, Light, Dark, Chic, LightChic }

/** Desktopの絶対UI倍率。SystemはJVMの自動判定・外部指定を維持する。 */
enum class DesktopUiScale(val percent: Int?) {
    System(null), Scale100(100), Scale200(200), Scale300(300),
}

/** Application preferences and defaults copied into newly added image cells. */
class AppPref(private val store: PrefStore) {
    companion object {
        const val STORE_NAME = "app"
    }

    val language = store.enumPref(
        key = "language",
        defaultValue = AppLanguage.System,
        titleId = Res.string.pref_language,
        descId = Res.string.pref_language_desc,
    )
    val theme = store.enumPref(
        key = "theme",
        defaultValue = AppTheme.System,
        titleId = Res.string.pref_theme,
    )

    /** 表のフロートバーで最後に選択したドラッグ操作。 */
    val dragControl = store.enumPref(
        key = "dragControl",
        defaultValue = DragControl.Pan,
        titleId = Res.string.pref_drag_control,
    )

    /** JVMの描画倍率。Desktop起動時に適用する。 */
    val desktopUiScale = store.enumPref(
        key = "desktopUiScale",
        defaultValue = DesktopUiScale.System,
        titleId = Res.string.pref_ui_scale,
    )

    /** Last directory containing an image approved in the Desktop image picker. */
    val desktopInputFolder = store.nullableStringPref(
        key = "desktopInputFolder",
        titleId = Res.string.choose_image,
    )

    /** Last Desktop destination. */
    val desktopOutputFolder = store.nullableStringPref(
        key = "desktopOutputFolder",
        titleId = Res.string.desktop_output_folder,
    )

    /** Android の Pictures からの相対保存先。空文字は Pictures 直下。 */
    val androidOutputFolder = store.stringPref(
        key = "androidOutputFolder",
        defaultValue = "",
        titleId = Res.string.output_folder,
    )

    val emptyRowHeight = store.longPref(
        key = "emptyRowHeight",
        defaultValue = 0,
        titleId = Res.string.pref_empty_row_height,
        descId = Res.string.pref_empty_size_desc,
    )
    val emptyColumnWidth = store.longPref(
        key = "emptyColumnWidth",
        defaultValue = 0,
        titleId = Res.string.pref_empty_column_width,
        descId = Res.string.pref_empty_size_desc,
    )
    val previewMaxPixels = store.longPref(
        key = "previewMaxPixels",
        defaultValue = DEFAULT_PREVIEW_MAX_PIXELS,
        titleId = Res.string.pref_preview_max_pixels,
        descId = Res.string.pref_preview_max_pixels_desc,
        range = 1L..MAX_PREVIEW_PIXELS,
    )
    val sendUsageStatistics = store.booleanPref(
        key = "sendUsageStatistics",
        defaultValue = true,
        titleId = Res.string.pref_usage_statistics,
        descId = null,
    )

    /** These values are defaults for new cells, not the settings of existing cells. */
    val cellPaddingTop = store.longPref(
        key = "cellPaddingTop",
        defaultValue = 0,
        titleId = Res.string.pref_cell_padding_top,
        descId = Res.string.pref_cell_padding_desc,
    )
    val cellPaddingBottom = store.longPref(
        key = "cellPaddingBottom",
        defaultValue = 0,
        titleId = Res.string.pref_cell_padding_bottom,
        descId = Res.string.pref_cell_padding_desc,
    )
    val cellPaddingLeft = store.longPref(
        key = "cellPaddingLeft",
        defaultValue = 0,
        titleId = Res.string.pref_cell_padding_left,
        descId = Res.string.pref_cell_padding_desc,
    )
    val cellPaddingRight = store.longPref(
        key = "cellPaddingRight",
        defaultValue = 0,
        titleId = Res.string.pref_cell_padding_right,
        descId = Res.string.pref_cell_padding_desc,
    )
    val cellBackgroundArgb = store.longPref(
        key = "cellBackgroundArgb",
        defaultValue = 0,
        titleId = Res.string.pref_cell_background,
        descId = Res.string.pref_cell_background_desc,
    )
    val cellSizeLimitMode = store.enumPref(
        key = "cellSizeLimitMode",
        defaultValue = ProjectTable.LimitMode.NONE,
        titleId = Res.string.pref_cell_size_limit_mode,
        descId = Res.string.pref_cell_size_limit_desc,
    )
    val cellSizeLimitValue = store.nullableLongPref(
        key = "cellSizeLimitValue",
        defaultValue = null,
        titleId = Res.string.pref_cell_size_limit_value,
        descId = Res.string.pref_cell_size_limit_value_desc,
    )

    /** Output format defaults; per-table output settings remain in ProjectTable. */
    val outImageFormat = store.enumPref(
        key = "outImageFormat",
        defaultValue = ImageFileFormat.Jpeg,
        titleId = Res.string.pref_output_format,
    )
    val outImageQuality = store.intPref(
        key = "outImageQuality",
        defaultValue = ProjectTable.OutputFormat.JPEG.defaultEncodingValue,
        titleId = Res.string.pref_jpeg_quality,
        descId = Res.string.pref_jpeg_quality_desc,
    )
    val outWebpQuality = store.intPref(
        key = "outWebpQuality",
        defaultValue = ProjectTable.OutputFormat.WEBP.defaultEncodingValue,
        titleId = Res.string.pref_webp_quality,
        descId = Res.string.pref_webp_quality_desc,
    )
    val outPngCompression = store.intPref(
        key = "outPngCompression",
        defaultValue = ProjectTable.OutputFormat.PNG.defaultEncodingValue,
        titleId = Res.string.pref_png_compression,
        descId = Res.string.pref_png_compression_desc,
    )

    /** Read each related preference from the same store snapshot. */
    fun defaultImageSettings(): ProjectTable.ImageSettings {
        val values = store.all().value
        fun <T> read(item: PrefItem<T>): T = item.decode(values[item.key]) ?: item.defaultValue
        val mode = read(cellSizeLimitMode)
        return ProjectTable.ImageSettings(
            padding = ProjectTable.Padding(
                left = read(cellPaddingLeft),
                top = read(cellPaddingTop),
                right = read(cellPaddingRight),
                bottom = read(cellPaddingBottom),
            ),
            backgroundArgb = read(cellBackgroundArgb),
            sizeLimit = ProjectTable.SizeLimit(
                mode,
                if (mode == ProjectTable.LimitMode.NONE) null else read(cellSizeLimitValue)
            ),
        ).also { it.validate() }
    }

    /** Persist all cell defaults in one store update; call from a background dispatcher. */
    fun writeDefaultImageSettingsDurably(settings: ProjectTable.ImageSettings) {
        settings.validate()
        store.updateDurably {
            set(cellPaddingLeft.key, cellPaddingLeft.encode(settings.padding.left))
            set(cellPaddingTop.key, cellPaddingTop.encode(settings.padding.top))
            set(cellPaddingRight.key, cellPaddingRight.encode(settings.padding.right))
            set(cellPaddingBottom.key, cellPaddingBottom.encode(settings.padding.bottom))
            set(cellBackgroundArgb.key, cellBackgroundArgb.encode(settings.backgroundArgb))
            set(cellSizeLimitMode.key, cellSizeLimitMode.encode(settings.sizeLimit.mode))
            set(cellSizeLimitValue.key, cellSizeLimitValue.encode(settings.sizeLimit.value))
        }
    }

    /** 空セルの論理寸法を同時に確定し、片方だけ変更された状態を公開しない。 */
    fun setEmptyCellMinimums(width: Long, height: Long) {
        require(width >= 0L && height >= 0L)
        store.update {
            set(emptyColumnWidth.key, emptyColumnWidth.encode(width))
            set(emptyRowHeight.key, emptyRowHeight.encode(height))
        }
    }

    fun layoutOptions(): LayoutOptions {
        val values = store.all().value
        val row = emptyRowHeight.decode(values[emptyRowHeight.key])
        val column = emptyColumnWidth.decode(values[emptyColumnWidth.key])
        return LayoutOptions(row.toFloat(), column.toFloat())
    }

    /** 表の出力寸法に影響する設定を取得する。 */
    fun archiveSettings(): ArchiveManifest.Settings = ArchiveManifest.Settings(
        emptyRowHeight = emptyRowHeight.value,
        emptyColumnWidth = emptyColumnWidth.value,
    )

    /** アーカイブの空行・空列の最低寸法だけを保存する。 */
    fun restoreArchiveSettingsDurably(settings: ArchiveManifest.Settings) {
        require(settings.emptyRowHeight >= 0L && settings.emptyColumnWidth >= 0L)
        store.updateDurably {
            set(emptyRowHeight.key, emptyRowHeight.encode(settings.emptyRowHeight))
            set(emptyColumnWidth.key, emptyColumnWidth.encode(settings.emptyColumnWidth))
        }
    }

    /** Defaults for a new table; an existing table keeps its own output settings. */
    fun defaultOutputSettings(): ProjectTable.OutputSettings {
        val values = store.all().value
        fun <T> read(item: PrefItem<T>): T = item.decode(values[item.key]) ?: item.defaultValue
        val format = when (read(outImageFormat)) {
            ImageFileFormat.Jpeg -> ProjectTable.OutputFormat.JPEG
            ImageFileFormat.Png -> ProjectTable.OutputFormat.PNG
            ImageFileFormat.WebP -> ProjectTable.OutputFormat.WEBP
        }
        return ProjectTable.OutputSettings(
            format = format,
            jpegQuality = read(outImageQuality),
            webpQuality = read(outWebpQuality),
            pngCompressionLevel = read(outPngCompression),
        ).also { it.validate() }
    }
}

val appPref: AppPref
    get() = koin.get()
