package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import org.jetbrains.compose.resources.stringResource

/** 保存結果とプラットフォーム固有の操作を縦に並べ、共通の閉じるボタンを表示する。 */
@Composable
internal fun SavedImageDialog(
    message: String?,
    hasError: Boolean = false,
    actionMessage: String?,
    onDismiss: () -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
) {
    if (message == null || hasError) return
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column {
                Text(
                    message,
                    modifier = Modifier
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                )
                actionMessage?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth()) {
                actions()
                FullWidthTextButton(
                    label = stringResource(Res.string.close),
                    onClick = onDismiss,
                )
            }
        },
    )
}

/** 保存操作リストに追加する、全幅の共通スタイルのボタン。 */
@Composable
fun FullWidthTextButton(
    label: String,
    onClick: () -> Unit,
) = TextButton(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
) {
    Text(label)
}
