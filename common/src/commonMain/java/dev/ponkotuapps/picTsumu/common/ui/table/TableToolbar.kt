package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.bulk_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_default
import dev.ponkotuapps.picTsumu.common.resources.choose_move_target
import dev.ponkotuapps.picTsumu.common.resources.choose_swap_target
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.confirm_move_destination
import dev.ponkotuapps.picTsumu.common.resources.confirm_swap_destination
import dev.ponkotuapps.picTsumu.common.resources.execute
import dev.ponkotuapps.picTsumu.common.resources.finish_selection
import dev.ponkotuapps.picTsumu.common.resources.invalid_cell_defaults
import dev.ponkotuapps.picTsumu.common.resources.merge
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.remove_selected_confirmation
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.reset_table
import dev.ponkotuapps.picTsumu.common.resources.reset_table_confirmation
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selected_count
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.swap
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogOk
import dev.ponkotuapps.picTsumu.common.ui.dialog.editBulkCells
import dev.ponkotuapps.picTsumu.common.ui.dialog.editDefaults
import dev.ponkotuapps.picTsumu.common.ui.endSelection
import dev.ponkotuapps.picTsumu.common.ui.icon.CheckIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CloseIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.DeleteIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.MoreVertIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.SelectCheckBoxIcon
import dev.ponkotuapps.picTsumu.common.ui.startSelection
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TableToolbar(
    state: PicTsumuUiState,
    editorState: State<EditorSnapshot>,
    actions: TableActions,
    tableController: TableController,
    canChooseImage: Boolean,
) {
    val editorSnapshot by editorState
    val appColors = appColors()
    val choosingTarget = actions.choosingTarget
    val selectedLogicalCount = actions.selectedLogicalCount
    val selectionMenuState = remember { mutableStateOf(false) }
    val toolbarColor = when {
        choosingTarget -> appColors.bgToolbarDestinationSelect
        editorSnapshot.selecting -> appColors.bgToolbarMultiSelect
        else -> appColors.bgToolbarNormal
    }
    val toolbarContentColor = appColors.fgMain
    CompositionLocalProvider(LocalContentColor provides toolbarContentColor) {
        Row(
            modifier = Modifier.fillMaxWidth().background(toolbarColor).heightIn(min = 48.dp)
                .padding(horizontal = 8.dp).testTag("table-toolbar"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (editorSnapshot.selecting && !choosingTarget) {
                IconButton(
                    onClick = { state.endSelection() },
                    enabled = !editorSnapshot.isBusy && canChooseImage,
                ) {
                    Icon(CheckIcon, contentDescription = stringResource(Res.string.finish_selection))
                }
            }
            when {
                choosingTarget -> Text(
                    stringResource(
                        when {
                            actions.choosingSwap -> Res.string.choose_swap_target
                            else -> Res.string.choose_move_target
                        },
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f, fill = false),
                )

                editorSnapshot.selecting -> Text(
                    stringResource(Res.string.selected_count, selectedLogicalCount.toString()),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (editorSnapshot.selecting && !choosingTarget) {
                SelectionActionsMenu(
                    editorState,
                    actions,
                    tableController,
                    canChooseImage,
                    selectionMenuState,
                )
            }
            if (choosingTarget) {
                IconButton(
                    onClick = {
                        actions.moving = null
                        actions.swapping = null
                    },
                    enabled = !editorSnapshot.isBusy,
                ) {
                    Icon(CloseIcon, contentDescription = stringResource(Res.string.cancel))
                }
            } else if (!editorSnapshot.selecting) {
                NormalTableToolbar(
                    state = state,
                    editorState = editorState,
                    actions = actions,
                    tableController = tableController,
                    canChooseImage = canChooseImage,
                )
            }
        }
    }
}

/** Separate the destination instruction from the action that confirms it. */
@Composable
internal fun TableDestinationConfirmButton(
    editorState: State<EditorSnapshot>,
    actions: TableActions,
    canChooseImage: Boolean,
    modifier: Modifier = Modifier,
) {
    val editorSnapshot by editorState
    val appColors = appColors()
    val enabled = actions.canConfirm && canChooseImage && !editorSnapshot.isBusy
    val description = stringResource(
        if (actions.choosingSwap) Res.string.confirm_swap_destination else Res.string.confirm_move_destination,
    )
    OutlinedButton(
        onClick = actions::confirmDestination,
        enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = appColors.bgMain,
            disabledContainerColor = appColors.bgMain,
        ),
        modifier = modifier.testTag("confirm-destination").semantics {
            contentDescription = description
        },
    ) {
        val disabledColor = LocalContentColor.current
        Box(
            Modifier.size(24.dp)
                .background(if (enabled) appColors.bgSelection else appColors.transparent)
                .border(3.dp, if (enabled) appColors.fgSelection else disabledColor),
        )
        Text(if (actions.choosingSwap) " ↔ " else " → ", style = MaterialTheme.typography.titleLarge)
        Box(
            Modifier.size(24.dp)
                .background(if (enabled) appColors.bgDestination else appColors.transparent)
                .border(3.dp, if (enabled) appColors.fgDestination else disabledColor),
        )
        Text(stringResource(Res.string.execute), modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SelectionActionsMenu(
    editorState: State<EditorSnapshot>,
    actions: TableActions,
    tableController: TableController,
    canChooseImage: Boolean,
    selectionMenuState: MutableState<Boolean>,
) {
    val editorSnapshot by editorState
    val table = actions.table
    val cells = actions.cells
    val registry = actions.registry
    val dialogScope = actions.dialogScope
    val selectedLogicalCount = actions.selectedLogicalCount
    val canSwapSelection = actions.canSwapSelection
    var selectionMenu by selectionMenuState
    val menuDescription = stringResource(Res.string.selection_actions)
    Box {
        IconButton(
            onClick = { selectionMenu = true },
            enabled = !editorSnapshot.isBusy && canChooseImage,
        ) {
            Icon(MoreVertIcon, contentDescription = menuDescription)
        }
        DropdownMenu(expanded = selectionMenu, onDismissRequest = { selectionMenu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.bulk_cell_settings)) },
                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any {
                    (it.x to it.y) in cells
                },
                onClick = {
                    selectionMenu = false
                    val points =
                        editorSnapshot.selectedCells.filterTo(
                            mutableSetOf(),
                        ) { (it.x to it.y) in cells }
                    val snapshot = table.detached()
                    dialogScope.launch {
                        registry.editBulkCells(
                            points to snapshot,
                            !editorSnapshot.isBusy,
                        )?.let { tableController.onPatchCellSettings(points, it, snapshot) }
                    }
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.reset_cell_settings)) },
                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any {
                    (it.x to it.y) in cells
                },
                onClick = {
                    selectionMenu = false
                    actions.requestResetCells(editorSnapshot.selectedCells)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.merge)) },
                enabled = !editorSnapshot.isBusy && selectedLogicalCount >= 2,
                onClick = {
                    selectionMenu = false
                    actions.requestMerge()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.move)) },
                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.isNotEmpty(),
                onClick = {
                    selectionMenu = false
                    actions.moving = editorSnapshot.selectedCells.toSet()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.swap)) },
                enabled = !editorSnapshot.isBusy && canSwapSelection,
                onClick = {
                    selectionMenu = false
                    actions.swapping = editorSnapshot.selectedCells.toSet()
                },
            )
            HorizontalDivider(Modifier.testTag("selection-remove-divider"))
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.remove)) },
                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any {
                    (it.x to it.y) in cells
                },
                onClick = {
                    selectionMenu = false
                    val points =
                        editorSnapshot.selectedCells.filterTo(
                            mutableSetOf(),
                        ) { (it.x to it.y) in cells }
                    val snapshot = table.detached()
                    dialogScope.launch {
                        if (registry.dialogConfirm(
                                Res.string.remove_selected_confirmation,
                                points.size.toString(),
                                confirmId = Res.string.remove,
                                confirmEnabled = { LocalDialogEditingEnabled.current },
                            )
                        ) {
                            tableController.onRemoveSelectedImages(points, snapshot)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.NormalTableToolbar(
    state: PicTsumuUiState,
    editorState: State<EditorSnapshot>,
    actions: TableActions,
    tableController: TableController,
    canChooseImage: Boolean,
) {
    val editorSnapshot by editorState
    val table = actions.table
    val registry = actions.registry
    val dialogScope = actions.dialogScope
    IconButton(
        onClick = { state.startSelection() },
        enabled = !editorSnapshot.isBusy && canChooseImage,
    ) {
        Icon(
            imageVector = SelectCheckBoxIcon,
            contentDescription = stringResource(Res.string.select_cells),
        )
    }
    IconButton(
        onClick = {
            val snapshot = table.detached()
            dialogScope.launch {
                if (registry.dialogConfirm(
                        Res.string.reset_table_confirmation,
                        confirmId = Res.string.reset_table,
                        confirmEnabled = { LocalDialogEditingEnabled.current },
                    )
                ) {
                    tableController.onResetTable(snapshot)
                }
            }
        },
        enabled = !editorSnapshot.isBusy && canChooseImage && table.cells.isNotEmpty(),
    ) {
        Icon(DeleteIcon, contentDescription = stringResource(Res.string.reset_table))
    }
    TextButton(
        onClick = {
            dialogScope.launch {
                try {
                    val old = tableController.picTsumuController.preferences.defaultImageSettings()
                    registry.editDefaults(
                        old,
                        { state.table },
                        !editorSnapshot.isBusy,
                    )?.let { (new, apply, snapshot) ->
                        tableController.onUpdateCellDefaults(
                            new,
                            old,
                            apply,
                            snapshot,
                        )
                    }
                } catch (ex: Throwable) {
                    if (ex is CancellationException) throw ex
                    dialogScope.launch {
                        registry.dialogOk(
                            Res.string.invalid_cell_defaults,
                            confirmId = Res.string.close,
                        )
                    }
                }
            }
        },
        enabled = !editorSnapshot.isBusy && canChooseImage,
        modifier = Modifier.weight(1f, fill = false),
        colors = ButtonDefaults.textButtonColors(
            contentColor = LocalContentColor.current,
            disabledContentColor = LocalContentColor.current.copy(alpha = 0.38f),
        ),
    ) {
        Text(
            stringResource(Res.string.cell_settings_default),
            textAlign = TextAlign.Center,
        )
    }
}
