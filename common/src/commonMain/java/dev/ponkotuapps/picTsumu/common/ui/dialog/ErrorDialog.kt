package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import org.jetbrains.compose.resources.stringResource

/** エラー詳細を表示し、利用可能なら保存失敗履歴へ移動する。 */
@Composable
internal fun ErrorDialog(
    message: String?,
    showingFailureHistory: Boolean,
    onDismiss: () -> Unit,
    isSaveError: Boolean,
    onOpenFailureHistory: () -> Unit,
) {
    if (message == null || showingFailureHistory) return
    val appColors = appColors()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = appColors.bgErrorSubtle,
        textContentColor = appColors.fgError,
        confirmButton = {
            Row {
                if (isSaveError) {
                    TextButton(
                        onClick = onOpenFailureHistory,
                    ) { Text(stringResource(Res.string.failure_history)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) }
            }
        },
        text = {
            Text(
                message,
                modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
            )
        },
    )
}
