package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.canRemoveColumn
import dev.ponkotuapps.picTsumu.common.model.canRemoveRow
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.add_image_above
import dev.ponkotuapps.picTsumu.common.resources.add_image_below
import dev.ponkotuapps.picTsumu.common.resources.add_image_left
import dev.ponkotuapps.picTsumu.common.resources.add_image_right
import dev.ponkotuapps.picTsumu.common.resources.bulk_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_merged_range
import dev.ponkotuapps.picTsumu.common.resources.cell_not_selected
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.cell_selected
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.choose_move_target
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.empty
import dev.ponkotuapps.picTsumu.common.resources.finish_selection
import dev.ponkotuapps.picTsumu.common.resources.edit_cell_defaults
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_above
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_below
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_left
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_right
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_column
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_row
import dev.ponkotuapps.picTsumu.common.resources.image
import dev.ponkotuapps.picTsumu.common.resources.image_warning_accessible
import dev.ponkotuapps.picTsumu.common.resources.image_warnings
import dev.ponkotuapps.picTsumu.common.resources.image_with_warning
import dev.ponkotuapps.picTsumu.common.resources.invalid_cell_defaults
import dev.ponkotuapps.picTsumu.common.resources.merge
import dev.ponkotuapps.picTsumu.common.resources.merge_confirmation
import dev.ponkotuapps.picTsumu.common.resources.merge_invalid
import dev.ponkotuapps.picTsumu.common.resources.merged
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.move_here
import dev.ponkotuapps.picTsumu.common.resources.move_image_above
import dev.ponkotuapps.picTsumu.common.resources.move_image_below
import dev.ponkotuapps.picTsumu.common.resources.move_image_left
import dev.ponkotuapps.picTsumu.common.resources.move_image_right
import dev.ponkotuapps.picTsumu.common.resources.move_invalid
import dev.ponkotuapps.picTsumu.common.resources.move_overwrite_confirmation
import dev.ponkotuapps.picTsumu.common.resources.processing
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.remove_image_confirmation
import dev.ponkotuapps.picTsumu.common.resources.remove_selected_confirmation
import dev.ponkotuapps.picTsumu.common.resources.reset_action
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings_confirmation
import dev.ponkotuapps.picTsumu.common.resources.reset_table
import dev.ponkotuapps.picTsumu.common.resources.reset_table_confirmation
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selected_count
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.shared_image_place
import dev.ponkotuapps.picTsumu.common.resources.stop
import dev.ponkotuapps.picTsumu.common.resources.swap
import dev.ponkotuapps.picTsumu.common.resources.swap_here
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.resources.unmerge
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.renderProgressText
import dev.ponkotuapps.picTsumu.common.ui.dialog.BulkCellSettingsDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.CellSettingsDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.NewImageDefaultsDialog
import dev.ponkotuapps.picTsumu.common.ui.icon.AddBoxIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CellMergeIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CheckIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CloseIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CropFreeIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.DeleteIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.LocationOnIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.MoreVertIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.SelectCheckBoxIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TableBusyOverlay(progress: Pair<Long, Long>?, onCancel: (() -> Unit)?) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
            .testTag("table-busy-overlay").pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator()
            Text(if (progress != null) renderProgressText(progress) else stringResource(Res.string.processing))
            if (onCancel != null) TextButton(onClick = onCancel) { Text(stringResource(Res.string.stop)) }
        }
    }
}

@Composable
internal fun TableScreen(
    state: PicTsumuUiState,
    preferences: AppPref?,
    onChooseImage: ((Int, Int) -> Unit)?,
    onRemoveImage: ((Int, Int) -> Unit)?,
    onRemoveSelectedImages: ((Set<ProjectTable.Point>, ProjectTable) -> Unit)?,
    onResetTable: ((ProjectTable) -> Unit)?,
    onCellSettings: ((Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit)?,
    onResetCellSettings: ((Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable) -> Unit)?,
    onUpdateCellDefaults: ((ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit)?,
    onPatchCellSettings: ((Set<ProjectTable.Point>, ImageSettingsPatch, ProjectTable) -> Unit)?,
    onEditGrid: ((GridEdit, Int, ProjectTable) -> Unit)?,
    onMoveCells: ((Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit)?,
    onSwapImages: ((ProjectTable.Point, ProjectTable.Point, ProjectTable) -> Unit)?,
    onMergeCells: ((Set<ProjectTable.Point>, ProjectTable) -> Unit)?,
    onUnmergeCell: ((Int, Int, ProjectTable) -> Unit)?,
    onLoadThumbnail: ((String) -> ImageBitmap?)?,
    canChooseImage: Boolean,
    sharedImagePending: Boolean,
    onImageDropTarget: (@Composable (Int, Int, Color) -> Modifier)?,
) {
    val editorSnapshot by state.snapshot.collectAsState()
    var horizontalOffset by remember { mutableFloatStateOf(0f) }
    var tableZoom by remember { mutableFloatStateOf(1f) }
    val vertical = rememberLazyListState()
    val tableKeyScope = rememberCoroutineScope()
    var tableFocused by remember { mutableStateOf(false) }
    var viewportWidth by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val table = editorSnapshot.table
    val dropHighlightColor = MaterialTheme.colorScheme.primary
    val cells = remember(table.cells) { table.cells.associateBy { it.x to it.y } }
    // Toolbar counts logical cells; the selection set contains every covered grid coordinate.
    val selectedLogicalCount = editorSnapshot.selectedCells.size - table.merges.sumOf { merge ->
        if (ProjectTable.Point(merge.left, merge.top) in editorSnapshot.selectedCells)
            (merge.right - merge.left + 1) * (merge.bottom - merge.top + 1) - 1 else 0
    }
    var selected by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var moving by remember { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    var swapping by remember { mutableStateOf<ProjectTable.Point?>(null) }
    val choosingMove = moving != null
    val choosingSwap = swapping != null
    val choosingTarget = choosingMove || choosingSwap
    val selectedImage = if (selectedLogicalCount == 1) editorSnapshot.selectedCells.firstOrNull {
        (it.x to it.y) in cells
    } else null

    fun swapTargetAllowed(x: Int, y: Int) =
        ProjectTable.Point(x, y) != swapping && (x to y) in cells

    var pendingMerge by remember { mutableStateOf<Pair<Set<ProjectTable.Point>, ProjectTable>?>(null) }
    var mergeError by remember { mutableStateOf(false) }
    var selectionMenu by remember { mutableStateOf(false) }
    var pendingMove by remember {
        mutableStateOf<Triple<Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable>?>(null)
    }
    var moveError by remember { mutableStateOf(false) }
    var bulkEditing by remember { mutableStateOf<Pair<Set<ProjectTable.Point>, ProjectTable>?>(null) }
    bulkEditing?.let { (points, snapshot) ->
        BulkCellSettingsDialog(
            points.size, enabled = !editorSnapshot.isBusy, onDismiss = { bulkEditing = null },
            onConfirm = { patch ->
                bulkEditing = null
                onPatchCellSettings?.invoke(points, patch, snapshot)
            },
        )
    }
    var removingSelection by remember { mutableStateOf<Pair<Set<ProjectTable.Point>, ProjectTable>?>(null) }
    removingSelection?.let { (points, snapshot) ->
        AlertDialog(
            onDismissRequest = { removingSelection = null },
            text = { Text(stringResource(Res.string.remove_selected_confirmation, points.size.toString())) },
            confirmButton = {
                TextButton(
                    enabled = !editorSnapshot.isBusy,
                    onClick = { removingSelection = null; onRemoveSelectedImages?.invoke(points, snapshot) },
                ) {
                    Text(stringResource(Res.string.remove))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        removingSelection = null
                    },
                ) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
    var removing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var resetCells by remember {
        mutableStateOf<Triple<Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable>?>(null)
    }
    var invalidDefaults by remember { mutableStateOf(false) }
    var editingDefaults by remember { mutableStateOf<ProjectTable.ImageSettings?>(null) }
    editingDefaults?.let { old ->
        if (onUpdateCellDefaults != null) NewImageDefaultsDialog(
            old = old, currentTable = { state.table }, enabled = !editorSnapshot.isBusy,
            onDismiss = { editingDefaults = null }, onUpdate = onUpdateCellDefaults,
        )
    }
    fun requestResetCells(points: Set<ProjectTable.Point>) {
        val actual = points.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
        if (actual.isEmpty()) return
        val defaults = runCatching { requireNotNull(preferences).defaultImageSettings() }
        defaults.fold(
            onSuccess = { resetCells = Triple(actual, it, table.detached()) },
            onFailure = { invalidDefaults = true },
        )
    }
    if (invalidDefaults) AlertDialog(
        onDismissRequest = { invalidDefaults = false },
        text = { Text(stringResource(Res.string.invalid_cell_defaults)) },
        confirmButton = {
            TextButton(onClick = {
                invalidDefaults = false
            }) { Text(stringResource(Res.string.close)) }
        },
    )
    resetCells?.let { (points, defaults, snapshot) ->
        AlertDialog(
            onDismissRequest = { resetCells = null },
            text = { Text(stringResource(Res.string.reset_cell_settings_confirmation, points.size.toString())) },
            confirmButton = {
                TextButton(
                    enabled = !editorSnapshot.isBusy,
                    onClick = { resetCells = null; onResetCellSettings?.invoke(points, defaults, snapshot) },
                ) {
                    Text(stringResource(Res.string.reset_action))
                }
            },
            dismissButton = { TextButton(onClick = { resetCells = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    var editingCell by remember { mutableStateOf<Pair<ProjectTable.Cell, ProjectTable>?>(null) }
    editingCell?.let { (cell, snapshot) ->
        val thumbnail = rememberThumbnail(cell.imageFile, onLoadThumbnail)
        CellSettingsDialog(
            cell, thumbnail, enabled = !editorSnapshot.isBusy, onDismiss = { editingCell = null },
            onConfirm = { settings ->
                editingCell = null
                onCellSettings?.invoke(cell.x, cell.y, settings, snapshot)
            },
        )
    }
    var resetting by remember { mutableStateOf<ProjectTable?>(null) }
    resetting?.let { snapshot ->
        AlertDialog(
            onDismissRequest = { resetting = null },
            text = { Text(stringResource(Res.string.reset_table_confirmation)) },
            confirmButton = {
                TextButton(
                    enabled = !editorSnapshot.isBusy,
                    onClick = {
                        resetting = null; onResetTable?.invoke(snapshot)
                    },
                ) { Text(stringResource(Res.string.reset_table)) }
            },
            dismissButton = { TextButton(onClick = { resetting = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    fun chooseDestination(x: Int, y: Int) {
        swapping?.let { source ->
            if (swapTargetAllowed(x, y)) {
                swapping = null
                onSwapImages?.invoke(source, ProjectTable.Point(x, y), table.detached())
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
                if (move.overwrittenImages.isNotEmpty()) pendingMove = request
                else {
                    moving = null; onMoveCells?.invoke(request.first, request.second, request.third)
                }
            },
            onFailure = { moveError = true },
        )
    }

    fun requestMerge() {
        val points = editorSnapshot.selectedCells.toSet()
        val snapshot = table.detached()
        runCatching { snapshot.prepareMerge(points) }.fold(
            onSuccess = { proposal ->
                if (proposal.removedImages.isNotEmpty()) pendingMerge = points to snapshot
                else onMergeCells?.invoke(points, snapshot)
            },
            onFailure = { mergeError = true },
        )
    }
    if (mergeError) AlertDialog(
        onDismissRequest = { mergeError = false },
        text = { Text(stringResource(Res.string.merge_invalid)) },
        confirmButton = { TextButton(onClick = { mergeError = false }) { Text(stringResource(Res.string.close)) } },
    )
    pendingMerge?.let { (points, snapshot) ->
        AlertDialog(
            onDismissRequest = { pendingMerge = null },
            text = { Text(stringResource(Res.string.merge_confirmation)) },
            confirmButton = {
                TextButton(
                    enabled = !editorSnapshot.isBusy,
                    onClick = {
                        pendingMerge = null; onMergeCells?.invoke(
                        points,
                        snapshot,
                    )
                    },
                ) { Text(stringResource(Res.string.merge)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingMerge = null
                    },
                ) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
    if (moveError) AlertDialog(
        onDismissRequest = { moveError = false },
        text = { Text(stringResource(Res.string.move_invalid)) },
        confirmButton = { TextButton(onClick = { moveError = false }) { Text(stringResource(Res.string.close)) } },
    )
    pendingMove?.let { request ->
        AlertDialog(
            onDismissRequest = { pendingMove = null },
            text = { Text(stringResource(Res.string.move_overwrite_confirmation)) },
            confirmButton = {
                TextButton(
                    enabled = !editorSnapshot.isBusy,
                    onClick = {
                        pendingMove = null; moving = null; onMoveCells?.invoke(
                        request.first,
                        request.second,
                        request.third,
                    )
                    },
                ) { Text(stringResource(Res.string.move)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingMove = null
                    },
                ) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
    removing?.let { (x, y) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            text = { Text(stringResource(Res.string.remove_image_confirmation)) },
            confirmButton = {
                TextButton(
                    enabled = !editorSnapshot.isBusy,
                    onClick = {
                        removing = null; onRemoveImage?.invoke(
                        x,
                        y,
                    )
                    },
                ) { Text(stringResource(Res.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    selected?.let { (x, y) ->
        val selectedCell = cells[x to y]
        AlertDialog(
            onDismissRequest = { selected = null },
            text = {
                Column(modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    if (!selectedCell?.warnings.isNullOrEmpty()) {
                        Text(stringResource(Res.string.image_warnings), style = MaterialTheme.typography.titleMedium)
                        selectedCell.warnings.forEach { Text(it) }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (selectedCell == null && onChooseImage != null) TextButton(
                        enabled = !editorSnapshot.isBusy,
                        onClick = {
                            selected = null; onChooseImage(
                            x,
                            y,
                        )
                        },
                    ) { Text(stringResource(if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image)) }
                    if (selectedCell != null && onCellSettings != null) TextButton(
                        enabled = !editorSnapshot.isBusy,
                        onClick = { selected = null; editingCell = selectedCell to table.detached() },
                    ) {
                        Text(stringResource(Res.string.cell_settings))
                    }
                    if (selectedCell != null && preferences != null && onResetCellSettings != null) TextButton(
                        enabled = !editorSnapshot.isBusy,
                        onClick = { selected = null; requestResetCells(setOf(ProjectTable.Point(x, y))) },
                    ) {
                        Text(stringResource(Res.string.reset_cell_settings))
                    }
                    if (onMoveCells != null) TextButton(
                        enabled = !editorSnapshot.isBusy,
                        onClick = { selected = null; moving = setOf(ProjectTable.Point(x, y)) },
                    ) {
                        Text(stringResource(Res.string.move))
                    }
                    if (onSwapImages != null && selectedCell != null && cells.size > 1)
                        TextButton(
                            enabled = !editorSnapshot.isBusy,
                            onClick = {
                                selected = null; swapping = ProjectTable.Point(x, y)
                            },
                        ) { Text(stringResource(Res.string.swap)) }
                    if (onUnmergeCell != null && table.merges.any { x in it.left..it.right && y in it.top..it.bottom }) TextButton(
                        enabled = !editorSnapshot.isBusy,
                        onClick = {
                            selected = null; onUnmergeCell(
                            x,
                            y,
                            table.detached(),
                        )
                        },
                    ) { Text(stringResource(Res.string.unmerge)) }
                    if (selectedCell != null && onRemoveImage != null) TextButton(
                        enabled = !editorSnapshot.isBusy,
                        onClick = { selected = null; removing = x to y },
                    ) { Text(stringResource(Res.string.remove)) }
                    if (onEditGrid != null) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        fun edit(operation: GridEdit, index: Int) {
                            selected = null; onEditGrid(operation, index, table.detached())
                        }
                        if (y > 0 && table.rows < 1024) TextButton(
                            enabled = !editorSnapshot.isBusy,
                            onClick = {
                                edit(
                                    GridEdit.INSERT_ROW,
                                    y,
                                )
                            },
                        ) { Text(stringResource(Res.string.grid_insert_above)) }
                        if (y < table.rows - 1 && table.rows < 1024) TextButton(
                            enabled = !editorSnapshot.isBusy,
                            onClick = {
                                edit(
                                    GridEdit.INSERT_ROW,
                                    y + 1,
                                )
                            },
                        ) { Text(stringResource(Res.string.grid_insert_below)) }
                        if (table.canRemoveRow(y)) TextButton(
                            enabled = !editorSnapshot.isBusy,
                            onClick = {
                                edit(
                                    GridEdit.REMOVE_ROW,
                                    y,
                                )
                            },
                        ) { Text(stringResource(Res.string.grid_remove_row)) }
                        if (x > 0 && table.columns < 1024) TextButton(
                            enabled = !editorSnapshot.isBusy,
                            onClick = {
                                edit(
                                    GridEdit.INSERT_COLUMN,
                                    x,
                                )
                            },
                        ) { Text(stringResource(Res.string.grid_insert_left)) }
                        if (x < table.columns - 1 && table.columns < 1024) TextButton(
                            enabled = !editorSnapshot.isBusy,
                            onClick = {
                                edit(
                                    GridEdit.INSERT_COLUMN,
                                    x + 1,
                                )
                            },
                        ) { Text(stringResource(Res.string.grid_insert_right)) }
                        if (table.canRemoveColumn(x)) TextButton(
                            enabled = !editorSnapshot.isBusy,
                            onClick = {
                                edit(
                                    GridEdit.REMOVE_COLUMN,
                                    x,
                                )
                            },
                        ) { Text(stringResource(Res.string.grid_remove_column)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    Column(modifier = Modifier.fillMaxSize()) {
        val toolbarColor = when {
            choosingTarget -> MaterialTheme.colorScheme.tertiaryContainer
            editorSnapshot.selecting -> MaterialTheme.colorScheme.primaryContainer
            else -> Color.Gray.copy(alpha = 0.3f)
        }
        Row(
            modifier = Modifier.fillMaxWidth().background(toolbarColor).heightIn(min = 48.dp)
                .padding(horizontal = 8.dp).testTag("table-toolbar"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (editorSnapshot.selecting && !choosingTarget) {
                IconButton(onClick = { state.endSelection() }, enabled = !editorSnapshot.isBusy && canChooseImage) {
                    Icon(CheckIcon, contentDescription = stringResource(Res.string.finish_selection))
                }
            }
            when {
                choosingTarget -> Text(
                    stringResource(Res.string.choose_move_target), style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.weight(1f, fill = false),
                )

                editorSnapshot.selecting -> Text(
                    stringResource(Res.string.selected_count, selectedLogicalCount.toString()),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (editorSnapshot.selecting && !choosingTarget) {
                val menuDescription = stringResource(Res.string.selection_actions)
                Box {
                    IconButton(onClick = { selectionMenu = true }, enabled = !editorSnapshot.isBusy && canChooseImage) {
                        Icon(MoreVertIcon, contentDescription = menuDescription)
                    }
                    DropdownMenu(expanded = selectionMenu, onDismissRequest = { selectionMenu = false }) {
                        if (onRemoveSelectedImages != null) DropdownMenuItem(
                            text = { Text(stringResource(Res.string.remove)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells },
                            onClick = {
                                selectionMenu = false
                                val points =
                                    editorSnapshot.selectedCells.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
                                removingSelection = points to table.detached()
                            },
                        )
                        if (onPatchCellSettings != null) DropdownMenuItem(
                            text = { Text(stringResource(Res.string.bulk_cell_settings)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells },
                            onClick = {
                                selectionMenu = false
                                val points =
                                    editorSnapshot.selectedCells.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
                                bulkEditing = points to table.detached()
                            },
                        )
                        if (preferences != null && onResetCellSettings != null) DropdownMenuItem(
                            text = { Text(stringResource(Res.string.reset_cell_settings)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells },
                            onClick = { selectionMenu = false; requestResetCells(editorSnapshot.selectedCells) },
                        )
                        if (onMergeCells != null) DropdownMenuItem(
                            text = { Text(stringResource(Res.string.merge)) },
                            enabled = !editorSnapshot.isBusy && selectedLogicalCount >= 2,
                            onClick = { selectionMenu = false; requestMerge() },
                        )
                        if (onMoveCells != null) DropdownMenuItem(
                            text = { Text(stringResource(Res.string.move)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.isNotEmpty(),
                            onClick = { selectionMenu = false; moving = editorSnapshot.selectedCells.toSet() },
                        )
                        if (onSwapImages != null && selectedImage != null && cells.size > 1) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.swap)) },
                                enabled = !editorSnapshot.isBusy,
                                onClick = { selectionMenu = false; swapping = selectedImage },
                            )
                        }
                    }
                }
            }
            if (choosingTarget) {
                IconButton(onClick = { moving = null; swapping = null }, enabled = !editorSnapshot.isBusy) {
                    Icon(CloseIcon, contentDescription = stringResource(Res.string.cancel))
                }
            } else if (!editorSnapshot.selecting) {
                IconButton(onClick = { state.startSelection() }, enabled = !editorSnapshot.isBusy && canChooseImage) {
                    Icon(SelectCheckBoxIcon, contentDescription = stringResource(Res.string.select_cells))
                }
                if (onResetTable != null) {
                    IconButton(
                        onClick = { resetting = table.detached() },
                        enabled = !editorSnapshot.isBusy && canChooseImage && table.cells.isNotEmpty(),
                    ) {
                        Icon(DeleteIcon, contentDescription = stringResource(Res.string.reset_table))
                    }
                }
                if (preferences != null && onUpdateCellDefaults != null) {
                    TextButton(
                        onClick = {
                            runCatching { preferences.defaultImageSettings() }.fold(
                                onSuccess = { editingDefaults = it }, onFailure = { invalidDefaults = true },
                            )
                        },
                        enabled = !editorSnapshot.isBusy && canChooseImage,
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Text(stringResource(Res.string.edit_cell_defaults), textAlign = TextAlign.Center)
                    }
                }
            }
        }
        // 選択モードでも四辺の領域を確保し、セルの座標とLazyColumnの項目番号を維持する。
        val reserveEdges = onChooseImage != null || onMoveCells != null || onSwapImages != null
        val showEdges = choosingMove || (!choosingSwap && onChooseImage != null && !editorSnapshot.selecting)
        val tileSize = (100 * tableZoom).dp
        val tilePx = with(density) { tileSize.roundToPx().coerceAtLeast(1) }
        val edgePx = if (reserveEdges) with(density) { 48.dp.roundToPx() } else 0
        val paddingPx = with(density) { 16.dp.roundToPx() }
        val geometry = tableHorizontalGeometry(table.columns, viewportWidth, tilePx, edgePx, paddingPx)
        val maxOffset = geometry.maxScrollPx
        LaunchedEffect(maxOffset) { horizontalOffset = horizontalOffset.coerceIn(0f, maxOffset) }
        val horizontalState = rememberScrollableState { delta ->
            val old = horizontalOffset
            horizontalOffset = (old - delta).coerceIn(0f, maxOffset)
            old - horizontalOffset
        }
        val scrollPx = horizontalOffset.coerceIn(0f, maxOffset).toInt()
        val visibleColumns = tableVisibleColumns(table.columns, scrollPx, viewportWidth, tilePx, geometry.firstCellPx)
        val firstColumnOffset = geometry.firstCellPx + visibleColumns.first * tilePx - scrollPx
        val afterLastOffset = geometry.firstCellPx + table.columns * tilePx - scrollPx
        val leftEdgeOffset = geometry.firstCellPx - edgePx - scrollPx
        // ジェスチャーを表全体に取り付け、通常セルと結合セルのオーバーレイの両方をスクロール可能にする。
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { viewportWidth = it.width }
                .tableScrollIndicators(vertical, table.rows, tilePx, edgePx, paddingPx, maxOffset) { horizontalOffset }
                .testTag("table-scroll-indicators")
                .onFocusChanged { tableFocused = it.isFocused }
                .then(if (tableFocused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary) else Modifier)
                .onKeyEvent { event ->
                    if (editorSnapshot.isBusy || event.type != KeyEventType.KeyDown) false else when (event.key) {
                        Key.DirectionLeft -> {
                            horizontalOffset = (horizontalOffset - tilePx).coerceIn(0f, maxOffset); true
                        }

                        Key.DirectionRight -> {
                            horizontalOffset = (horizontalOffset + tilePx).coerceIn(0f, maxOffset); true
                        }

                        Key.DirectionUp -> {
                            tableKeyScope.launch { vertical.scrollBy(-tilePx.toFloat()) }; true
                        }

                        Key.DirectionDown -> {
                            tableKeyScope.launch { vertical.scrollBy(tilePx.toFloat()) }; true
                        }

                        else -> false
                    }
                }
                .focusable()
                .scrollable(horizontalState, Orientation.Horizontal)
                .pointerInput(vertical, table.columns, edgePx, paddingPx, viewportWidth, density) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (down.type != PointerType.Touch) return@awaitEachGesture
                        var accumulatedPan = Offset.Zero
                        var accumulatedZoom = 1f
                        var dragging = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) event.changes.forEach { it.consume() }
                            val pan = event.calculatePan()
                            val scale = event.calculateZoom()
                            if (!dragging) {
                                accumulatedPan += pan
                                accumulatedZoom *= scale
                                val zoomMotion =
                                    kotlin.math.abs(1f - accumulatedZoom) * event.calculateCentroidSize(useCurrent = false)
                                dragging =
                                    accumulatedPan.getDistance() > viewConfiguration.touchSlop || zoomMotion > viewConfiguration.touchSlop
                            }
                            if (dragging) {
                                val oldZoom = tableZoom
                                val newZoom = (oldZoom * scale).coerceIn(.5f, 2.5f)
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val oldTilePx = (100.dp * oldZoom).roundToPx().coerceAtLeast(1)
                                val newTilePx = (100.dp * newZoom).roundToPx().coerceAtLeast(1)
                                val oldGeometry =
                                    tableHorizontalGeometry(table.columns, viewportWidth, oldTilePx, edgePx, paddingPx)
                                val newGeometry =
                                    tableHorizontalGeometry(table.columns, viewportWidth, newTilePx, edgePx, paddingPx)
                                if (newZoom != oldZoom && centroid.isSpecified) {
                                    horizontalOffset = tableZoomScrollOffset(
                                        horizontalOffset,
                                        centroid.x,
                                        oldTilePx,
                                        newTilePx,
                                        oldGeometry,
                                        newGeometry,
                                    )
                                    tableZoom = newZoom
                                }
                                horizontalOffset = (horizontalOffset - pan.x).coerceIn(0f, newGeometry.maxScrollPx)
                                vertical.dispatchRawDelta(-pan.y)
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(maxOffset, vertical) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (down.type != PointerType.Mouse || !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
                        val started = awaitTouchSlopOrCancellation(down.id) { change, beyond ->
                            horizontalOffset = (horizontalOffset - beyond.x).coerceIn(0f, maxOffset)
                            vertical.dispatchRawDelta(-beyond.y)
                            change.consume()
                        }
                        if (started != null) drag(started.id) { change ->
                            val movement = change.positionChange()
                            horizontalOffset = (horizontalOffset - movement.x).coerceIn(0f, maxOffset)
                            vertical.dispatchRawDelta(-movement.y)
                            change.consume()
                        }
                    }
                },
        ) {
            LazyColumn(
                state = vertical, contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxSize().testTag("table-viewport"),
            ) {
                if (reserveEdges) item {
                    Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds()) {
                        if (showEdges) Row(
                            Modifier.offset { IntOffset(firstColumnOffset, 0) }
                                .wrapContentWidth(Alignment.Start, unbounded = true),
                        ) {
                            for (x in visibleColumns) {
                                val description =
                                    stringResource(
                                        if (choosingMove) Res.string.move_image_above else Res.string.add_image_above,
                                        (x + 1).toString(),
                                    )
                                TextButton(
                                    onClick = {
                                        if (choosingMove) chooseDestination(x, -1) else onChooseImage?.invoke(
                                            x,
                                            -1,
                                        )
                                    }, enabled = canChooseImage && !editorSnapshot.isBusy,
                                    modifier = Modifier.width(tileSize).height(48.dp)
                                        .semantics { contentDescription = description }
                                        .then(
                                            if (!choosingMove && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(
                                                x,
                                                -1,
                                                dropHighlightColor,
                                            ) ?: Modifier else Modifier,
                                        ),
                                ) { Icon(if (choosingMove) LocationOnIcon else AddBoxIcon, contentDescription = null) }
                            }
                        }
                    }
                }
                items((0 until table.rows).toList()) { y ->
                    val leftDescription =
                        stringResource(
                            if (choosingMove) Res.string.move_image_left else Res.string.add_image_left,
                            (y + 1).toString(),
                        )
                    val rightDescription =
                        stringResource(
                            if (choosingMove) Res.string.move_image_right else Res.string.add_image_right,
                            (y + 1).toString(),
                        )
                    Box(Modifier.fillMaxWidth().height(tileSize).clipToBounds()) {
                        if (showEdges && leftEdgeOffset + edgePx > 0 && leftEdgeOffset < viewportWidth) TextButton(
                            onClick = { if (choosingMove) chooseDestination(-1, y) else onChooseImage?.invoke(-1, y) },
                            enabled = canChooseImage && !editorSnapshot.isBusy,
                            modifier = Modifier.offset { IntOffset(leftEdgeOffset, 0) }.width(48.dp).height(tileSize)
                                .semantics { contentDescription = leftDescription }
                                .then(
                                    if (!choosingMove && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(
                                        -1,
                                        y,
                                        dropHighlightColor,
                                    ) ?: Modifier else Modifier,
                                ), contentPadding = PaddingValues(0.dp),
                        ) { Icon(if (choosingMove) LocationOnIcon else AddBoxIcon, contentDescription = null) }
                        Row(
                            Modifier.offset { IntOffset(firstColumnOffset, 0) }
                                .wrapContentWidth(Alignment.Start, unbounded = true),
                        ) {
                            for (x in visibleColumns) {
                                // The merged region is rendered and hit-tested once, above these lazy row slots.
                                if (table.merges.any { x in it.left..it.right && y in it.top..it.bottom }) {
                                    Spacer(Modifier.size(tileSize))
                                    continue
                                }
                                val cell = cells[x to y]
                                val isSelected = ProjectTable.Point(x, y) in editorSnapshot.selectedCells
                                val selectionDescription =
                                    stringResource(if (isSelected) Res.string.cell_selected else Res.string.cell_not_selected)
                                val cellDescription =
                                    stringResource(Res.string.cell_position, (y + 1).toString(), (x + 1).toString())
                                val borderColor =
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                Box(
                                    Modifier.size(tileSize).border(if (isSelected) 3.dp else 1.dp, borderColor),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (choosingTarget) {
                                        if (cell != null) Box(
                                            Modifier.fillMaxSize().alpha(0.5f)
                                                .clearAndSetSemantics {},
                                        ) {
                                            CellThumbnail(cell, onLoadThumbnail)
                                        }
                                        if (!choosingSwap || swapTargetAllowed(x, y)) {
                                            val targetDescription = cellDescription + ". " + stringResource(
                                                if (choosingSwap) Res.string.swap_here else Res.string.move_here,
                                            )
                                            IconButton(
                                                onClick = { chooseDestination(x, y) },
                                                enabled = canChooseImage && !editorSnapshot.isBusy,
                                                modifier = Modifier.fillMaxSize()
                                                    .semantics { contentDescription = targetDescription },
                                            ) {
                                                Icon(LocationOnIcon, contentDescription = null)
                                            }
                                        }
                                    } else if (editorSnapshot.selecting) {
                                        Box(
                                            Modifier.fillMaxSize().cellFocusIndicator().combinedClickable(
                                                enabled = canChooseImage && !editorSnapshot.isBusy,
                                                onClick = { state.toggleSelection(x, y) },
                                                onLongClick = { state.toggleSelection(x, y) },
                                            )
                                                .semantics {
                                                    contentDescription = cellDescription; this.selected =
                                                    isSelected; stateDescription = selectionDescription
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (cell != null) CellThumbnail(cell, onLoadThumbnail)
                                            else Icon(
                                                CropFreeIcon,
                                                contentDescription = stringResource(Res.string.empty),
                                            )
                                        }
                                    } else if (onChooseImage != null || onRemoveImage != null || onMoveCells != null || onSwapImages != null) {
                                        val actionDescription = if (cell == null && onChooseImage != null)
                                            cellDescription + ". " + stringResource(if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image)
                                        else cellDescription
                                        Box(
                                            Modifier.fillMaxSize().cellFocusIndicator()
                                                .semantics { contentDescription = actionDescription }
                                                .then(
                                                    if (cell == null && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(
                                                        x,
                                                        y,
                                                        dropHighlightColor,
                                                    ) ?: Modifier else Modifier,
                                                )
                                                .cellMenuOnSecondaryClick(canChooseImage && !editorSnapshot.isBusy) {
                                                    selected = x to y
                                                }
                                                .combinedClickable(
                                                    enabled = canChooseImage && !editorSnapshot.isBusy,
                                                    onClick = {
                                                        if (cell == null) onChooseImage?.invoke(
                                                            x,
                                                            y,
                                                        ) else selected = x to y
                                                    },
                                                    onLongClick = { selected = x to y },
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (cell != null) CellThumbnail(cell, onLoadThumbnail)
                                            else Icon(
                                                AddBoxIcon,
                                                contentDescription = null,
                                                tint = if (canChooseImage && !editorSnapshot.isBusy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                    alpha = 0.38f,
                                                ),
                                            )
                                        }
                                    } else {
                                        Text(
                                            if (cell == null) stringResource(Res.string.empty) else
                                                stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_with_warning),
                                            modifier = Modifier.padding(8.dp),
                                        )
                                    }
                                }
                            }
                        }
                        if (showEdges && afterLastOffset + edgePx > 0 && afterLastOffset < viewportWidth) TextButton(
                            onClick = {
                                if (choosingMove) chooseDestination(
                                    table.columns,
                                    y,
                                ) else onChooseImage?.invoke(table.columns, y)
                            },
                            enabled = canChooseImage && !editorSnapshot.isBusy,
                            modifier = Modifier.offset { IntOffset(afterLastOffset, 0) }.width(48.dp).height(tileSize)
                                .semantics { contentDescription = rightDescription }
                                .then(
                                    if (!choosingMove && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(
                                        table.columns,
                                        y,
                                        dropHighlightColor,
                                    ) ?: Modifier else Modifier,
                                ), contentPadding = PaddingValues(0.dp),
                        ) { Icon(if (choosingMove) LocationOnIcon else AddBoxIcon, contentDescription = null) }
                    }
                }
                if (reserveEdges) item {
                    Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds()) {
                        if (showEdges) Row(
                            Modifier.offset { IntOffset(firstColumnOffset, 0) }
                                .wrapContentWidth(Alignment.Start, unbounded = true),
                        ) {
                            for (x in visibleColumns) {
                                val description =
                                    stringResource(
                                        if (choosingMove) Res.string.move_image_below else Res.string.add_image_below,
                                        (x + 1).toString(),
                                    )
                                TextButton(
                                    onClick = {
                                        if (choosingMove) chooseDestination(
                                            x,
                                            table.rows,
                                        ) else onChooseImage?.invoke(x, table.rows)
                                    }, enabled = canChooseImage && !editorSnapshot.isBusy,
                                    modifier = Modifier.width(tileSize).height(48.dp)
                                        .semantics { contentDescription = description }
                                        .then(
                                            if (!choosingMove && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(
                                                x,
                                                table.rows,
                                                dropHighlightColor,
                                            ) ?: Modifier else Modifier,
                                        ),
                                ) { Icon(if (choosingMove) LocationOnIcon else AddBoxIcon, contentDescription = null) }
                            }
                        }
                    }
                }
            }
            // LazyColumnの実測行座標から結合領域の可視矩形を求める。
            // 代表行が画面外でも、可視部分は単一の操作対象として残る。
            if (table.merges.isNotEmpty()) {
                val leadingItems = if (reserveEdges) 1 else 0
                val rowGeometry by remember(vertical, leadingItems, table.rows, tilePx) {
                    derivedStateOf {
                        val layout = vertical.layoutInfo
                        val anchor =
                            layout.visibleItemsInfo.firstOrNull { it.index in leadingItems until leadingItems + table.rows }
                        anchor?.let {
                            (it.offset - layout.viewportStartOffset - (it.index - leadingItems) * tilePx) to layout.viewportSize.height
                        }
                    }
                }
                rowGeometry?.let { (rowOrigin, viewportHeight) ->
                    val columnOrigin = geometry.firstCellPx - scrollPx
                    for (merge in table.merges) {
                        val bounds = mergedViewportBounds(
                            merge, columnOrigin, rowOrigin, tilePx,
                            viewportWidth, viewportHeight,
                        ) ?: continue
                        key(merge) {
                            val point = ProjectTable.Point(merge.left, merge.top)
                            val cell = cells[merge.left to merge.top]
                            val enabled = canChooseImage && !editorSnapshot.isBusy
                            val normalClick: () -> Unit = {
                                if (cell == null) onChooseImage?.invoke(point.x, point.y) else selected =
                                    point.x to point.y
                            }
                            val openMenu = { selected = point.x to point.y }
                            MergedTableCell(
                                merge = merge,
                                bounds = bounds,
                                cell = cell,
                                isSelected = point in editorSnapshot.selectedCells,
                                selecting = editorSnapshot.selecting,
                                moving = choosingTarget,
                                swapping = choosingSwap,
                                targetAllowed = !choosingSwap || swapTargetAllowed(point.x, point.y),
                                enabled = enabled,
                                interactive = onChooseImage != null || onRemoveImage != null || onMoveCells != null || onSwapImages != null,
                                canPick = onChooseImage != null,
                                sharedImagePending = sharedImagePending,
                                onLoadThumbnail = onLoadThumbnail,
                                dropTarget = if (!choosingTarget && !editorSnapshot.selecting && enabled && cell == null)
                                    onImageDropTarget?.invoke(point.x, point.y, dropHighlightColor)
                                        ?: Modifier else Modifier,
                                wheelScroll = Modifier.scrollable(
                                    vertical,
                                    Orientation.Vertical,
                                    reverseDirection = true,
                                ),
                                onClick = when {
                                    choosingTarget -> {
                                        { chooseDestination(point.x, point.y) }
                                    }

                                    editorSnapshot.selecting -> {
                                        { state.toggleSelection(point.x, point.y) }
                                    }

                                    else -> normalClick
                                },
                                onLongClick = if (editorSnapshot.selecting) {
                                    { state.toggleSelection(point.x, point.y) }
                                } else openMenu,
                            )
                        }
                    }
                }
            }

        }
    }
}

/** 右クリックを通常のタップ・長押しから分離してセルメニューを開く。 */
@Composable
private fun Modifier.cellMenuOnSecondaryClick(enabled: Boolean, onMenu: () -> Unit): Modifier {
    val currentMenu by rememberUpdatedState(onMenu)
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            val press = awaitPointerEvent(PointerEventPass.Initial)
            if (press.type != PointerEventType.Press || !press.buttons.isSecondaryPressed ||
                press.buttons.isPrimaryPressed
            ) return@awaitEachGesture
            val down = press.changes.firstOrNull { it.type == PointerType.Mouse && !it.isConsumed }
                ?: return@awaitEachGesture
            down.consume()
            var click = true
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val position = change.position
                if (change.isConsumed || (position - down.position).getDistance() > viewConfiguration.touchSlop ||
                    position.x !in 0f..size.width.toFloat() || position.y !in 0f..size.height.toFloat() ||
                    event.buttons.isPrimaryPressed
                ) click = false
                change.consume()
                if (!event.buttons.isSecondaryPressed) {
                    if (click && event.type == PointerEventType.Release) currentMenu()
                    break
                }
            } while (true)
        }
    }
}

/** セルのフォーカスを選択枠の内側に表示する。 */
@Composable
private fun Modifier.cellFocusIndicator(): Modifier {
    var focused by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.tertiary
    return onFocusChanged { focused = it.isFocused }.drawWithContent {
        drawContent()
        if (focused) {
            val inset = 5.dp.toPx()
            val width = (size.width - inset * 2).coerceAtLeast(0f)
            val height = (size.height - inset * 2).coerceAtLeast(0f)
            drawRect(color, topLeft = Offset(inset, inset), size = Size(width, height), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun CellThumbnail(cell: ProjectTable.Cell, loader: ((String) -> ImageBitmap?)?) {
    val bitmap = rememberThumbnail(cell.imageFile, loader)
    Box(modifier = Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
        val label = stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_with_warning)
        val accessibleLabel =
            stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_warning_accessible)
        if (bitmap != null) Image(
            bitmap,
            contentDescription = accessibleLabel,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
        )
        else Text(
            label,
            modifier = Modifier.semantics { contentDescription = accessibleLabel },
            textAlign = TextAlign.Center,
        )
        if (bitmap != null && cell.warnings.isNotEmpty()) Text(
            "⚠",
            modifier = Modifier.align(Alignment.TopEnd),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun rememberThumbnail(imageFile: String, loader: ((String) -> ImageBitmap?)?): ImageBitmap? {
    val currentLoader by rememberUpdatedState(loader)
    val bitmap by produceState<ImageBitmap?>(null, imageFile) {
        value = withContext(Dispatchers.IO) { loadThumbnailSafely(load = { currentLoader?.invoke(imageFile) }) }
    }
    return bitmap
}

/** 結合セルは可視矩形に一つだけ配置し、サムネイル・枠・アイコンを全体座標で描画する。 */
@Composable
private fun MergedTableCell(
    merge: ProjectTable.Merge,
    bounds: MergedViewportBounds,
    cell: ProjectTable.Cell?,
    isSelected: Boolean,
    selecting: Boolean,
    moving: Boolean,
    swapping: Boolean,
    targetAllowed: Boolean,
    enabled: Boolean,
    interactive: Boolean,
    canPick: Boolean,
    sharedImagePending: Boolean,
    onLoadThumbnail: ((String) -> ImageBitmap?)?,
    dropTarget: Modifier,
    wheelScroll: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val density = LocalDensity.current
    val full = bounds.full
    val visible = bounds.visible
    val origin = Offset((full.left - visible.left).toFloat(), (full.top - visible.top).toFloat())
    val centerOffset = IntOffset(
        (full.left + full.right - visible.left - visible.right) / 2,
        (full.top + full.bottom - visible.top - visible.bottom) / 2,
    )
    val centerVisible =
        full.center.x in visible.left until visible.right && full.center.y in visible.top until visible.bottom
    val position = stringResource(Res.string.cell_position, (merge.top + 1).toString(), (merge.left + 1).toString())
    val range = stringResource(
        Res.string.cell_merged_range, (merge.top + 1).toString(), (merge.bottom + 1).toString(),
        (merge.left + 1).toString(), (merge.right + 1).toString(),
    )
    val description = "$position. $range"
    val actionDescription = when {
        moving && targetAllowed -> description + ". " + stringResource(if (swapping) Res.string.swap_here else Res.string.move_here)
        moving -> description
        !selecting && cell == null && canPick -> description + ". " +
            stringResource(if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image)

        else -> description
    }
    val selectionDescription =
        stringResource(if (isSelected) Res.string.cell_selected else Res.string.cell_not_selected)
    val imageLabel = if (cell == null) stringResource(Res.string.merged)
    else stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_warning_accessible)
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val contentModifier = when {
        moving -> if (targetAllowed) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier
        selecting -> Modifier.cellFocusIndicator()
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)

        interactive -> Modifier.cellFocusIndicator().then(dropTarget).cellMenuOnSecondaryClick(enabled, onLongClick)
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)

        else -> Modifier
    }
    Box(
        Modifier.offset { IntOffset(visible.left, visible.top) }
            .size(with(density) { visible.width.toDp() }, with(density) { visible.height.toDp() })
            .clipToBounds().drawBehind {
                val stroke = (if (isSelected) 3.dp else 1.dp).toPx()
                drawRect(
                    borderColor, topLeft = origin + Offset(stroke / 2, stroke / 2),
                    size = Size((full.width - stroke).coerceAtLeast(0f), (full.height - stroke).coerceAtLeast(0f)),
                    style = Stroke(stroke),
                )
            }.then(wheelScroll).then(contentModifier).semantics {
                contentDescription = actionDescription
                if (!moving) contentDescription = listOf(actionDescription, imageLabel).joinToString(". ")
                if (selecting && !moving) {
                    selected = isSelected
                    stateDescription = selectionDescription
                }
            },
    ) {
        if (cell != null) {
            val bitmap = rememberThumbnail(cell.imageFile, onLoadThumbnail)
            Box(Modifier.fillMaxSize().then(if (moving) Modifier.alpha(0.5f) else Modifier).clearAndSetSemantics {}) {
                if (bitmap != null) {
                    Canvas(Modifier.fillMaxSize()) {
                        val padding = 4.dp.toPx()
                        val scale = minOf(
                            (full.width - padding * 2) / bitmap.width,
                            (full.height - padding * 2) / bitmap.height,
                        )
                        val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
                        val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
                        drawImage(
                            bitmap,
                            dstOffset = IntOffset(
                                origin.x.toInt() + (full.width - width) / 2,
                                origin.y.toInt() + (full.height - height) / 2,
                            ),
                            dstSize = IntSize(width, height),
                        )
                    }
                    if (cell.warnings.isNotEmpty() && full.right <= visible.right && full.top >= visible.top)
                        Text(
                            "⚠",
                            Modifier.align(Alignment.TopEnd).padding(4.dp),
                            color = MaterialTheme.colorScheme.error,
                        )
                } else if (centerVisible) {
                    Text(
                        imageLabel,
                        Modifier.align(Alignment.Center).offset { centerOffset },
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (centerVisible) {
            val icon = when {
                moving -> if (targetAllowed) LocationOnIcon else null
                cell != null -> null
                selecting -> CellMergeIcon
                interactive -> AddBoxIcon
                else -> null
            }
            icon?.let {
                Icon(
                    it, contentDescription = null, modifier = Modifier.align(Alignment.Center).offset { centerOffset },
                    tint = if (enabled) {
                        if (moving || selecting) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary
                    } else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                )
            }
        }
    }
}
