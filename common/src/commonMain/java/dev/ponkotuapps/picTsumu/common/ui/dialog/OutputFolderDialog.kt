package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.*
import org.jetbrains.compose.resources.stringResource

/** Android の Pictures 以下の保存先を編集する。 */
@Composable
internal fun OutputFolderDialog(folder: String, enabled: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf(folder) }
    val valid = validAndroidOutputFolder(draft)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.output_folder)) },
        text = {
            OutlinedTextField(value = draft, onValueChange = { if (it.length <= 1024 && '\u0000' !in it) draft = it }, enabled = enabled,
                singleLine = true, isError = !valid,
                supportingText = { Text(stringResource(if (valid) Res.string.output_folder_hint else Res.string.output_folder_invalid)) })
        },
        confirmButton = { TextButton(enabled = enabled && valid, onClick = { onConfirm(draft) }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
