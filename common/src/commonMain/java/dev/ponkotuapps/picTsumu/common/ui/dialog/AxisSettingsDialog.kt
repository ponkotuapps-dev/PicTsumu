package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.canInsertColumn
import dev.ponkotuapps.picTsumu.common.model.canInsertRow
import dev.ponkotuapps.picTsumu.common.model.canRemoveColumn
import dev.ponkotuapps.picTsumu.common.model.canRemoveRow
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.axis_at_least
import dev.ponkotuapps.picTsumu.common.resources.axis_auto
import dev.ponkotuapps.picTsumu.common.resources.axis_column_settings
import dev.ponkotuapps.picTsumu.common.resources.axis_delete_final
import dev.ponkotuapps.picTsumu.common.resources.axis_delete_occupied
import dev.ponkotuapps.picTsumu.common.resources.axis_fixed
import dev.ponkotuapps.picTsumu.common.resources.axis_height
import dev.ponkotuapps.picTsumu.common.resources.axis_pixels
import dev.ponkotuapps.picTsumu.common.resources.axis_reduce_whitespace
import dev.ponkotuapps.picTsumu.common.resources.axis_row_settings
import dev.ponkotuapps.picTsumu.common.resources.axis_weight
import dev.ponkotuapps.picTsumu.common.resources.axis_width
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_above
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_below
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_left
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_right
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_column
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_row
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.positive_integer_required
import dev.ponkotuapps.picTsumu.common.resources.positive_real_required
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceNumberField
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
import me.zhanghai.compose.preference.SwitchPreference
import org.jetbrains.compose.resources.stringResource

internal suspend fun ContentRegistry.editAxis(table: ProjectTable, row: Boolean, index: Int): AxisAction? {
    val result = await { finish ->
        AxisSettingsDialog(
            table,
            row,
            index,
            LocalDialogEditingEnabled.current,
            { finish(null) },
        ) { finish(it) }
    }
    if (result is AxisAction.Grid &&
        (result.operation == GridEdit.REMOVE_ROW || result.operation == GridEdit.REMOVE_COLUMN) &&
        !(if (row) table.canRemoveRow(index) else table.canRemoveColumn(index))
    ) {
        val finalAxis = (if (row) table.rows else table.columns) == 1
        dialogOk(if (finalAxis) Res.string.axis_delete_final else Res.string.axis_delete_occupied)
        return null
    }
    return result
}

@Composable
internal fun AxisSettingsDialog(
    table: ProjectTable,
    row: Boolean,
    index: Int,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (AxisAction) -> Unit,
) {
    val initial = (if (row) table.rowSizes else table.columnSizes)[index] ?: ProjectTable.AxisSize.default
    var mode by rememberDialogState("axis-mode", initial) { mutableStateOf(initial.mode) }
    var pixelDraft by rememberDialogState(
        "axis-pixels",
        initial
    ) { mutableStateOf(initial.pixels.takeIf { it > 0 }?.toString().orEmpty()) }
    var weightDraft by rememberDialogState("axis-weight", initial) {
        mutableStateOf(initial.weight.toString().removeSuffix(".0"))
    }
    var reduceWhitespace by rememberDialogState("axis-reduce-whitespace", initial) {
        mutableStateOf(initial.reduceWhitespace || initial.mode == ProjectTable.AxisSizeMode.FIXED)
    }
    val canReduce = mode != ProjectTable.AxisSizeMode.FIXED
    val pixels = pixelDraft.toLongOrNull()
    val weight = weightDraft.toDoubleOrNull()
    val auto = mode == ProjectTable.AxisSizeMode.AUTO
    val weighted = mode.isWeight
    val valid = when (mode) {
        ProjectTable.AxisSizeMode.AUTO -> true
        ProjectTable.AxisSizeMode.WEIGHT ->
            weight != null && weight.isFinite() && weight > 0.0
        else -> pixels != null && pixels > 0
    }
    ScrollableSettingsDialog(
        onDismissRequest = onDismiss,
        scrollTag = "axis-settings-scroll",
        content = {
            SettingsDialogHeading(
                stringResource(
                    if (row) Res.string.axis_row_settings else Res.string.axis_column_settings,
                    (index + 1).toString()
                )
            )
            PreferenceSpinner(
                mode,
                { mode = it },
                ProjectTable.AxisSizeMode.entries,
                stringResource(if (row) Res.string.axis_height else Res.string.axis_width),
                enabled,
                itemTextProvider = {
                    stringResource(
                        when (it) {
                            ProjectTable.AxisSizeMode.WEIGHT -> Res.string.axis_weight
                            ProjectTable.AxisSizeMode.AUTO -> Res.string.axis_auto
                            ProjectTable.AxisSizeMode.FIXED -> Res.string.axis_fixed
                            ProjectTable.AxisSizeMode.AT_LEAST -> Res.string.axis_at_least
                        }
                    )
                },
            )
            PreferenceNumberField(
                if (weighted) weightDraft else pixelDraft,
                { if (weighted) weightDraft = it else pixelDraft = it },
                stringResource(if (weighted) Res.string.axis_weight else Res.string.axis_pixels),
                enabled = enabled && !auto,
                isError = !valid,
                errorText = stringResource(
                    if (weighted) Res.string.positive_real_required else Res.string.positive_integer_required
                ),
                keyboardType = if (weighted) KeyboardType.Decimal else KeyboardType.Number,
            )
            SwitchPreference(
                value = reduceWhitespace && canReduce,
                onValueChange = { reduceWhitespace = it },
                title = { Text(stringResource(Res.string.axis_reduce_whitespace)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("axis-reduce-whitespace"),
                enabled = enabled && canReduce,
            )
            val insert = if (row) GridEdit.INSERT_ROW else GridEdit.INSERT_COLUMN
            if (if (row) table.canInsertRow(index) else table.canInsertColumn(index)) {
                PreferenceAction(
                    title = stringResource(if (row) Res.string.grid_insert_above else Res.string.grid_insert_left),
                    enabled = enabled,
                    onClick = { onConfirm(AxisAction.Grid(insert, index)) },
                )
            }
            if (if (row) table.canInsertRow(index + 1) else table.canInsertColumn(index + 1)) {
                PreferenceAction(
                    title = stringResource(if (row) Res.string.grid_insert_below else Res.string.grid_insert_right),
                    enabled = enabled,
                    onClick = { onConfirm(AxisAction.Grid(insert, index + 1)) },
                )
            }
            PreferenceAction(
                title = stringResource(if (row) Res.string.grid_remove_row else Res.string.grid_remove_column),
                enabled = enabled,
                onClick = {
                    onConfirm(AxisAction.Grid(if (row) GridEdit.REMOVE_ROW else GridEdit.REMOVE_COLUMN, index))
                },
            )
        },
        footer = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            TextButton(enabled = enabled && valid, onClick = {
                val size = when (mode) {
                    ProjectTable.AxisSizeMode.WEIGHT ->
                        ProjectTable.AxisSize(mode, weight = requireNotNull(weight))
                    ProjectTable.AxisSizeMode.AUTO -> ProjectTable.AxisSize(mode)
                    else -> ProjectTable.AxisSize(mode, requireNotNull(pixels))
                }
                onConfirm(AxisAction.Size(size.copy(reduceWhitespace = canReduce && reduceWhitespace)))
            }) { Text(stringResource(Res.string.ok)) }
        },
    )
}
