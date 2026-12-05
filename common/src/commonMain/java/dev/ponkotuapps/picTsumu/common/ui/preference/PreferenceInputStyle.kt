package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.dialog.editNumber
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha
import kotlinx.coroutines.launch
import me.zhanghai.compose.preference.Preference

/** 確定可能な数値だけを通知する。現在値の略記と入力用の生の値は独立させる。 */
@Composable
internal fun <T : Any> ValidatedNumericPreference(
    title: String,
    description: String,
    displayValue: String,
    inputValue: String,
    enabled: Boolean,
    errorText: String,
    parse: (String) -> T?,
    onConfirm: (T) -> Unit,
) {
    val registry = dialogRegistry()
    val dialogScope = dialogScope()
    val currentEnabled = rememberUpdatedState(enabled)
    NumericPreferenceRow(
        title = title,
        description = description,
        displayValue = displayValue,
        enabled = enabled,
        onClick = {
            dialogScope.launch {
                registry.editNumber(
                    inputValue,
                    title,
                    description,
                    { currentEnabled.value },
                    errorText,
                    parse,
                )?.let(onConfirm)
            }
        },
    )
}

/** 数値の表示だけを担当し、ダイアログの開始は呼出し側に委譲する。 */
@Composable
internal fun NumericPreferenceRow(
    title: String,
    description: String,
    displayValue: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Preference(
        title = { Text(title) },
        summary = { Text(description) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled,
        onClick = onClick,
        widgetContainer = {
            Text(
                displayValue,
                Modifier.widthIn(max = LocalPreferencePanelWidth.current * .55f).padding(start = 12.dp, end = 4.dp),
                color = appColors().fgMain.enableAlpha(enabled),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.End
            )
        },
    )
}
