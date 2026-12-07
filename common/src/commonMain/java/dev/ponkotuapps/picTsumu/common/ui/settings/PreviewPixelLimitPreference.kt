package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import dev.ponkotuapps.picTsumu.common.model.SettingsController
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceNumberDialog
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
internal fun PreviewPixelLimitPreference(settingsController: SettingsController, enabled: Boolean) {
    val item = settingsController.picTsumuController.preferences.previewMaxPixels
    val current by item.state()
    PreferenceNumberDialog(
        title = stringResource(item.titleId),
        description = item.descId?.let { stringResource(it) }.orEmpty(),
        displayValue = formatPreviewPixelLimit(current),
        enabled = enabled,
        onClick = settingsController::onEditPreviewPixelLimit,
    )
}
