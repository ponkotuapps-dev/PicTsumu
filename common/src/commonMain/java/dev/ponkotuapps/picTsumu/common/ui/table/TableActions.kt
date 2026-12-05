package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableSwapSelection
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareSwapSelection
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.invalid_cell_defaults
import dev.ponkotuapps.picTsumu.common.resources.merge
import dev.ponkotuapps.picTsumu.common.resources.merge_confirmation
import dev.ponkotuapps.picTsumu.common.resources.merge_invalid
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.move_invalid
import dev.ponkotuapps.picTsumu.common.resources.move_overwrite_confirmation
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.remove_image_confirmation
import dev.ponkotuapps.picTsumu.common.resources.reset_action
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings_confirmation
import dev.ponkotuapps.picTsumu.common.ui.ContentRegistry
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.dialog.CellMenuAction
import dev.ponkotuapps.picTsumu.common.ui.dialog.chooseCellAction
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogOk
import dev.ponkotuapps.picTsumu.common.ui.dialog.editCell
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Table mode and dialog actions share the remembered move/swap selections. */
internal class TableActions(
    private val editorState: State<EditorSnapshot>,
    val table: ProjectTable,
    val cells: Map<Pair<Int, Int>, ProjectTable.Cell>,
    private val preferences: AppPref?,
    private val callbacks: TableScreenCallbacks,
    private val sharedImagePending: Boolean,
    val registry: ContentRegistry,
    val dialogScope: CoroutineScope,
    movingState: MutableState<Set<ProjectTable.Point>?>,
    swappingState: MutableState<Set<ProjectTable.Point>?>,
    previewTargetState: MutableState<ProjectTable.Point?>,
    val swapSelection: TableSwapSelection?,
    val selectedLogicalCount: Int,
) {
    private val editorSnapshot get() = editorState.value
    var moving by movingState
    var swapping by swappingState
    private var previewTarget by previewTargetState
    val choosingMove = moving != null
    val choosingSwap = swapping != null
    val choosingTarget = choosingMove || choosingSwap
    val canSwapSelection = selectedLogicalCount > 0 && table.cells.isNotEmpty()

    fun isSwapPreview(point: ProjectTable.Point) =
        previewTarget?.let { swapSelection?.containsTarget(it, point) } == true

    fun swapTargetAllowed(x: Int, y: Int) =
        swapSelection?.isTargetAllowed(ProjectTable.Point(x, y)) == true

    fun updateSwapPreview(point: ProjectTable.Point, active: Boolean) {
        if (active) {
            previewTarget = point
        } else if (previewTarget == point) previewTarget = null
    }

    fun requestResetCells(points: Set<ProjectTable.Point>) {
        val actual = points.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
        if (actual.isEmpty()) return
        val defaults = runCatching { requireNotNull(preferences).defaultImageSettings() }
        dialogScope.launch {
            defaults.fold(
                onSuccess = { value ->
                    val snapshot = table.detached()
                    if (registry.dialogConfirm(
                            Res.string.reset_cell_settings_confirmation,
                            actual.size.toString(),
                            confirmId = Res.string.reset_action,
                            confirmEnabled = { LocalDialogEditingEnabled.current },
                        )
                    ) {
                        callbacks.onResetCellSettings(actual, value, snapshot)
                    }
                },
                onFailure = { registry.dialogOk(Res.string.invalid_cell_defaults, confirmId = Res.string.close) },
            )
        }
    }

    fun chooseDestination(x: Int, y: Int) {
        swapping?.let { source ->
            if (swapTargetAllowed(x, y)) {
                swapping = null
                callbacks.onSwapImages(source, ProjectTable.Point(x, y), table.detached())
            }
            return
        }
        val points = moving ?: return
        val target = ProjectTable.Point(x, y)
        val snapshot = table.detached()
        val result = runCatching { snapshot.prepareMove(points, target) }
        result.fold(
            onSuccess = { move ->
                val request = Triple(points, target, snapshot)
                if (move.overwrittenImages.isNotEmpty()) {
                    dialogScope.launch {
                        if (registry.dialogConfirm(
                                Res.string.move_overwrite_confirmation,
                                confirmId = Res.string.move,
                                confirmEnabled = { LocalDialogEditingEnabled.current },
                            )
                        ) {
                            moving = null
                            callbacks.onMoveCells(request.first, request.second, request.third)
                        }
                    }
                } else {
                    moving = null
                    callbacks.onMoveCells(request.first, request.second, request.third)
                }
            },
            onFailure = {
                dialogScope.launch {
                    registry.dialogOk(
                        Res.string.move_invalid,
                        confirmId = Res.string.close,
                    )
                }
            },
        )
    }

    fun requestMerge() {
        val points = editorSnapshot.selectedCells.toSet()
        val snapshot = table.detached()
        runCatching { snapshot.prepareMerge(points) }.fold(
            onSuccess = { proposal ->
                if (proposal.removedImages.isNotEmpty()) {
                    dialogScope.launch {
                        if (registry.dialogConfirm(
                                Res.string.merge_confirmation,
                                confirmId = Res.string.merge,
                                confirmEnabled = { LocalDialogEditingEnabled.current },
                            )
                        ) {
                            callbacks.onMergeCells(points, snapshot)
                        }
                    }
                } else {
                    callbacks.onMergeCells(points, snapshot)
                }
            },
            onFailure = {
                dialogScope.launch {
                    registry.dialogOk(
                        Res.string.merge_invalid,
                        confirmId = Res.string.close,
                    )
                }
            },
        )
    }

    fun openCellMenu(x: Int, y: Int) {
        dialogScope.launch {
            val snapshot = table.detached()
            when (
                val action = registry.chooseCellAction(
                    x to y,
                    snapshot,
                    !editorSnapshot.isBusy,
                    preferences != null,
                    sharedImagePending,
                )
            ) {
                CellMenuAction.Choose -> callbacks.onChooseImage(x, y)
                is CellMenuAction.Edit -> registry.editCell(
                    action.cell to action.table,
                    callbacks.onLoadThumbnail,
                    !editorSnapshot.isBusy,
                )?.let {
                    callbacks.onCellSettings(action.cell.x, action.cell.y, it, action.table)
                }

                is CellMenuAction.Reset -> requestResetCells(action.points)
                is CellMenuAction.Move -> moving = action.points
                is CellMenuAction.Swap -> swapping = action.points
                is CellMenuAction.Unmerge -> callbacks.onUnmergeCell(action.x, action.y, action.table)
                CellMenuAction.Remove -> if (registry.dialogConfirm(
                        Res.string.remove_image_confirmation,
                        confirmId = Res.string.remove,
                        confirmEnabled = { LocalDialogEditingEnabled.current },
                    )
                ) {
                    callbacks.onRemoveImage(x, y)
                }

                is CellMenuAction.Grid -> callbacks.onEditGrid(action.operation, action.index, action.table)
                null -> Unit
            }
        }
    }
}

@Composable
internal fun rememberTableActions(
    editorState: State<EditorSnapshot>,
    preferences: AppPref?,
    callbacks: TableScreenCallbacks,
    sharedImagePending: Boolean,
): TableActions {
    val editorSnapshot by editorState
    val table = editorSnapshot.table
    val cells = remember(table.cells) { table.cells.associateBy { it.x to it.y } }
    // Toolbar counts logical cells; the selection set contains every covered grid coordinate.
    val selectedLogicalCount = editorSnapshot.selectedCells.size - table.merges.sumOf { merge ->
        if (ProjectTable.Point(merge.left, merge.top) in editorSnapshot.selectedCells) {
            (merge.right - merge.left + 1) * (merge.bottom - merge.top + 1) - 1
        } else {
            0
        }
    }
    val movingState = remember { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    val swappingState = remember(table.revision) { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    val swapping by swappingState
    val swapSelection = remember(table, swapping) { swapping?.let { table.prepareSwapSelection(it) } }
    val previewTargetState = remember(swapping) { mutableStateOf<ProjectTable.Point?>(null) }
    val registry = dialogRegistry(!editorSnapshot.isBusy)
    val scope = dialogScope()
    val moving by movingState
    return remember(
        editorState,
        table,
        cells,
        preferences,
        callbacks,
        sharedImagePending,
        registry,
        scope,
        movingState,
        moving,
        swappingState,
        swapping,
        previewTargetState,
        swapSelection,
        selectedLogicalCount,
    ) {
        TableActions(
            editorState,
            table,
            cells,
            preferences,
            callbacks,
            sharedImagePending,
            registry,
            scope,
            movingState,
            swappingState,
            previewTargetState,
            swapSelection,
            selectedLogicalCount,
        )
    }
}
