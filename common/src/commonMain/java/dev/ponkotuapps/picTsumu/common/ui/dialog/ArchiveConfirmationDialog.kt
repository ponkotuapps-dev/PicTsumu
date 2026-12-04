package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_confirm
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import org.jetbrains.compose.resources.stringResource

/** アーカイブの読み込み前に確認を求める。 */
@Composable
internal fun ArchiveConfirmationDialog(
    pending: Boolean,
    windowProgress: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!pending || windowProgress) return
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(stringResource(Res.string.archive_confirm)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
