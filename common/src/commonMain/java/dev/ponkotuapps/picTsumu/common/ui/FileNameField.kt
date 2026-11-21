package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.resources.*
import org.jetbrains.compose.resources.stringResource

/** 選択範囲をマクロで置き換え、挿入直後にカーソルを移す。 */
internal fun insertFileNameMacro(value: TextFieldValue, macro: String): TextFieldValue? {
    val start = value.selection.min.coerceIn(0, value.text.length)
    val end = value.selection.max.coerceIn(start, value.text.length)
    val text = value.text.replaceRange(start, end, macro)
    if (text.length > 1024 || '\u0000' in text) return null
    return TextFieldValue(text, selection = TextRange(start + macro.length))
}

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

/** ファイル名を編集し、マクロを現在の選択範囲に挿入する。 */
@Composable
private fun FileNameDialog(name: String, validate: (String) -> Result<String>, enabled: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(name, selection = TextRange(name.length))) }
    var presets by rememberSaveable { mutableStateOf(false) }
    var restoreFocus by remember { mutableStateOf(false) }
    var menuSelection by remember { mutableStateOf<TextRange?>(null) }
    var fieldFocused by remember { mutableStateOf(false) }
    val currentValue by rememberUpdatedState(value)
    val focusRequester = remember { FocusRequester() }
    val result = validate(value.text)
    val presetsLabel = stringResource(Res.string.file_name_presets)
    LaunchedEffect(presets, restoreFocus) {
        if (!presets && restoreFocus) {
            focusRequester.requestFocus()
            restoreFocus = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.file_name)) },
        text = {
            OutlinedTextField(
                value = value,
                enabled = enabled,
                onValueChange = { if (it.text.length <= 1024 && '\u0000' !in it.text) value = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Tab) menuSelection = currentValue.selection
                    false
                }.onFocusChanged {
                    if (it.isFocused && !fieldFocused) menuSelection = null
                    else if (fieldFocused && !it.isFocused && menuSelection == null) menuSelection = currentValue.selection
                    fieldFocused = it.isFocused
                },
                trailingIcon = {
                    IconButton(enabled = enabled, onClick = { if (menuSelection == null) menuSelection = currentValue.selection; presets = true },
                        modifier = Modifier.semantics { contentDescription = presetsLabel }.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.any { it.pressed }) menuSelection = currentValue.selection
                                }
                            }
                        }) {
                        val color = MaterialTheme.colorScheme.onSurfaceVariant
                        Canvas(Modifier.size(24.dp)) {
                            for (y in listOf(5f, 12f, 19f)) {
                                val yy = size.height * y / 24f
                                drawCircle(color, radius = size.width / 20f, center = Offset(size.width / 6f, yy))
                                drawLine(color, Offset(size.width / 3f, yy), Offset(size.width * 0.9f, yy), strokeWidth = size.width / 12f)
                            }
                        }
                    }
                },
                supportingText = {
                    if (value.text.isEmpty()) {
                        Text(stringResource(Res.string.output_name_required))
                    } else {
                        result.fold(onSuccess = { Text(stringResource(Res.string.output_name_example, it)) },
                            onFailure = { Text(stringResource(Res.string.output_name_invalid, it.message ?: "")) })
                    }
                },
                isError = result.isFailure,
            )
        },
        confirmButton = { TextButton(enabled = enabled && result.isSuccess, onClick = { onConfirm(value.text) }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
    if (presets) {
        val macros = listOf(
            Res.string.macro_date to "date", Res.string.macro_time to "time", Res.string.macro_datetime to "datetime",
            Res.string.macro_year to "year", Res.string.macro_month to "month", Res.string.macro_day to "day",
            Res.string.macro_hour to "hour", Res.string.macro_minute to "minute", Res.string.macro_second to "second",
            Res.string.macro_serial to "serial", Res.string.macro_serial_padded to "serial:3",
        )
        AlertDialog(
            onDismissRequest = { presets = false; menuSelection = null },
            title = { Text(presetsLabel) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    macros.forEach { (label, macroName) ->
                        val macro = "\${$macroName}"
                        TextButton(enabled = enabled, onClick = {
                            presets = false
                            insertFileNameMacro(value.copy(selection = menuSelection ?: value.selection), macro)?.let { value = it }
                            menuSelection = null
                            restoreFocus = true
                        }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(macro, style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { presets = false; menuSelection = null }) { Text(stringResource(Res.string.cancel)) } },
        )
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
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(folder) }
        val valid = validAndroidOutputFolder(draft)
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(Res.string.output_folder)) },
            text = {
                OutlinedTextField(value = draft, onValueChange = { if (it.length <= 1024 && '\u0000' !in it) draft = it }, enabled = enabled,
                    singleLine = true, isError = !valid,
                    supportingText = { Text(stringResource(if (valid) Res.string.output_folder_hint else Res.string.output_folder_invalid)) })
            },
            confirmButton = { TextButton(enabled = enabled && valid, onClick = { onChange(draft); editing = false }) { Text(stringResource(Res.string.ok)) } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
