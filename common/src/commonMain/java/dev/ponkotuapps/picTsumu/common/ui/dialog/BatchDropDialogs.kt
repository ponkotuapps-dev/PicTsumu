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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableDropPlacement
import dev.ponkotuapps.picTsumu.common.model.prepareDropPlacement
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.drop_overwrite_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_unmerge_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_wrap_columns
import dev.ponkotuapps.picTsumu.common.resources.drop_wrap_invalid
import dev.ponkotuapps.picTsumu.common.resources.drop_wrap_result
import dev.ponkotuapps.picTsumu.common.resources.drop_wrap_title
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import org.jetbrains.compose.resources.stringResource

private const val DEFAULT_WRAP_COLUMNS = 5

/** 折返し列数を入力する。 */
@Composable
private fun DropColumnsDialog(imageCount: Int, onColumns: (Int) -> Unit, onDismiss: () -> Unit) {
    var draft by rememberDialogState(
        "draft",
        imageCount
    ) { mutableStateOf(minOf(DEFAULT_WRAP_COLUMNS, imageCount).toString()) }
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
                        if (columns != null) {
                            Text(
                                stringResource(
                                    Res.string.drop_wrap_result,
                                    imageCount.toString(),
                                    columns.toString(),
                                    ((imageCount + columns - 1) / columns).toString(),
                                ),
                            )
                        } else {
                            Text(stringResource(Res.string.drop_wrap_invalid, imageCount.toString()))
                        }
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
}

/** 折返し列数が決定するまで待機する。 */
suspend fun ContentRegistry.askDropColumns(imageCount: Int): Int? = await { finish ->
    DropColumnsDialog(imageCount, finish, { finish(null) })
}

/** 画像の入手経路によらず同一の折返し・結合解除・上書き確認を行う。 */
suspend fun ContentRegistry.confirmImagePlacement(
    source: ProjectTable,
    x: Int,
    y: Int,
    count: Int,
): TableDropPlacement? {
    require(count > 0)
    val columns = if (count > 1) askDropColumns(count) ?: return null else count
    val plan = source.prepareDropPlacement(x, y, count, columns)
    val mergeAccepted = plan.mergesToUnmerge.isEmpty() || dialogConfirm(Res.string.drop_unmerge_confirm)
    val overwritten = plan.overwrittenCount
    val accepted = mergeAccepted &&
        (overwritten == 0 || dialogConfirm(Res.string.drop_overwrite_confirm, overwritten.toString()))
    return plan.takeIf { accepted }
}
