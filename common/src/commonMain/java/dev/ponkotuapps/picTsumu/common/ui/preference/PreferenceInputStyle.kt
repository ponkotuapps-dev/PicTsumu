package dev.ponkotuapps.picTsumu.common.ui.preference

import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.ui.dialog.editNumber
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha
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
    Preference(
        title = { Text(title) }, summary = { Text(description) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled,
        onClick = { dialogScope.launch { registry.editNumber(inputValue, title, description, { currentEnabled.value }, errorText, parse)?.let(onConfirm) } },
        widgetContainer = {
            Text(displayValue, Modifier.widthIn(max = LocalPreferencePanelWidth.current * .55f).padding(start = 12.dp, end = 4.dp),
                color = appColors().fgMain.enableAlpha(enabled),
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End)
        },
    )
}
