package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import dev.ponkotuapps.picTsumu.common.resources.axis_row_settings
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
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceNumberField
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.rememberDialogState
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
    val initial = (if (row) table.rowSizes else table.columnSizes)[index] ?: ProjectTable.AxisSize()
    var mode by rememberDialogState("axis-mode", initial) { mutableStateOf(initial.mode) }
    var draft by rememberDialogState(
        "axis-pixels",
        initial
    ) { mutableStateOf(initial.pixels.takeIf { it > 0 }?.toString().orEmpty()) }
    val pixels = draft.toLongOrNull()
    val auto = mode == ProjectTable.AxisSizeMode.AUTO
    val valid = auto || (pixels != null && pixels > 0)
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
                            ProjectTable.AxisSizeMode.AUTO -> Res.string.axis_auto
                            ProjectTable.AxisSizeMode.FIXED -> Res.string.axis_fixed
                            ProjectTable.AxisSizeMode.AT_LEAST -> Res.string.axis_at_least
                        }
                    )
                },
            )
            PreferenceNumberField(
                draft,
                { draft = it },
                stringResource(Res.string.axis_pixels),
                enabled = enabled && !auto,
                isError = !valid,
                errorText = stringResource(Res.string.positive_integer_required),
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
                onConfirm(AxisAction.Size(ProjectTable.AxisSize(mode, if (auto) 0 else requireNotNull(pixels))))
            }) { Text(stringResource(Res.string.ok)) }
        },
    )
}
