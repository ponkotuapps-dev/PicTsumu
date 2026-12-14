package dev.ponkotuapps.picTsumu.common.ui.preference

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import dev.ponkotuapps.picTsumu.common.ui.dialog.editNumber
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import kotlinx.coroutines.launch

/** 確定可能な数値だけを通知する。現在値の略記と入力用の生の値は独立させる。 */
@Composable
internal fun <T : Any> PreferenceNumderDialogEx(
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
    PreferenceNumberDialog(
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
