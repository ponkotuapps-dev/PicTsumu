package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.output_quality_invalid
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality_desc
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.ValidatedNumericPreference
import org.jetbrains.compose.resources.stringResource

/** 保存品質を説明・現在値付きの設定行に表示し、タップで編集する。 */
@Composable
internal fun OutputQualityField(
    output: ProjectTable.OutputSettings,
    enabled: Boolean,
    onConfirm: (ProjectTable.OutputFormat, Int) -> Unit,
) {
    val format = output.format
    val value = when (format) {
        ProjectTable.OutputFormat.JPEG -> output.jpegQuality
        ProjectTable.OutputFormat.WEBP -> output.webpQuality
        ProjectTable.OutputFormat.PNG -> output.pngCompressionLevel ?: format.defaultEncodingValue
    }
    val title = stringResource(
        when (format) {
            ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality
            ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality
            ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression
        }
    )
    val description = stringResource(
        when (format) {
            ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality_desc
            ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality_desc
            ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression_desc
        }
    )
    val errorText = stringResource(
        Res.string.output_quality_invalid,
        format.encodingRange.first,
        format.encodingRange.last
    )
    fun parse(draft: String): Int? =
        (if (draft.isEmpty()) format.defaultEncodingValue else draft.toIntOrNull())
            ?.takeIf { it in format.encodingRange }
    PreferencePanel {
        key(format) {
            ValidatedNumericPreference(
                title = title,
                description = description,
                displayValue = value.toString(),
                inputValue = value.toString(),
                enabled = enabled,
                errorText = errorText,
                parse = ::parse,
                onConfirm = { onConfirm(format, it) },
            )
        }
    }
}
