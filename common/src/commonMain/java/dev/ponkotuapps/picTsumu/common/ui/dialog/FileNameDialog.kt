package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.file_name
import dev.ponkotuapps.picTsumu.common.resources.file_name_presets
import dev.ponkotuapps.picTsumu.common.resources.macro_date
import dev.ponkotuapps.picTsumu.common.resources.macro_datetime
import dev.ponkotuapps.picTsumu.common.resources.macro_day
import dev.ponkotuapps.picTsumu.common.resources.macro_extension
import dev.ponkotuapps.picTsumu.common.resources.macro_extension_uppercase
import dev.ponkotuapps.picTsumu.common.resources.macro_hour
import dev.ponkotuapps.picTsumu.common.resources.macro_minute
import dev.ponkotuapps.picTsumu.common.resources.macro_month
import dev.ponkotuapps.picTsumu.common.resources.macro_second
import dev.ponkotuapps.picTsumu.common.resources.macro_serial
import dev.ponkotuapps.picTsumu.common.resources.macro_serial_padded
import dev.ponkotuapps.picTsumu.common.resources.macro_time
import dev.ponkotuapps.picTsumu.common.resources.macro_year
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_name_example
import dev.ponkotuapps.picTsumu.common.resources.output_name_invalid
import dev.ponkotuapps.picTsumu.common.resources.output_name_required
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogMetadataEnabled
import dev.ponkotuapps.picTsumu.common.ui.icon.ListIcon
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha
import org.jetbrains.compose.resources.stringResource

/** 選択範囲をマクロで置き換え、挿入直後にカーソルを移す。 */
internal fun insertFileNameMacro(value: TextFieldValue, macro: String): TextFieldValue? {
    val start = value.selection.min.coerceIn(0, value.text.length)
    val end = value.selection.max.coerceIn(start, value.text.length)
    val text = value.text.replaceRange(start, end, macro)
    if (text.length > ProjectTable.MAX_NAME_TEMPLATE_LENGTH || '\u0000' in text) return null
    return TextFieldValue(text, selection = TextRange(start + macro.length))
}

/** ファイル名を編集し、マクロを現在の選択範囲に挿入する。 */
@Composable
internal fun FileNameDialog(
    name: String,
    validate: (String) -> Result<String>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by rememberDialogState("value") {
        mutableStateOf(
            TextFieldValue(
                name,
                selection = TextRange(name.length),
            ),
        )
    }
    var presets by rememberDialogState("presets") { mutableStateOf(false) }
    var restoreFocus by rememberDialogState("restoreFocus") { mutableStateOf(false) }
    var menuSelection by rememberDialogState("menuSelection") { mutableStateOf<TextRange?>(null) }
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
                    if (it.isFocused && !fieldFocused) {
                        menuSelection = null
                    } else if (fieldFocused && !it.isFocused && menuSelection == null) {
                        menuSelection =
                            currentValue.selection
                    }
                    fieldFocused = it.isFocused
                },
                trailingIcon = {
                    IconButton(
                        enabled = enabled,
                        onClick = {
                            if (menuSelection == null) menuSelection = currentValue.selection
                            presets = true
                        },
                        modifier = Modifier
                            .semantics { contentDescription = presetsLabel }
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.changes.any { it.pressed }) menuSelection = currentValue.selection
                                    }
                                }
                            },
                    ) {
                        Icon(
                            imageVector = ListIcon,
                            contentDescription = null,
                            tint = appColors().fgMain.enableAlpha(enabled),
                        )
                    }
                },
                supportingText = {
                    if (value.text.isEmpty()) {
                        Text(stringResource(Res.string.output_name_required))
                    } else {
                        result.fold(
                            onSuccess = { Text(stringResource(Res.string.output_name_example, it)) },
                            onFailure = { Text(stringResource(Res.string.output_name_invalid, it.message ?: "")) },
                        )
                    }
                },
                isError = result.isFailure,
            )
        },
        confirmButton = {
            TextButton(
                enabled = enabled && result.isSuccess,
                onClick = {
                    onConfirm(value.text)
                    onDismiss()
                },
            ) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
    if (presets) {
        FileNamePresetsDialog(
            title = presetsLabel,
            enabled = enabled,
            onDismiss = {
                presets = false
                menuSelection = null
            },
            onInsert = { macro ->
                presets = false
                insertFileNameMacro(value.copy(selection = menuSelection ?: value.selection), macro)?.let { value = it }
                menuSelection = null
                restoreFocus = true
            },
        )
    }
}

/** Display the available macros; insertion and focus restoration belong to the editor. */
@Composable
private fun FileNamePresetsDialog(
    title: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onInsert: (String) -> Unit,
) {
    val macros = listOf(
        Res.string.macro_date to "date",
        Res.string.macro_time to "time",
        Res.string.macro_datetime to "datetime",
        Res.string.macro_year to "year",
        Res.string.macro_month to "month",
        Res.string.macro_day to "day",
        Res.string.macro_hour to "hour",
        Res.string.macro_minute to "minute",
        Res.string.macro_second to "second",
        Res.string.macro_serial to "serial",
        Res.string.macro_serial_padded to "serial:3",
        Res.string.macro_extension to "ext",
        Res.string.macro_extension_uppercase to "EXT",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                macros.forEach { (label, macroName) ->
                    val macro = "\${$macroName}"
                    TextButton(
                        enabled = enabled,
                        onClick = { onInsert(macro) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(macro, style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
            ) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

internal suspend fun ContentRegistry.editFileName(
    name: String,
    validate: (String) -> Result<String>,
    enabled: Boolean
): String? =
    await(
        retainOnHostRecreate = true
    ) { finish ->
        FileNameDialog(
            name,
            validate,
            enabled && LocalDialogMetadataEnabled.current,
            onDismiss = { finish(null) },
            onConfirm = finish
        )
    }
