package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.dialog.FileNameDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.OutputFolderDialog
import org.jetbrains.compose.resources.stringResource

/** 出力名と展開例を表示し、タップで編集ダイアログを開く。 */
@Composable
internal fun FileNameField(
    name: String,
    result: Result<String>,
    enabled: Boolean,
    validate: (String) -> Result<String>,
    onChange: (String) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    OutlinedCard(onClick = { editing = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(Res.string.file_name), style = MaterialTheme.typography.labelLarge)
            Text(name.ifEmpty { stringResource(Res.string.output_name_empty) }, style = MaterialTheme.typography.bodyLarge)
            result.fold(
                onSuccess = { Text(stringResource(Res.string.output_name_example, it), style = MaterialTheme.typography.bodySmall) },
                onFailure = { Text(stringResource(Res.string.output_name_invalid, it.message ?: ""), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) },
            )
        }
    }
    if (editing) FileNameDialog(name, validate, enabled, onDismiss = { editing = false }) {
        onChange(it)
        editing = false
    }
}

/** Android の Pictures 以下の保存先をダイアログで編集する。 */
@Composable
internal fun OutputFolderField(folder: String, enabled: Boolean, onChange: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    OutlinedCard(onClick = { editing = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(Res.string.output_folder), style = MaterialTheme.typography.labelLarge)
            Text(folder.ifEmpty { stringResource(Res.string.output_folder_root) }, style = MaterialTheme.typography.bodyLarge)
            if (!validAndroidOutputFolder(folder)) Text(stringResource(Res.string.output_folder_invalid), color = MaterialTheme.colorScheme.error)
        }
    }
    if (editing) OutputFolderDialog(folder, enabled, onDismiss = { editing = false }) {
        onChange(it)
        editing = false
    }
}
