package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

suspend fun ContentRegistry.dialogOk(
    text: @Composable () -> Unit,
    properties: DialogProperties = DialogProperties(),
    confirm: @Composable (onClick: () -> Unit) -> Unit,
    title: (@Composable () -> Unit)? = null,
): Boolean = await { finish ->
    AlertDialog(
        text = text,
        title = title,
        properties = properties,
        onDismissRequest = { finish(false) },
        confirmButton = { confirm { finish(true) } },
    )
}

suspend fun ContentRegistry.dialogOk(
    text: String,
    properties: DialogProperties = DialogProperties(),
    confirmId: StringResource = Res.string.ok,
): Boolean = dialogOk(
    text = { Text(text) },
    properties = properties,
    confirm = { onClick ->
        TextButton(onClick = onClick) {
            Text(stringResource(confirmId))
        }
    },
)

suspend fun ContentRegistry.dialogConfirm(
    text: @Composable () -> Unit,
    properties: DialogProperties = DialogProperties(),
    confirm: @Composable (onClick: () -> Unit) -> Unit,
    dismiss: @Composable (onClick: () -> Unit) -> Unit,
): Boolean = await { finish ->
    AlertDialog(
        text = text,
        properties = properties,
        onDismissRequest = { finish(false) },
        confirmButton = { confirm { finish(true) } },
        dismissButton = { dismiss { finish(false) } },
    )
}

suspend fun ContentRegistry.dialogConfirm(
    text: String,
    properties: DialogProperties = DialogProperties(),
    confirmId: StringResource = Res.string.ok,
    dismissId: StringResource = Res.string.cancel,
): Boolean = dialogConfirm(
    text = { Text(text) },
    properties = properties,
    confirm = { onClick ->
        TextButton(onClick = onClick) {
            Text(stringResource(confirmId))
        }
    },
    dismiss = { onClick ->
        TextButton(onClick = onClick) {
            Text(stringResource(dismissId))
        }
    },
)


/** リソースは表示時のアプリ言語で解決する。 */
suspend fun ContentRegistry.dialogOk(
    textId: StringResource,
    vararg formatArgs: Any,
    properties: DialogProperties = DialogProperties(),
    confirmId: StringResource = Res.string.ok,
): Boolean = dialogOk(
    text = { Text(stringResource(textId, *formatArgs)) },
    properties = properties,
    confirm = { onClick ->
        TextButton(onClick = onClick) { Text(stringResource(confirmId)) }
    },
)

/** 文言・ボタン名・動的な確定可否を指定して確認を待機する。 */
suspend fun ContentRegistry.dialogConfirm(
    textId: StringResource,
    vararg formatArgs: Any,
    properties: DialogProperties = DialogProperties(),
    confirmId: StringResource = Res.string.ok,
    dismissId: StringResource = Res.string.cancel,
    confirmEnabled: @Composable () -> Boolean = { true },
): Boolean = dialogConfirm(
    text = { Text(stringResource(textId, *formatArgs)) },
    properties = properties,
    confirm = { onClick ->
        TextButton(onClick = onClick, enabled = confirmEnabled()) {
            Text(stringResource(confirmId))
        }
    },
    dismiss = { onClick ->
        TextButton(onClick = onClick) { Text(stringResource(dismissId)) }
    },
)
