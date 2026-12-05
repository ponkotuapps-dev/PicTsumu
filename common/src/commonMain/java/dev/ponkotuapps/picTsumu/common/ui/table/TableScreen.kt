package dev.ponkotuapps.picTsumu.common.ui.table

import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.resources.merge_invalid
import dev.ponkotuapps.picTsumu.common.resources.move_invalid
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.invalid_cell_defaults
import dev.ponkotuapps.picTsumu.common.resources.reset_table_confirmation
import dev.ponkotuapps.picTsumu.common.resources.remove_selected_confirmation
import dev.ponkotuapps.picTsumu.common.resources.remove_image_confirmation
import dev.ponkotuapps.picTsumu.common.resources.merge_confirmation
import dev.ponkotuapps.picTsumu.common.resources.move_overwrite_confirmation
import dev.ponkotuapps.picTsumu.common.resources.reset_action
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings_confirmation
import dev.ponkotuapps.picTsumu.common.ui.dialog.*
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.geometry.Rect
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
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareSwapSelection
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DragControl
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
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.choose_move_target
import dev.ponkotuapps.picTsumu.common.resources.edit_cell_defaults
import dev.ponkotuapps.picTsumu.common.resources.empty
import dev.ponkotuapps.picTsumu.common.resources.finish_selection
import dev.ponkotuapps.picTsumu.common.resources.image
import dev.ponkotuapps.picTsumu.common.resources.image_warning_accessible
import dev.ponkotuapps.picTsumu.common.resources.image_with_warning
import dev.ponkotuapps.picTsumu.common.resources.merge
import dev.ponkotuapps.picTsumu.common.resources.merged
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.move_here
import dev.ponkotuapps.picTsumu.common.resources.move_image_above
import dev.ponkotuapps.picTsumu.common.resources.move_image_below
import dev.ponkotuapps.picTsumu.common.resources.move_image_left
import dev.ponkotuapps.picTsumu.common.resources.move_image_right
import dev.ponkotuapps.picTsumu.common.resources.processing
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.reset_table
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selected_count
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.shared_image_place
import dev.ponkotuapps.picTsumu.common.resources.stop
import dev.ponkotuapps.picTsumu.common.resources.swap
import dev.ponkotuapps.picTsumu.common.resources.swap_here
import dev.ponkotuapps.picTsumu.common.resources.swap_image_above
import dev.ponkotuapps.picTsumu.common.resources.swap_image_below
import dev.ponkotuapps.picTsumu.common.resources.swap_image_left
import dev.ponkotuapps.picTsumu.common.resources.swap_image_right
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.icon.AddBoxIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CellMergeIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CheckIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CloseIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CropFreeIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.DeleteIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.LocationOnIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.MoreVertIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.SelectCheckBoxIcon
import dev.ponkotuapps.picTsumu.common.ui.renderProgressText
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TableBusyOverlay(progress: Pair<Long, Long>?, onCancel: () -> Unit, showCancel: Boolean) {
    Box(
        Modifier.fillMaxSize().background(appColors().bgMain.copy(alpha = 0.72f))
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
            if (showCancel) TextButton(onClick = onCancel) { Text(stringResource(Res.string.stop)) }
        }
    }
}

@Composable
internal fun TableScreen(
    state: PicTsumuUiState,
    dragControl: DragControl,
    onDragControlChange: (DragControl) -> Unit,
    preferences: AppPref?,
    onChooseImage: (Int, Int) -> Unit,
    onRemoveImage: (Int, Int) -> Unit,
    onRemoveSelectedImages: (Set<ProjectTable.Point>, ProjectTable) -> Unit,
    onResetTable: (ProjectTable) -> Unit,
    onCellSettings: (Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit,
    onResetCellSettings: (Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable) -> Unit,
    onUpdateCellDefaults: (ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit,
    onPatchCellSettings: (Set<ProjectTable.Point>, ImageSettingsPatch, ProjectTable) -> Unit,
    onEditGrid: (GridEdit, Int, ProjectTable) -> Unit,
    onMoveCells: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit,
    onSwapImages: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit,
    onMergeCells: (Set<ProjectTable.Point>, ProjectTable) -> Unit,
    onUnmergeCell: (Int, Int, ProjectTable) -> Unit,
    onLoadThumbnail: (String) -> ImageBitmap?,
    canChooseImage: Boolean,
    sharedImagePending: Boolean,
    onImageDropTarget: @Composable (Int, Int, Color) -> Modifier,
) {
    val editorSnapshot by state.snapshot.collectAsState()
    var horizontalOffset by remember { mutableFloatStateOf(0f) }
    var tableZoom by remember { mutableFloatStateOf(1f) }
    var rectanglePreview by remember { mutableStateOf<Rect?>(null) }
    val vertical = rememberLazyListState()
    val tableKeyScope = rememberCoroutineScope()
    var tableFocused by remember { mutableStateOf(false) }
    var viewportWidth by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val table = editorSnapshot.table
    val appColors = appColors()
    val dropHighlightColor = appColors.fgAccent
    val cellIconTint = appColors.fgMain.enableAlpha(canChooseImage && !editorSnapshot.isBusy)
    val cells = remember(table.cells) { table.cells.associateBy { it.x to it.y } }
    // Toolbar counts logical cells; the selection set contains every covered grid coordinate.
    val selectedLogicalCount = editorSnapshot.selectedCells.size - table.merges.sumOf { merge ->
        if (ProjectTable.Point(merge.left, merge.top) in editorSnapshot.selectedCells)
            (merge.right - merge.left + 1) * (merge.bottom - merge.top + 1) - 1 else 0
    }
    var moving by remember { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    var swapping by remember(table.revision) { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    val choosingMove = moving != null
    val choosingSwap = swapping != null
    val choosingTarget = choosingMove || choosingSwap
    val rectangleActive = dragControl == DragControl.Rect && !choosingTarget && canChooseImage && !editorSnapshot.isBusy
    val canSwapSelection = selectedLogicalCount > 0 && table.cells.isNotEmpty()
    val swapSelection = remember(table, swapping) {
        swapping?.let { table.prepareSwapSelection(it) }
    }
    var previewTarget by remember(swapping) { mutableStateOf<ProjectTable.Point?>(null) }
    fun isSwapPreview(point: ProjectTable.Point) =
        previewTarget?.let { swapSelection?.containsTarget(it, point) } == true

    val previewColor = appColors.fgDestination
    fun swapTargetAllowed(x: Int, y: Int) =
        swapSelection?.isTargetAllowed(ProjectTable.Point(x, y)) == true

    fun updateSwapPreview(point: ProjectTable.Point, active: Boolean) {
        if (active) previewTarget = point
        else if (previewTarget == point) previewTarget = null
    }

    val registry = dialogRegistry(!editorSnapshot.isBusy)
    val dialogScope = dialogScope()
    var selectionMenu by remember { mutableStateOf(false) }
    fun requestResetCells(points: Set<ProjectTable.Point>) {
        val actual = points.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
        if (actual.isEmpty()) return
        val defaults = runCatching { requireNotNull(preferences).defaultImageSettings() }
        dialogScope.launch {
            defaults.fold(
                onSuccess = { value ->
                    val snapshot = table.detached()
                    if (registry.dialogConfirm(Res.string.reset_cell_settings_confirmation, actual.size.toString(), confirmId = Res.string.reset_action, confirmEnabled = { LocalDialogEditingEnabled.current }))
                        onResetCellSettings(actual, value, snapshot)
                },
                onFailure = { registry.dialogOk(Res.string.invalid_cell_defaults, confirmId = Res.string.close) },
            )
        }
    }
    fun chooseDestination(x: Int, y: Int) {
        swapping?.let { source ->
            if (swapTargetAllowed(x, y)) {
                swapping = null
                onSwapImages(source, ProjectTable.Point(x, y), table.detached())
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
                if (move.overwrittenImages.isNotEmpty()) dialogScope.launch {
                    if (registry.dialogConfirm(Res.string.move_overwrite_confirmation, confirmId = Res.string.move, confirmEnabled = { LocalDialogEditingEnabled.current })) {
                        moving = null; onMoveCells(request.first, request.second, request.third)
                    }
                }
                else {
                    moving = null; onMoveCells(request.first, request.second, request.third)
                }
            },
            onFailure = { dialogScope.launch { registry.dialogOk(Res.string.move_invalid, confirmId = Res.string.close) } },
        )
    }

    fun requestMerge() {
        val points = editorSnapshot.selectedCells.toSet()
        val snapshot = table.detached()
        runCatching { snapshot.prepareMerge(points) }.fold(
            onSuccess = { proposal ->
                if (proposal.removedImages.isNotEmpty()) dialogScope.launch {
                    if (registry.dialogConfirm(Res.string.merge_confirmation, confirmId = Res.string.merge, confirmEnabled = { LocalDialogEditingEnabled.current })) onMergeCells(points, snapshot)
                }
                else onMergeCells(points, snapshot)
            },
            onFailure = { dialogScope.launch { registry.dialogOk(Res.string.merge_invalid, confirmId = Res.string.close) } },
        )
    }
    fun openCellMenu(x: Int, y: Int) {
        dialogScope.launch {
            val snapshot = table.detached()
            when (val action = registry.chooseCellAction(x to y, snapshot, !editorSnapshot.isBusy, preferences != null, sharedImagePending)) {
                CellMenuAction.Choose -> onChooseImage(x, y)
                is CellMenuAction.Edit -> registry.editCell(action.cell to action.table, onLoadThumbnail, !editorSnapshot.isBusy)?.let {
                    onCellSettings(action.cell.x, action.cell.y, it, action.table)
                }
                is CellMenuAction.Reset -> requestResetCells(action.points)
                is CellMenuAction.Move -> moving = action.points
                is CellMenuAction.Swap -> swapping = action.points
                is CellMenuAction.Unmerge -> onUnmergeCell(action.x, action.y, action.table)
                CellMenuAction.Remove -> if (registry.dialogConfirm(Res.string.remove_image_confirmation, confirmId = Res.string.remove, confirmEnabled = { LocalDialogEditingEnabled.current })) onRemoveImage(x, y)
                is CellMenuAction.Grid -> onEditGrid(action.operation, action.index, action.table)
                null -> Unit
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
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
                    IconButton(onClick = { state.endSelection() }, enabled = !editorSnapshot.isBusy && canChooseImage) {
                        Icon(CheckIcon, contentDescription = stringResource(Res.string.finish_selection))
                    }
                }
                when {
                    choosingTarget -> Text(
                        stringResource(Res.string.choose_move_target), style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f, fill = false),
                    )

                    editorSnapshot.selecting -> Text(
                        stringResource(Res.string.selected_count, selectedLogicalCount.toString()),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (editorSnapshot.selecting && !choosingTarget) {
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
                                text = { Text(stringResource(Res.string.remove)) },
                                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells },
                                onClick = {
                                    selectionMenu = false
                                    val points =
                                        editorSnapshot.selectedCells.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
                                    val snapshot = table.detached()
                                    dialogScope.launch { if (registry.dialogConfirm(Res.string.remove_selected_confirmation, points.size.toString(), confirmId = Res.string.remove, confirmEnabled = { LocalDialogEditingEnabled.current })) onRemoveSelectedImages(points, snapshot) }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.bulk_cell_settings)) },
                                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells },
                                onClick = {
                                    selectionMenu = false
                                    val points =
                                        editorSnapshot.selectedCells.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
                                    val snapshot = table.detached()
                                    dialogScope.launch { registry.editBulkCells(points to snapshot, !editorSnapshot.isBusy)?.let { onPatchCellSettings(points, it, snapshot) } }
                                },
                            )
                            if (preferences != null) DropdownMenuItem(
                                text = { Text(stringResource(Res.string.reset_cell_settings)) },
                                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells },
                                onClick = { selectionMenu = false; requestResetCells(editorSnapshot.selectedCells) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.merge)) },
                                enabled = !editorSnapshot.isBusy && selectedLogicalCount >= 2,
                                onClick = { selectionMenu = false; requestMerge() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.move)) },
                                enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.isNotEmpty(),
                                onClick = { selectionMenu = false; moving = editorSnapshot.selectedCells.toSet() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.swap)) },
                                enabled = !editorSnapshot.isBusy && canSwapSelection,
                                onClick = { selectionMenu = false; swapping = editorSnapshot.selectedCells.toSet() },
                            )
                        }
                    }
                }
                if (choosingTarget) {
                    IconButton(onClick = { moving = null; swapping = null }, enabled = !editorSnapshot.isBusy) {
                        Icon(CloseIcon, contentDescription = stringResource(Res.string.cancel))
                    }
                } else if (!editorSnapshot.selecting) {
                    IconButton(
                        onClick = { state.startSelection() },
                        enabled = !editorSnapshot.isBusy && canChooseImage,
                    ) {
                        Icon(SelectCheckBoxIcon, contentDescription = stringResource(Res.string.select_cells))
                    }
                    IconButton(
                        onClick = { val snapshot = table.detached(); dialogScope.launch { if (registry.dialogConfirm(Res.string.reset_table_confirmation, confirmId = Res.string.reset_table, confirmEnabled = { LocalDialogEditingEnabled.current })) onResetTable(snapshot) } },
                        enabled = !editorSnapshot.isBusy && canChooseImage && table.cells.isNotEmpty(),
                    ) {
                        Icon(DeleteIcon, contentDescription = stringResource(Res.string.reset_table))
                    }
                    if (preferences != null) {
                        TextButton(
                            onClick = {
                                runCatching { preferences.defaultImageSettings() }.fold(
                                    onSuccess = { old -> dialogScope.launch {
                                        registry.editDefaults(old, { state.table }, !editorSnapshot.isBusy)?.let { (new, apply, snapshot) -> onUpdateCellDefaults(new, old, apply, snapshot) }
                                    } },
                                    onFailure = { dialogScope.launch { registry.dialogOk(Res.string.invalid_cell_defaults, confirmId = Res.string.close) } },
                                )
                            },
                            enabled = !editorSnapshot.isBusy && canChooseImage,
                            modifier = Modifier.weight(1f, fill = false),
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = LocalContentColor.current,
                                disabledContentColor = LocalContentColor.current.copy(alpha = 0.38f),
                            ),
                        ) {
                            Text(
                                stringResource(Res.string.edit_cell_defaults),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
        // 選択モードでも四辺の領域を確保し、セルの座標とLazyColumnの項目番号を維持する。
        val showEdges = choosingTarget || !editorSnapshot.selecting
        fun showEdgeTarget(x: Int, y: Int) = showEdges && (!choosingSwap || swapTargetAllowed(x, y))
        val tileSize = (100 * tableZoom).dp
        val tilePx = with(density) { tileSize.roundToPx().coerceAtLeast(1) }
        val edgePx = with(density) { 48.dp.roundToPx() }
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
        val rectangleColor = appColors.fgSelection
        val completeRectangle by rememberUpdatedState<(Offset, Offset) -> Unit>(
            { start, end ->
                val layout = vertical.layoutInfo
                val anchor = layout.visibleItemsInfo.firstOrNull { it.index in 1..table.rows }
                if (anchor != null) {
                    val rowOrigin = anchor.offset - layout.viewportStartOffset - (anchor.index - 1) * tilePx
                    val columnOrigin = geometry.firstCellPx - horizontalOffset.coerceIn(0f, maxOffset).toInt()
                    val bounds =
                        rectangleCellBounds(start, end, columnOrigin, rowOrigin, tilePx, table.columns, table.rows)
                    state.toggleRectangleSelection(bounds, table.revision)
                }
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // ジェスチャーを表全体に取り付け、通常セルと結合セルのオーバーレイの両方をスクロール可能にする。
            Box(
                Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewportWidth = it.width }
                    .tableScrollIndicators(
                        vertical,
                        table.rows,
                        tilePx,
                        edgePx,
                        paddingPx,
                        maxOffset,
                    ) { horizontalOffset }
                    .testTag("table-scroll-indicators")
                    .onFocusChanged { tableFocused = it.isFocused }
                    .then(
                        when {
                            tableFocused -> Modifier.border(2.dp, appColors.fgAccent)
                            else -> Modifier
                        },
                    )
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
                    .pointerInput(vertical, table.columns, edgePx, paddingPx, viewportWidth, density, rectangleActive) {
                        if (rectangleActive) return@pointerInput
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
                                        tableHorizontalGeometry(
                                            table.columns,
                                            viewportWidth,
                                            oldTilePx,
                                            edgePx,
                                            paddingPx,
                                        )
                                    val newGeometry =
                                        tableHorizontalGeometry(
                                            table.columns,
                                            viewportWidth,
                                            newTilePx,
                                            edgePx,
                                            paddingPx,
                                        )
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
                    .pointerInput(maxOffset, vertical, rectangleActive) {
                        if (rectangleActive) return@pointerInput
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
                    }.then(
                        if (rectangleActive) Modifier.rectangleSelectionGesture(
                            key = Triple(table.revision, tilePx, viewportWidth),
                            onPreview = { rectanglePreview = it },
                            onComplete = { start, end -> completeRectangle(start, end) },
                        ) else Modifier,
                    ),
            ) {
                LazyColumn(
                    state = vertical, contentPadding = PaddingValues(vertical = 16.dp),
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize().testTag("table-viewport"),
                ) {
                    item {
                        Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds()) {
                            if (showEdges) Row(
                                Modifier.offset { IntOffset(firstColumnOffset, 0) }
                                    .wrapContentWidth(Alignment.Start, unbounded = true),
                            ) {
                                for (x in visibleColumns) {
                                    if (!showEdgeTarget(x, -1)) {
                                        Spacer(Modifier.width(tileSize).height(48.dp))
                                        continue
                                    }
                                    val description =
                                        stringResource(
                                            when {
                                                choosingSwap -> Res.string.swap_image_above
                                                choosingMove -> Res.string.move_image_above
                                                else -> Res.string.add_image_above
                                            },
                                            (x + 1).toString(),
                                        )
                                    TextButton(
                                        onClick = {
                                            if (choosingTarget) chooseDestination(x, -1) else onChooseImage(
                                                x,
                                                -1,
                                            )
                                        },
                                        enabled = canChooseImage && !editorSnapshot.isBusy,
                                        modifier = Modifier.width(tileSize).height(48.dp)
                                            .semantics { contentDescription = description }
                                            .then(
                                                if (!choosingTarget && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget(
                                                    x,
                                                    -1,
                                                    dropHighlightColor,
                                                ) else Modifier,
                                            ),
                                    ) {
                                        Icon(
                                            if (choosingTarget) LocationOnIcon else AddBoxIcon,
                                            contentDescription = null,
                                            tint = cellIconTint,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items((0 until table.rows).toList()) { y ->
                        val leftDescription =
                            stringResource(
                                when {
                                    choosingSwap -> Res.string.swap_image_left
                                    choosingMove -> Res.string.move_image_left
                                    else -> Res.string.add_image_left
                                },
                                (y + 1).toString(),
                            )
                        val rightDescription =
                            stringResource(
                                when {
                                    choosingSwap -> Res.string.swap_image_right
                                    choosingMove -> Res.string.move_image_right
                                    else -> Res.string.add_image_right
                                },
                                (y + 1).toString(),
                            )
                        Box(Modifier.fillMaxWidth().height(tileSize).clipToBounds()) {
                            if (showEdgeTarget(
                                    -1,
                                    y,
                                ) && leftEdgeOffset + edgePx > 0 && leftEdgeOffset < viewportWidth
                            ) TextButton(
                                onClick = { if (choosingTarget) chooseDestination(-1, y) else onChooseImage(-1, y) },
                                enabled = canChooseImage && !editorSnapshot.isBusy,
                                modifier = Modifier.offset { IntOffset(leftEdgeOffset, 0) }.width(48.dp)
                                    .height(tileSize)
                                    .semantics { contentDescription = leftDescription }
                                    .then(
                                        if (!choosingTarget && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget(
                                            -1,
                                            y,
                                            dropHighlightColor,
                                        ) else Modifier,
                                    ),
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Icon(
                                    if (choosingTarget) LocationOnIcon else AddBoxIcon,
                                    contentDescription = null,
                                    tint = cellIconTint,
                                )
                            }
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
                                    val point = ProjectTable.Point(x, y)
                                    val isSelected =
                                        point in editorSnapshot.selectedCells || swapSelection?.containsSource(point) == true
                                    val isPreview = isSwapPreview(point)
                                    val selectionDescription =
                                        stringResource(if (isSelected) Res.string.cell_selected else Res.string.cell_not_selected)
                                    val cellDescription =
                                        stringResource(Res.string.cell_position, (y + 1).toString(), (x + 1).toString())
                                    val borderColor = when {
                                        isPreview -> previewColor
                                        isSelected -> appColors.fgSelection
                                        else -> appColors.fgBorder
                                    }
                                    Box(
                                        Modifier.size(tileSize)
                                            .then(
                                                if (isPreview) Modifier.background(previewColor.copy(alpha = .18f))
                                                    .testTag("swap-preview-$x-$y") else Modifier,
                                            )
                                            .border(if (isSelected || isPreview) 3.dp else 1.dp, borderColor),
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
                                                        .swapTargetPreview(choosingSwap, point, ::updateSwapPreview)
                                                        .semantics { contentDescription = targetDescription },
                                                ) {
                                                    Icon(LocationOnIcon, contentDescription = null, tint = cellIconTint)
                                                }
                                            }
                                        } else if (editorSnapshot.selecting) {
                                            Box(
                                                Modifier.fillMaxSize().cellFocusIndicator().combinedClickable(
                                                    enabled = canChooseImage && !editorSnapshot.isBusy,
                                                    onClick = { state.toggleSelection(x, y) },
                                                    onLongClick = { if (!rectangleActive) state.toggleSelection(x, y) },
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
                                                    tint = cellIconTint,
                                                )
                                            }
                                        } else {
                                            val actionDescription = if (cell == null)
                                                cellDescription + ". " + stringResource(if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image)
                                            else cellDescription
                                            Box(
                                                Modifier.fillMaxSize().cellFocusIndicator()
                                                    .semantics { contentDescription = actionDescription }
                                                    .then(
                                                        if (canChooseImage && !editorSnapshot.isBusy) onImageDropTarget(
                                                            x,
                                                            y,
                                                            dropHighlightColor,
                                                        ) else Modifier,
                                                    )
                                                    .cellMenuOnSecondaryClick(canChooseImage && !editorSnapshot.isBusy) {
                                                        openCellMenu(x, y)
                                                    }
                                                    .combinedClickable(
                                                        enabled = canChooseImage && !editorSnapshot.isBusy,
                                                        onClick = {
                                                            if (cell == null) onChooseImage(
                                                                x,
                                                                y,
                                                            ) else openCellMenu(x, y)
                                                        },
                                                        onLongClick = { if (!rectangleActive) openCellMenu(x, y) },
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (cell != null) CellThumbnail(cell, onLoadThumbnail)
                                                else Icon(
                                                    AddBoxIcon,
                                                    contentDescription = null,
                                                    tint = cellIconTint,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (showEdgeTarget(
                                    table.columns,
                                    y,
                                ) && afterLastOffset + edgePx > 0 && afterLastOffset < viewportWidth
                            ) TextButton(
                                onClick = {
                                    if (choosingTarget) chooseDestination(
                                        table.columns,
                                        y,
                                    ) else onChooseImage(table.columns, y)
                                },
                                enabled = canChooseImage && !editorSnapshot.isBusy,
                                modifier = Modifier.offset { IntOffset(afterLastOffset, 0) }.width(48.dp)
                                    .height(tileSize)
                                    .semantics { contentDescription = rightDescription }
                                    .then(
                                        if (!choosingTarget && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget(
                                            table.columns,
                                            y,
                                            dropHighlightColor,
                                        ) else Modifier,
                                    ),
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Icon(
                                    if (choosingTarget) LocationOnIcon else AddBoxIcon,
                                    contentDescription = null,
                                    tint = cellIconTint,
                                )
                            }
                        }
                    }
                    item {
                        Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds()) {
                            if (showEdges) Row(
                                Modifier.offset { IntOffset(firstColumnOffset, 0) }
                                    .wrapContentWidth(Alignment.Start, unbounded = true),
                            ) {
                                for (x in visibleColumns) {
                                    if (!showEdgeTarget(x, table.rows)) {
                                        Spacer(Modifier.width(tileSize).height(48.dp))
                                        continue
                                    }
                                    val description =
                                        stringResource(
                                            when {
                                                choosingSwap -> Res.string.swap_image_below
                                                choosingMove -> Res.string.move_image_below
                                                else -> Res.string.add_image_below
                                            },
                                            (x + 1).toString(),
                                        )
                                    TextButton(
                                        onClick = {
                                            if (choosingTarget) chooseDestination(
                                                x,
                                                table.rows,
                                            ) else onChooseImage(x, table.rows)
                                        },
                                        enabled = canChooseImage && !editorSnapshot.isBusy,
                                        modifier = Modifier.width(tileSize).height(48.dp)
                                            .semantics { contentDescription = description }
                                            .then(
                                                if (!choosingTarget && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget(
                                                    x,
                                                    table.rows,
                                                    dropHighlightColor,
                                                ) else Modifier,
                                            ),
                                    ) {
                                        Icon(
                                            if (choosingTarget) LocationOnIcon else AddBoxIcon,
                                            contentDescription = null,
                                            tint = cellIconTint,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // LazyColumnの実測行座標から結合領域の可視矩形を求める。
                // 代表行が画面外でも、可視部分は単一の操作対象として残る。
                if (table.merges.isNotEmpty()) {
                    val leadingItems = 1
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
                                    if (cell == null) onChooseImage(point.x, point.y) else openCellMenu(point.x, point.y)
                                }
                                val openMenu = { openCellMenu(point.x, point.y) }
                                MergedTableCell(
                                    merge = merge,
                                    bounds = bounds,
                                    cell = cell,
                                    isSelected = point in editorSnapshot.selectedCells || swapSelection?.containsSource(
                                        point,
                                    ) == true,
                                    isPreviewTarget = isSwapPreview(point),
                                    selecting = editorSnapshot.selecting,
                                    moving = choosingTarget,
                                    longPressEnabled = !rectangleActive,
                                    swapping = choosingSwap,
                                    targetAllowed = !choosingSwap || swapTargetAllowed(point.x, point.y),
                                    targetPreview = Modifier.swapTargetPreview(
                                        choosingSwap && swapTargetAllowed(
                                            point.x,
                                            point.y,
                                        ),
                                        point, ::updateSwapPreview,
                                    ),
                                    enabled = enabled,
                                    sharedImagePending = sharedImagePending,
                                    onLoadThumbnail = onLoadThumbnail,
                                    dropTarget = if (!choosingTarget && !editorSnapshot.selecting && enabled)
                                        onImageDropTarget(point.x, point.y, dropHighlightColor) else Modifier,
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

                if (rectangleActive) rectanglePreview?.let { rect ->
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(rectangleColor.copy(alpha = .18f), rect.topLeft, rect.size)
                        drawRect(rectangleColor, rect.topLeft, rect.size, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            // 操作バーはスクロール・矩形ジェスチャーの外側に置いて独立して操作可能にする。
            DragControlBar(
                value = if (choosingTarget) DragControl.Pan else dragControl,
                enabled = !choosingTarget && canChooseImage && !editorSnapshot.isBusy,
                onChange = onDragControlChange,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
            )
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
    val color = appColors().fgDestination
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
private fun CellThumbnail(cell: ProjectTable.Cell, loader: (String) -> ImageBitmap?) {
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
            color = appColors().fgError,
        )
    }
}

/** 結合セルは可視矩形に一つだけ配置し、サムネイル・枠・アイコンを全体座標で描画する。 */
@Composable
private fun MergedTableCell(
    merge: ProjectTable.Merge,
    bounds: MergedViewportBounds,
    cell: ProjectTable.Cell?,
    isSelected: Boolean,
    isPreviewTarget: Boolean,
    selecting: Boolean,
    moving: Boolean,
    longPressEnabled: Boolean,
    swapping: Boolean,
    targetAllowed: Boolean,
    targetPreview: Modifier,
    enabled: Boolean,
    sharedImagePending: Boolean,
    onLoadThumbnail: (String) -> ImageBitmap?,
    dropTarget: Modifier,
    wheelScroll: Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val appColors = appColors()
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
        !selecting && cell == null -> description + ". " +
            stringResource(if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image)

        else -> description
    }
    val selectionDescription =
        stringResource(if (isSelected) Res.string.cell_selected else Res.string.cell_not_selected)
    val imageLabel = if (cell == null) stringResource(Res.string.merged)
    else stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_warning_accessible)
    val borderColor = when {
        isPreviewTarget -> appColors.fgDestination
        isSelected -> appColors.fgSelection
        else -> appColors.fgBorder
    }
    val contentModifier = when {
        moving -> if (targetAllowed) targetPreview.clickable(enabled = enabled, onClick = onClick) else Modifier
        selecting -> Modifier.cellFocusIndicator()
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = { if (longPressEnabled) onLongClick() },
            )

        else -> Modifier.cellFocusIndicator().then(dropTarget).cellMenuOnSecondaryClick(enabled, onLongClick)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = { if (longPressEnabled) onLongClick() },
            )
    }
    Box(
        Modifier.offset { IntOffset(visible.left, visible.top) }
            .size(with(density) { visible.width.toDp() }, with(density) { visible.height.toDp() })
            .clipToBounds()
            .then(
                if (isPreviewTarget) Modifier.background(borderColor.copy(alpha = .18f))
                    .testTag("swap-preview-${merge.left}-${merge.top}") else Modifier,
            )
            .drawBehind {
                val stroke = (if (isSelected || isPreviewTarget) 3.dp else 1.dp).toPx()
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
            Box(
                modifier = Modifier.fillMaxSize().then(
                    when {
                        moving -> Modifier.alpha(0.5f)
                        else -> Modifier
                    },
                ).clearAndSetSemantics {},
            ) {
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
                            color = appColors.fgError,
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
                else -> AddBoxIcon
            }
            icon?.let {
                Icon(
                    it,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.Center).offset { centerOffset },
                    tint = appColors.fgMain.enableAlpha(enabled),
                )
            }
        }
    }
}
