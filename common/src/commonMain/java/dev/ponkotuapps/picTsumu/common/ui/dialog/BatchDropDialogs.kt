package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import dev.ponkotuapps.picTsumu.common.resources.*
import org.jetbrains.compose.resources.stringResource

/** Desktopのドロップ前に折返し列数・結合解除・既存画像の置換を順に確認する。 */
@Composable
fun BatchDropDialogs(
    imageCount: Int?,
    overwrittenCount: Int?,
    confirmUnmerge: Boolean,
    onColumns: (Int) -> Unit,
    onConfirmUnmerge: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (imageCount != null) {
        var draft by remember(imageCount) { mutableStateOf(minOf(5, imageCount).toString()) }
        val columns = draft.toIntOrNull()?.takeIf { it in 1..imageCount }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(Res.string.drop_wrap_title)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = draft, onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(Res.string.drop_wrap_columns)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
                        isError = columns == null,
                        supportingText = {
                            if (columns != null) Text(stringResource(Res.string.drop_wrap_result,
                                imageCount.toString(), columns.toString(), ((imageCount + columns - 1) / columns).toString()))
                            else Text(stringResource(Res.string.drop_wrap_invalid, imageCount.toString()))
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = columns != null, onClick = { columns?.let(onColumns) }) {
                    Text(stringResource(Res.string.ok))
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        )
    } else if (confirmUnmerge) {
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { Text(stringResource(Res.string.drop_unmerge_confirm)) },
            confirmButton = { TextButton(onClick = onConfirmUnmerge) { Text(stringResource(Res.string.ok)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        )
    } else if (overwrittenCount != null && overwrittenCount > 0) {
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { Text(stringResource(Res.string.drop_overwrite_confirm, overwrittenCount.toString())) },
            confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.ok)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
