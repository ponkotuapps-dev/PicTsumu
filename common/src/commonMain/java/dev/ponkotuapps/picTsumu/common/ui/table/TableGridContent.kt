package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.add_image_above
import dev.ponkotuapps.picTsumu.common.resources.add_image_below
import dev.ponkotuapps.picTsumu.common.resources.add_image_left
import dev.ponkotuapps.picTsumu.common.resources.add_image_right
import dev.ponkotuapps.picTsumu.common.resources.axis_column_settings
import dev.ponkotuapps.picTsumu.common.resources.axis_row_settings
import dev.ponkotuapps.picTsumu.common.resources.cell_not_selected
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.cell_selected
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.empty
import dev.ponkotuapps.picTsumu.common.resources.move_here
import dev.ponkotuapps.picTsumu.common.resources.move_image_above
import dev.ponkotuapps.picTsumu.common.resources.move_image_below
import dev.ponkotuapps.picTsumu.common.resources.move_image_left
import dev.ponkotuapps.picTsumu.common.resources.move_image_right
import dev.ponkotuapps.picTsumu.common.resources.shared_image_place
import dev.ponkotuapps.picTsumu.common.resources.swap_here
import dev.ponkotuapps.picTsumu.common.resources.swap_image_above
import dev.ponkotuapps.picTsumu.common.resources.swap_image_below
import dev.ponkotuapps.picTsumu.common.resources.swap_image_left
import dev.ponkotuapps.picTsumu.common.resources.swap_image_right
import dev.ponkotuapps.picTsumu.common.ui.icon.AddBoxIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.CropFreeIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.LocationOnIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.PageInfoIcon
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.ui.toggleSelection
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TableGridContext.TableGridContent(vertical: LazyListState) {
    LazyColumn(
        state = vertical,
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().testTag("table-viewport"),
    ) {
        item { TableHorizontalEdge(above = true) }
        items((0 until table.rows).toList()) { y -> TableGridRow(y) }
        item { TableHorizontalEdge(above = false) }
    }
}

@Composable
private fun TableGridContext.TableHorizontalEdge(above: Boolean) {
    val y = if (above) -1 else table.rows
    Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds()) {
        if (showEdges) {
            Row(
                Modifier.offset { IntOffset(firstColumnOffset, 0) }
                    .wrapContentWidth(Alignment.Start, unbounded = true),
            ) {
                for (x in visibleColumns) {
                    if (!showEdgeTarget(x, y)) {
                        Spacer(Modifier.width(tileSize).height(48.dp))
                        continue
                    }
                    val description = stringResource(
                        when {
                            choosingSwap -> if (above) Res.string.swap_image_above else Res.string.swap_image_below
                            choosingMove -> if (above) Res.string.move_image_above else Res.string.move_image_below
                            else -> if (above) Res.string.add_image_above else Res.string.add_image_below
                        },
                        (x + 1).toString(),
                    )
                    if (choosingTarget) {
                        TableEdgeButton(x, y, description, Modifier.width(tileSize).height(48.dp), false)
                    } else {
                        Row(Modifier.width(tileSize).height(48.dp), horizontalArrangement = Arrangement.Center) {
                            TableEdgeButton(x, y, description, Modifier.size(48.dp), true)
                            AxisSettingsButton(false, x)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableGridContext.TableEdgeButton(
    x: Int,
    y: Int,
    description: String,
    modifier: Modifier,
    side: Boolean,
) {
    val onClick = { if (choosingTarget) chooseDestination(x, y) else tableController.onChooseImage(x, y) }
    val buttonModifier = modifier.semantics { contentDescription = description }.then(
        if (!choosingTarget && canChooseImage && !editorSnapshot.isBusy) {
            tableController.onImageDropTarget(x, y, dropHighlightColor)
        } else {
            Modifier
        },
    )
    val icon: @Composable () -> Unit = {
        Icon(if (choosingTarget) LocationOnIcon else AddBoxIcon, contentDescription = null, tint = cellIconTint)
    }
    if (side) {
        TextButton(
            onClick = onClick,
            enabled = canChooseImage && !editorSnapshot.isBusy,
            modifier = buttonModifier,
            contentPadding = PaddingValues(0.dp),
        ) { icon() }
    } else {
        TextButton(onClick = onClick, enabled = canChooseImage && !editorSnapshot.isBusy, modifier = buttonModifier) {
            icon()
        }
    }
}

@Composable
private fun TableGridContext.TableGridRow(y: Int) {
    val leftDescription = stringResource(
        when {
            choosingSwap -> Res.string.swap_image_left
            choosingMove -> Res.string.move_image_left
            else -> Res.string.add_image_left
        },
        (y + 1).toString(),
    )
    val rightDescription = stringResource(
        when {
            choosingSwap -> Res.string.swap_image_right
            choosingMove -> Res.string.move_image_right
            else -> Res.string.add_image_right
        },
        (y + 1).toString(),
    )
    Box(Modifier.fillMaxWidth().height(tileSize).clipToBounds()) {
        if (showEdgeTarget(-1, y) && leftEdgeOffset + edgePx > 0 && leftEdgeOffset < viewportWidth) {
            TableVerticalEdge(-1, y, leftDescription, leftEdgeOffset)
        }
        Row(
            Modifier.offset { IntOffset(firstColumnOffset, 0) }
                .wrapContentWidth(Alignment.Start, unbounded = true),
        ) {
            for (x in visibleColumns) {
                if (table.merges.any { x in it.left..it.right && y in it.top..it.bottom }) {
                    Spacer(Modifier.size(tileSize))
                } else {
                    TableGridCell(x, y)
                }
            }
        }
        if (showEdgeTarget(table.columns, y) && afterLastOffset + edgePx > 0 && afterLastOffset < viewportWidth) {
            TableVerticalEdge(table.columns, y, rightDescription, afterLastOffset)
        }
    }
}

@Composable
private fun TableGridContext.TableVerticalEdge(x: Int, y: Int, description: String, offset: Int) {
    val modifier = Modifier.offset { IntOffset(offset, 0) }.width(48.dp).height(tileSize)
    if (choosingTarget) {
        TableEdgeButton(x, y, description, modifier, true)
    } else {
        Column(modifier, verticalArrangement = Arrangement.Center) {
            TableEdgeButton(x, y, description, Modifier.size(48.dp), true)
            AxisSettingsButton(true, y)
        }
    }
}

@Composable
private fun TableGridContext.AxisSettingsButton(row: Boolean, index: Int) {
    val settings = (if (row) table.rowSizes else table.columnSizes)[index]
    val changed = settings != null && settings.mode != ProjectTable.AxisSizeMode.AUTO
    val description = stringResource(
        if (row) Res.string.axis_row_settings else Res.string.axis_column_settings,
        (index + 1).toString(),
    )
    IconButton(
        onClick = { actions.openAxisSettings(row, index) },
        enabled = !editorSnapshot.isBusy && canChooseImage,
        modifier = Modifier.size(48.dp).testTag("axis-${if (row) "row" else "column"}-$index"),
    ) {
        BadgedBox(badge = {
            if (changed) Badge(Modifier.testTag("axis-modified"), containerColor = appColors.fgAccent)
        }) {
            Icon(PageInfoIcon, contentDescription = description, tint = cellIconTint)
        }
    }
}

@Composable
private fun TableGridContext.TableGridCell(x: Int, y: Int) {
    val cell = cells[x to y]
    val point = ProjectTable.Point(x, y)
    val isSelected =
        point in editorSnapshot.selectedCells || swapSelection?.containsSource(point) ==
            true
    val isPreview = isSwapPreview(point)
    val selectionDescription =
        stringResource(
            if (isSelected) Res.string.cell_selected else Res.string.cell_not_selected,
        )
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
                if (isPreview) {
                    Modifier.background(previewColor.copy(alpha = .18f))
                        .testTag("swap-preview-$x-$y")
                } else {
                    Modifier
                },
            )
            .border(if (isSelected || isPreview) 3.dp else 1.dp, borderColor),
        contentAlignment = Alignment.Center,
    ) {
        when {
            choosingTarget -> DestinationGridCell(x, y, point, cell, cellDescription)
            editorSnapshot.selecting -> SelectedGridCell(x, y, cell, cellDescription, isSelected, selectionDescription)
            else -> NormalGridCell(x, y, cell, cellDescription)
        }
    }
}

@Composable
private fun TableGridContext.DestinationGridCell(
    x: Int,
    y: Int,
    point: ProjectTable.Point,
    cell: ProjectTable.Cell?,
    cellDescription: String,
) {
    if (cell != null) {
        Box(
            Modifier.fillMaxSize().alpha(DESTINATION_THUMBNAIL_ALPHA)
                .clearAndSetSemantics {},
        ) {
            CellThumbnail(cell, tableController::onLoadThumbnail)
        }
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
}

@Composable
private fun TableGridContext.SelectedGridCell(
    x: Int,
    y: Int,
    cell: ProjectTable.Cell?,
    cellDescription: String,
    isSelected: Boolean,
    selectionDescription: String,
) {
    Box(
        Modifier.fillMaxSize().cellFocusIndicator().combinedClickable(
            enabled = canChooseImage && !editorSnapshot.isBusy,
            onClick = { state.toggleSelection(x, y) },
            onLongClick = { if (!rectangleActive) state.toggleSelection(x, y) },
        )
            .semantics {
                contentDescription = cellDescription
                this.selected =
                    isSelected
                stateDescription = selectionDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        if (cell != null) {
            CellThumbnail(cell, tableController::onLoadThumbnail)
        } else {
            Icon(
                CropFreeIcon,
                contentDescription = stringResource(Res.string.empty),
                tint = cellIconTint,
            )
        }
    }
}

@Composable
private fun TableGridContext.NormalGridCell(
    x: Int,
    y: Int,
    cell: ProjectTable.Cell?,
    cellDescription: String,
) {
    val actionDescription = if (cell == null) {
        cellDescription + ". " +
            stringResource(
                if (sharedImagePending) {
                    Res.string.shared_image_place
                } else {
                    Res.string.choose_image
                },
            )
    } else {
        cellDescription
    }
    Box(
        Modifier.fillMaxSize().cellFocusIndicator()
            .semantics { contentDescription = actionDescription }
            .then(
                if (canChooseImage && !editorSnapshot.isBusy) {
                    tableController.onImageDropTarget(
                        x,
                        y,
                        dropHighlightColor,
                    )
                } else {
                    Modifier
                },
            )
            .cellMenuOnSecondaryClick(
                canChooseImage && !editorSnapshot.isBusy,
            ) {
                openCellMenu(x, y)
            }
            .combinedClickable(
                enabled = canChooseImage && !editorSnapshot.isBusy,
                onClick = {
                    if (cell == null) {
                        tableController.onChooseImage(
                            x,
                            y,
                        )
                    } else {
                        openCellMenu(x, y)
                    }
                },
                onLongClick = { if (!rectangleActive) openCellMenu(x, y) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (cell != null) {
            CellThumbnail(cell, tableController::onLoadThumbnail)
        } else {
            Icon(
                AddBoxIcon,
                contentDescription = null,
                tint = cellIconTint,
            )
        }
    }
}

@Composable
internal fun TableGridContext.TableMergedOverlay(vertical: LazyListState) {
    // LazyColumnの実測行座標から結合領域の可視矩形を求める。
    // 代表行が画面外でも、可視部分は単一の操作対象として残る。
    if (table.merges.isNotEmpty()) {
        val leadingItems = 1
        val rowGeometry by remember(vertical, leadingItems, table.rows, tilePx) {
            derivedStateOf {
                val layout = vertical.layoutInfo
                val anchor = layout.visibleItemsInfo.firstOrNull {
                    it.index in leadingItems until leadingItems +
                        table.rows
                }
                anchor?.let {
                    (
                        it.offset - layout.viewportStartOffset - (it.index - leadingItems) *
                            tilePx
                        ) to layout.viewportSize.height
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
                        if (cell == null) {
                            tableController.onChooseImage(
                                point.x,
                                point.y,
                            )
                        } else {
                            openCellMenu(point.x, point.y)
                        }
                    }
                    val openMenu = { openCellMenu(point.x, point.y) }
                    MergedTableCell(
                        merge = merge,
                        bounds = bounds,
                        cell = cell,
                        isSelected = point in editorSnapshot.selectedCells ||
                            swapSelection?.containsSource(point) == true,
                        isPreviewTarget = isSwapPreview(point),
                        selecting = editorSnapshot.selecting,
                        moving = choosingTarget,
                        longPressEnabled = !rectangleActive,
                        swapping = choosingSwap,
                        targetAllowed = !choosingSwap || swapTargetAllowed(point.x, point.y),
                        targetPreview = Modifier.swapTargetPreview(
                            enabled = choosingSwap &&
                                swapTargetAllowed(point.x, point.y),
                            point = point,
                            onPreview = ::updateSwapPreview,
                        ),
                        enabled = enabled,
                        sharedImagePending = sharedImagePending,
                        onLoadThumbnail = tableController::onLoadThumbnail,
                        dropTarget = if (!choosingTarget && !editorSnapshot.selecting && enabled) {
                            tableController.onImageDropTarget(point.x, point.y, dropHighlightColor)
                        } else {
                            Modifier
                        },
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
                        } else {
                            openMenu
                        }
                    )
                }
            }
        }
    }
}
