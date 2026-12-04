package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha
import me.zhanghai.compose.preference.Preference
import org.jetbrains.compose.resources.stringResource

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
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(inputValue) }
    Preference(
        title = { Text(title) }, summary = { Text(description) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = enabled,
        onClick = { draft = inputValue; editing = true },
        widgetContainer = {
            Text(displayValue, Modifier.widthIn(max = LocalPreferencePanelWidth.current * .55f).padding(start = 12.dp, end = 4.dp),
                color = appColors().fgMain.enableAlpha(enabled),
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End)
        },
    )
    if (editing) {
        val parsed = parse(draft)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(title) },
            text = {
                Column {
                    Text(description)
                    NumericPreferenceField(draft, { draft = it }, title, enabled, parsed == null, errorText)
                }
            },
            confirmButton = {
                TextButton(enabled = enabled && parsed != null, onClick = {
                    if (enabled) parse(draft)?.let { onConfirm(it); editing = false }
                }) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}
