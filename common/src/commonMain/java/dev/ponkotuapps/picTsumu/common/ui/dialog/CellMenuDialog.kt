package dev.ponkotuapps.picTsumu.common.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.canRemoveColumn
import dev.ponkotuapps.picTsumu.common.model.canRemoveRow
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_above
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_below
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_left
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_right
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_column
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_row
import dev.ponkotuapps.picTsumu.common.resources.image_warnings
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.shared_image_place
import dev.ponkotuapps.picTsumu.common.resources.swap
import dev.ponkotuapps.picTsumu.common.resources.unmerge
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import org.jetbrains.compose.resources.stringResource

/** セルメニューの警告と、そのセルで実行可能な操作を表示する。 */
@Composable
internal fun CellMenuDialog(
    request: Pair<Int, Int>,
    table: ProjectTable,
    enabled: Boolean,
    canResetSettings: Boolean,
    sharedImagePending: Boolean,
    onDismiss: () -> Unit,
    onChooseImage: (Int, Int) -> Unit,
    onEditSettings: (ProjectTable.Cell, ProjectTable) -> Unit,
    onResetSettings: (Set<ProjectTable.Point>) -> Unit,
    onMove: (Set<ProjectTable.Point>) -> Unit,
    onSwap: (Set<ProjectTable.Point>) -> Unit,
    onUnmerge: (Int, Int, ProjectTable) -> Unit,
    onRemove: (Int, Int) -> Unit,
    onEditGrid: (GridEdit, Int, ProjectTable) -> Unit,
) {
    val (x, y) = request
    val selectedCell = table.cells.firstOrNull { it.x == x && it.y == y }
    fun edit(operation: GridEdit, index: Int) {
        onEditGrid(operation, index, table.detached())
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                if (!selectedCell?.warnings.isNullOrEmpty()) {
                    Text(stringResource(Res.string.image_warnings), style = MaterialTheme.typography.titleMedium)
                    selectedCell.warnings.forEach { Text(it) }
                    Spacer(Modifier.height(12.dp))
                }
                if (selectedCell == null) {
                    TextButton(enabled = enabled, onClick = {
                        onChooseImage(x, y)
                        onDismiss()
                    }) {
                        Text(
                            stringResource(
                                if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image
                            )
                        )
                    }
                }
                if (selectedCell != null) {
                    TextButton(enabled = enabled, onClick = {
                        onEditSettings(selectedCell, table.detached())
                        onDismiss()
                    }) {
                        Text(stringResource(Res.string.cell_settings))
                    }
                }
                if (selectedCell != null && canResetSettings) {
                    TextButton(enabled = enabled, onClick = {
                        onResetSettings(setOf(ProjectTable.Point(x, y)))
                        onDismiss()
                    }) {
                        Text(stringResource(Res.string.reset_cell_settings))
                    }
                }
                TextButton(enabled = enabled, onClick = {
                    onMove(setOf(ProjectTable.Point(x, y)))
                    onDismiss()
                }) { Text(stringResource(Res.string.move)) }
                if (selectedCell != null) {
                    TextButton(enabled = enabled, onClick = {
                        onSwap(setOf(ProjectTable.Point(x, y)))
                        onDismiss()
                    }) {
                        Text(stringResource(Res.string.swap))
                    }
                }
                if (table.merges.any { x in it.left..it.right && y in it.top..it.bottom }) {
                    TextButton(
                        enabled = enabled,
                        onClick = {
                            onUnmerge(x, y, table.detached())
                            onDismiss()
                        },
                    ) { Text(stringResource(Res.string.unmerge)) }
                }
                if (selectedCell != null) {
                    TextButton(enabled = enabled, onClick = {
                        onRemove(x, y)
                        onDismiss()
                    }) {
                        Text(stringResource(Res.string.remove))
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (y > 0 && table.rows < ProjectTable.MAX_GRID_EDGE) {
                    TextButton(
                        enabled = enabled,
                        onClick = { edit(GridEdit.INSERT_ROW, y) },
                    ) { Text(stringResource(Res.string.grid_insert_above)) }
                }
                if (y < table.rows - 1 && table.rows < ProjectTable.MAX_GRID_EDGE) {
                    TextButton(
                        enabled = enabled,
                        onClick = { edit(GridEdit.INSERT_ROW, y + 1) },
                    ) { Text(stringResource(Res.string.grid_insert_below)) }
                }
                if (table.canRemoveRow(y)) {
                    TextButton(
                        enabled = enabled,
                        onClick = { edit(GridEdit.REMOVE_ROW, y) },
                    ) { Text(stringResource(Res.string.grid_remove_row)) }
                }
                if (x > 0 && table.columns < ProjectTable.MAX_GRID_EDGE) {
                    TextButton(
                        enabled = enabled,
                        onClick = { edit(GridEdit.INSERT_COLUMN, x) },
                    ) { Text(stringResource(Res.string.grid_insert_left)) }
                }
                if (x < table.columns - 1 && table.columns < ProjectTable.MAX_GRID_EDGE) {
                    TextButton(
                        enabled = enabled,
                        onClick = { edit(GridEdit.INSERT_COLUMN, x + 1) },
                    ) { Text(stringResource(Res.string.grid_insert_right)) }
                }
                if (table.canRemoveColumn(x)) {
                    TextButton(
                        enabled = enabled,
                        onClick = { edit(GridEdit.REMOVE_COLUMN, x) },
                    ) { Text(stringResource(Res.string.grid_remove_column)) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

internal sealed interface CellMenuAction {
    data object Choose : CellMenuAction
    data class Edit(val cell: ProjectTable.Cell, val table: ProjectTable) : CellMenuAction
    data class Reset(val points: Set<ProjectTable.Point>) : CellMenuAction
    data class Move(val points: Set<ProjectTable.Point>) : CellMenuAction
    data class Swap(val points: Set<ProjectTable.Point>) : CellMenuAction
    data class Unmerge(val x: Int, val y: Int, val table: ProjectTable) : CellMenuAction
    data object Remove : CellMenuAction
    data class Grid(val operation: GridEdit, val index: Int, val table: ProjectTable) : CellMenuAction
}

internal suspend fun ContentRegistry.chooseCellAction(
    point: Pair<Int, Int>,
    table: ProjectTable,
    enabled: Boolean,
    canResetSettings: Boolean,
    sharedImagePending: Boolean,
): CellMenuAction? = await { finish ->
    CellMenuDialog(
        request = point,
        table = table,
        enabled = enabled && LocalDialogEditingEnabled.current,
        canResetSettings = canResetSettings,
        sharedImagePending = sharedImagePending,
        onDismiss = { finish(null) },
        onChooseImage = { _, _ -> finish(CellMenuAction.Choose) },
        onEditSettings = { cell, snapshot -> finish(CellMenuAction.Edit(cell, snapshot)) },
        onResetSettings = { finish(CellMenuAction.Reset(it)) },
        onMove = { finish(CellMenuAction.Move(it)) },
        onSwap = { finish(CellMenuAction.Swap(it)) },
        onUnmerge = { x, y, snapshot -> finish(CellMenuAction.Unmerge(x, y, snapshot)) },
        onRemove = { _, _ -> finish(CellMenuAction.Remove) },
        onEditGrid = { op, index, snapshot -> finish(CellMenuAction.Grid(op, index, snapshot)) },
    )
}
