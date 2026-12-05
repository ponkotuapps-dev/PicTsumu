package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_folder
import dev.ponkotuapps.picTsumu.common.resources.output_folder_hint
import dev.ponkotuapps.picTsumu.common.resources.output_folder_invalid
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogMetadataEnabled
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import org.jetbrains.compose.resources.stringResource

/** Android の Pictures 以下の保存先を編集する。 */
@Composable
internal fun OutputFolderDialog(
    folder: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var draft by rememberDialogState("draft") { mutableStateOf(folder) }
    val valid = validAndroidOutputFolder(draft)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.output_folder)) },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 1024 && '\u0000' !in it) draft = it },
                enabled = enabled,
                singleLine = true,
                isError = !valid,
                supportingText = {
                    Text(
                        stringResource(if (valid) Res.string.output_folder_hint else Res.string.output_folder_invalid)
                    )
                },
            )
        },
        confirmButton = {
            TextButton(enabled = enabled && valid, onClick = {
                onConfirm(draft)
                onDismiss()
            }) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

internal suspend fun ContentRegistry.editOutputFolder(
    folder: String,
    enabled: Boolean,
): String? = await(retainOnHostRecreate = true) { finish ->
    OutputFolderDialog(
        folder = folder,
        enabled = enabled && LocalDialogMetadataEnabled.current,
        onDismiss = { finish(null) },
        onConfirm = finish,
    )
}
