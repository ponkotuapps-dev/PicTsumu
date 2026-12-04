package dev.ponkotuapps.picTsumu.common.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.michaelflisar.composedialogs.core.DialogEventType
import com.michaelflisar.composedialogs.dialogs.input.DialogInputNumber
import com.michaelflisar.composedialogs.dialogs.input.DialogInputValidator
import com.michaelflisar.composedialogs.dialogs.input.rememberDialogInputNumber
import com.michaelflisar.composedialogs.dialogs.input.rememberDialogInputValidator
import com.michaelflisar.composepreferences.core.composables.PreferenceItemSetup
import com.michaelflisar.composepreferences.core.composables.PreferenceItemSetupDefaults
import com.michaelflisar.composepreferences.core.scopes.PreferenceScope
import com.michaelflisar.composepreferences.screen.input.PreferenceInputNumber
import dev.ponkotuapps.picTsumu.common.pref.PrefItemLong
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.preview_pixel_limit_invalid
import dev.ponkotuapps.picTsumu.common.model.MAX_PREVIEW_PIXELS
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericInputTitle
import dev.ponkotuapps.picTsumu.common.ui.preference.preferenceInputButtons
import dev.ponkotuapps.picTsumu.common.ui.preference.preferenceEnabled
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
internal fun PreferenceScope.PreviewPixelLimitPreference(item: PrefItemLong, enabled: Boolean) {
    val current by item.flow.collectAsState(item.value)
    val title = stringResource(item.titleId)
    val description = item.descId?.let { stringResource(it) }.orEmpty()
    val errorText = stringResource(Res.string.preview_pixel_limit_invalid, MAX_PREVIEW_PIXELS.toString())
    PreferenceInputNumber(
        value = current, onValueChange = item::set, formatter = { formatPreviewPixelLimit(it) },
        title = title, subtitle = description, enabled = enabled.preferenceEnabled(),
        itemSetup = PreferenceItemSetup(
            trailingContentSize = PreferenceItemSetupDefaults.trailingContentSize(48.dp, 160.dp),
        ),
        dialog = { state ->
            val draft = rememberDialogInputNumber(current)
            val validator = rememberDialogInputValidator(validate = { text ->
                if (text.toLongOrNull()?.let { it in 1L..MAX_PREVIEW_PIXELS } == true) DialogInputValidator.Result.Valid
                else DialogInputValidator.Result.Error(errorText)
            })
            DialogInputNumber(
                state = state, value = draft, label = title,
                title = { NumericInputTitle(title, description) },
                enabled = enabled, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
                validator = validator, buttons = preferenceInputButtons(),
            ) { event ->
                if (event.type == DialogEventType.ButtonPositive && enabled && validator.isValid() && draft.value in 1L..MAX_PREVIEW_PIXELS) {
                    item.set(draft.value)
                }
            }
        },
    )
}
