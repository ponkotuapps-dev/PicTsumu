package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.model.TableDestinationRegion
import dev.ponkotuapps.picTsumu.common.model.TableMoveSelection
import dev.ponkotuapps.picTsumu.common.model.TableSelection
import dev.ponkotuapps.picTsumu.common.model.TableSwapSelection
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareMoveSelection
import dev.ponkotuapps.picTsumu.common.model.prepareSwapSelection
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
import dev.ponkotuapps.picTsumu.common.ui.dialog.AxisAction
import dev.ponkotuapps.picTsumu.common.ui.dialog.CellMenuAction
import dev.ponkotuapps.picTsumu.common.ui.dialog.chooseCellAction
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogOk
import dev.ponkotuapps.picTsumu.common.ui.dialog.editAxis
import dev.ponkotuapps.picTsumu.common.ui.dialog.editCell
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class DestinationProposal(
    val anchor: ProjectTable.Point,
    val regions: List<TableDestinationRegion>,
)

/** Table mode and dialog actions share the remembered move/swap selections. */
internal class TableActions(
    private val editorState: State<EditorSnapshot>,
    val table: ProjectTable,
    val cells: Map<Pair<Int, Int>, ProjectTable.Cell>,
    private val tableController: TableController,
    private val sharedImagePending: Boolean,
    val registry: ContentRegistry,
    val dialogScope: CoroutineScope,
    movingState: MutableState<Set<ProjectTable.Point>?>,
    swappingState: MutableState<Set<ProjectTable.Point>?>,
    previewTargetState: MutableState<DestinationProposal?>,
    private val moveSelection: TableMoveSelection?,
    val swapSelection: TableSwapSelection?,
    val selectedLogicalCount: Int,
) {
    private val editorSnapshot get() = editorState.value
    var moving by movingState
    var swapping by swappingState
    private var previewTarget by previewTargetState
    val destinationRegions get() = previewTarget?.regions.orEmpty()
    val sourceSelection = (moving ?: swapping)?.let { TableSelection(it, table.merges) }
    val canConfirm get() = previewTarget != null
    val choosingMove = moving != null
    val choosingSwap = swapping != null
    val choosingTarget = choosingMove || choosingSwap
    val canSwapSelection = selectedLogicalCount > 0 && table.cells.isNotEmpty()

    fun targetAllowed(x: Int, y: Int): Boolean {
        val target = ProjectTable.Point(x, y)
        return when {
            choosingSwap -> swapSelection?.isTargetAllowed(target) == true
            choosingMove -> moveSelection?.isTargetAllowed(target) == true
            else -> true
        }
    }

    fun isSource(point: ProjectTable.Point) = sourceSelection?.isSelected(point.x, point.y) == true

    fun requestResetCells(points: Set<ProjectTable.Point>) {
        val actual = points.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
        if (actual.isEmpty()) return
        val defaults = runCatching { tableController.picTsumuController.preferences.defaultImageSettings() }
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
                        tableController.onResetCellSettings(actual, value, snapshot)
                    }
                },
                onFailure = { registry.dialogOk(Res.string.invalid_cell_defaults, confirmId = Res.string.close) },
            )
        }
    }

    fun chooseDestination(x: Int, y: Int) {
        val target = ProjectTable.Point(x, y)
        if (choosingSwap) {
            if (targetAllowed(x, y)) {
                previewTarget = DestinationProposal(target, checkNotNull(swapSelection).destinationRegions(target))
            }
        } else {
            val selection = moveSelection ?: return
            if (!selection.isTargetAllowed(target)) return
            runCatching { selection.plan(target).destinationRegions() }.fold(
                onSuccess = { previewTarget = DestinationProposal(target, it) },
                onFailure = {
                    dialogScope.launch { registry.dialogOk(Res.string.move_invalid, confirmId = Res.string.close) }
                },
            )
        }
    }

    fun confirmDestination() {
        if (editorSnapshot.isBusy) return
        val target = previewTarget?.anchor ?: return
        val (x, y) = target
        swapping?.let { source ->
            if (targetAllowed(x, y)) {
                swapping = null
                tableController.onSwapImages(source, ProjectTable.Point(x, y), table.detached())
            }
            return
        }
        val points = moving ?: return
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
                            tableController.onMoveCells(request.first, request.second, request.third)
                        }
                    }
                } else {
                    moving = null
                    tableController.onMoveCells(request.first, request.second, request.third)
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
                            tableController.onMergeCells(points, snapshot)
                        }
                    }
                } else {
                    tableController.onMergeCells(points, snapshot)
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

    fun openAxisSettings(row: Boolean, index: Int) {
        dialogScope.launch {
            val snapshot = table.detached()
            when (val action = registry.editAxis(snapshot, row, index)) {
                is AxisAction.Size -> tableController.onAxisSize(row, index, action.size, snapshot)
                is AxisAction.Grid -> tableController.onEditGrid(action.operation, action.index, snapshot)
                null -> Unit
            }
        }
    }

    fun openCellMenu(x: Int, y: Int) {
        dialogScope.launch {
            val snapshot = table.detached()
            when (
                val action = registry.chooseCellAction(
                    x to y,
                    snapshot,
                    !editorSnapshot.isBusy,
                    true,
                    sharedImagePending,
                )
            ) {
                CellMenuAction.Choose -> tableController.onChooseImage(x, y)
                is CellMenuAction.Edit -> registry.editCell(
                    action.cell to action.table,
                    tableController::onLoadThumbnail,
                    !editorSnapshot.isBusy,
                )?.let {
                    tableController.onCellSettings(action.cell.x, action.cell.y, it, action.table)
                }

                is CellMenuAction.Reset -> requestResetCells(action.points)
                is CellMenuAction.Move -> moving = action.points
                is CellMenuAction.Swap -> swapping = action.points
                is CellMenuAction.Unmerge -> tableController.onUnmergeCell(action.x, action.y, action.table)
                CellMenuAction.Remove -> if (registry.dialogConfirm(
                        Res.string.remove_image_confirmation,
                        confirmId = Res.string.remove,
                        confirmEnabled = { LocalDialogEditingEnabled.current },
                    )
                ) {
                    tableController.onRemoveImage(x, y)
                }

                null -> Unit
            }
        }
    }
}

@Composable
internal fun rememberTableActions(
    editorState: State<EditorSnapshot>,
    tableController: TableController,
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
    val movingState = remember(table.revision) { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    val swappingState = remember(table.revision) { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    val swapping by swappingState
    val swapSelection = remember(table, swapping) { swapping?.let { table.prepareSwapSelection(it) } }
    val moving by movingState
    val moveSelection = remember(table, moving) { moving?.let { table.prepareMoveSelection(it) } }
    val previewTargetState = remember(table.revision, moving, swapping) { mutableStateOf<DestinationProposal?>(null) }
    val registry = dialogRegistry(!editorSnapshot.isBusy)
    val scope = dialogScope()
    return remember(
        editorState,
        table,
        cells,
        tableController,
        sharedImagePending,
        registry,
        scope,
        movingState,
        moving,
        swappingState,
        swapping,
        previewTargetState,
        moveSelection,
        swapSelection,
        selectedLogicalCount,
    ) {
        TableActions(
            editorState,
            table,
            cells,
            tableController,
            sharedImagePending,
            registry,
            scope,
            movingState,
            swappingState,
            previewTargetState,
            moveSelection,
            swapSelection,
            selectedLogicalCount,
        )
    }
}
