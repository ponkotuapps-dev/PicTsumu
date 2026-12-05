package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.preference.NumericPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import org.jetbrains.compose.resources.stringResource

/** 数値入力のドラフトと検証を保持し、確定可能な値だけを通知する。 */
@Composable
internal fun <T : Any> ValidatedNumericDialog(
    inputValue: String,
    title: String,
    description: String,
    enabled: Boolean,
    errorText: String,
    parse: (String) -> T?,
    onConfirm: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberDialogState("draft") { mutableStateOf(inputValue) }
    val parsed = parse(draft)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(description)
                NumericPreferenceField(draft, { draft = it }, title, enabled, parsed == null, errorText)
            }
        },
        confirmButton = {
            TextButton(
                enabled = enabled && parsed != null,
                onClick = {
                    if (enabled) {
                        parse(draft)?.let {
                            onConfirm(it)
                            onDismiss()
                        }
                    }
                },
            ) { Text(stringResource(Res.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

internal suspend fun <T : Any> ContentRegistry.editNumber(
    input: String,
    title: String,
    description: String,
    enabled: @Composable () -> Boolean,
    errorText: String,
    parse: (String) -> T?,
): T? =
    await { finish ->
        ValidatedNumericDialog(
            input,
            title,
            description,
            enabled(),
            errorText,
            parse,
            onConfirm = finish,
            onDismiss = { finish(null) },
        )
    }
