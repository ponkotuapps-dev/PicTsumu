package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.runtime.Composable
import dev.ponkotuapps.picTsumu.common.ui.preference.ValidatedNumericPreference
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.ponkotuapps.picTsumu.common.pref.PrefItemLong
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.preview_pixel_limit_invalid
import dev.ponkotuapps.picTsumu.common.model.MAX_PREVIEW_PIXELS
import org.jetbrains.compose.resources.stringResource

/** 整数または小数1桁で正確に表せる最大のSI/IEC単位を選ぶ。丸めは行わない。 */
internal fun formatPreviewPixelLimit(value: Long): String {
    for ((unit, suffix) in listOf(
        1_073_741_824L to "Gi", 1_000_000_000L to "G",
        1_048_576L to "Mi", 1_000_000L to "M",
        1024L to "Ki", 1000L to "K",
    )) {
        if (value < unit) continue
        val remainder = value % unit
        if (remainder == 0L) return "${value / unit}$suffix"
        val tenths = remainder * 10
        if (tenths % unit == 0L) return "${value / unit}.${tenths / unit}$suffix"
    }
    return value.toString()
}

/** プレビュー画素数上限を現在値付きの設定行に表示し、実際の画素数をダイアログで編集する。 */
@Composable
internal fun PreviewPixelLimitPreference(item: PrefItemLong, enabled: Boolean) {
    val current by item.flow.collectAsState(item.value)
    val title = stringResource(item.titleId)
    val description = item.descId?.let { stringResource(it) }.orEmpty()
    val errorText = stringResource(Res.string.preview_pixel_limit_invalid, MAX_PREVIEW_PIXELS.toString())
    ValidatedNumericPreference(
        title = title, description = description, displayValue = formatPreviewPixelLimit(current),
        inputValue = current.toString(), enabled = enabled, errorText = errorText,
        parse = { it.toLongOrNull()?.takeIf { n -> n in 1L..MAX_PREVIEW_PIXELS } },
        onConfirm = item::set,
    )
}
