package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import dev.ponkotuapps.picTsumu.common.model.MAX_PREVIEW_PIXELS
import dev.ponkotuapps.picTsumu.common.pref.PrefItemLong
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.preview_pixel_limit_invalid
import dev.ponkotuapps.picTsumu.common.ui.preference.ValidatedNumericPreference
import org.jetbrains.compose.resources.stringResource

private const val GIBI = 1_073_741_824L
private const val GIGA = 1_000_000_000L
private const val MEBI = 1_048_576L
private const val MEGA = 1_000_000L
private const val KIBI = 1024L
private const val KILO = 1000L
private const val DECIMAL_RADIX = 10

/** 整数または小数1桁で正確に表せる最大のSI/IEC単位を選ぶ。丸めは行わない。 */
internal fun formatPreviewPixelLimit(value: Long): String {
    for ((unit, suffix) in listOf(
        GIBI to "Gi",
        GIGA to "G",
        MEBI to "Mi",
        MEGA to "M",
        KIBI to "Ki",
        KILO to "K",
    )) {
        if (value < unit) continue
        val remainder = value % unit
        val tenths = remainder * DECIMAL_RADIX
        val formatted = when {
            remainder == 0L -> "${value / unit}$suffix"
            tenths % unit == 0L -> "${value / unit}.${tenths / unit}$suffix"
            else -> null
        }
        if (formatted != null) return formatted
    }
    return value.toString()
}

/** プレビュー画素数上限を現在値付きの設定行に表示し、実際の画素数をダイアログで編集する。 */
@Composable
internal fun PreviewPixelLimitPreference(item: PrefItemLong, enabled: Boolean) {
    val current by item.state()
    val title = stringResource(item.titleId)
    val description = item.descId?.let { stringResource(it) }.orEmpty()
    val errorText = stringResource(Res.string.preview_pixel_limit_invalid, MAX_PREVIEW_PIXELS.toString())
    ValidatedNumericPreference(
        title = title,
        description = description,
        displayValue = formatPreviewPixelLimit(current),
        inputValue = current.toString(),
        enabled = enabled,
        errorText = errorText,
        parse = { it.toLongOrNull()?.takeIf { n -> n in 1L..MAX_PREVIEW_PIXELS } },
        onConfirm = item::set,
    )
}
