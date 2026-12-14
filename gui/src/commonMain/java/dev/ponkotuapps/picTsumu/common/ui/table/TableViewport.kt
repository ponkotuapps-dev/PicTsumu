package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.model.TableDestinationRegion
import dev.ponkotuapps.picTsumu.common.pref.DragControl
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import dev.ponkotuapps.picTsumu.common.ui.toggleRectangleSelection
import kotlin.math.ceil

private const val BASE_TILE_SIZE_DP = 100

@Composable
internal fun TableViewport(
    state: PicTsumuUiState,
    editorState: State<EditorSnapshot>,
    actions: TableActions,
    tableController: TableController,
    canChooseImage: Boolean,
    sharedImagePending: Boolean,
    dragControl: DragControl,
    modifier: Modifier = Modifier,
) {
    val editorSnapshot by editorState
    val vertical = rememberLazyListState()
    val view = remember(vertical) { TableViewportState(vertical) }
    val table = actions.table
    val choosingTarget = actions.choosingTarget
    val rectangleActive = dragControl == DragControl.Rect && !choosingTarget && canChooseImage && !editorSnapshot.isBusy
    val density = LocalDensity.current
    val appColors = appColors()
    with(view) {
        // 選択モードでも四辺の領域を確保し、セルの座標とLazyColumnの項目番号を維持する。
        val tileSize = (BASE_TILE_SIZE_DP * tableZoom).dp
        val tilePx = with(density) { tileSize.roundToPx().coerceAtLeast(1) }
        val edgePx = with(density) { 48.dp.roundToPx() }
        val paddingPx = with(density) { 16.dp.roundToPx() }
        val extraX = actions.sourceSelection?.width ?: 0
        val extraY = actions.sourceSelection?.height ?: 0
        val horizontalEdgePx = maxOf(edgePx, extraX * tilePx)
        val verticalGeometry = TableVerticalGeometry(table.rows, tilePx, edgePx, extraY)
        val geometry = tableHorizontalGeometry(table.columns, viewportWidth, tilePx, horizontalEdgePx, paddingPx)
        val maxOffset = geometry.maxScrollPx
        var previousExtra by remember { mutableStateOf(0 to 0) }
        // 表外の予約領域を開閉しても、できる限り元の表の位置を維持する。
        LaunchedEffect(extraX, extraY) {
            val (oldX, oldY) = previousExtra
            val oldHorizontal = tableHorizontalGeometry(
                table.columns,
                viewportWidth,
                tilePx,
                maxOf(edgePx, oldX * tilePx),
                paddingPx,
            )
            horizontalOffset = (horizontalOffset + geometry.firstCellPx - oldHorizontal.firstCellPx)
                .coerceIn(0f, maxOffset)
            // LazyColumn keeps the visible real row via its stable key. When all rows fit,
            // keep the original table centered rather than opening on blank ghost space.
            val height = vertical.layoutInfo.viewportSize.height
            val oldVertical = tableHorizontalGeometry(
                table.rows,
                height,
                tilePx,
                edgePx + oldY * tilePx,
                paddingPx,
            )
            if (height > 0 && oldVertical.maxScrollPx == 0f) {
                val newVertical = tableHorizontalGeometry(
                    table.rows,
                    height,
                    tilePx,
                    verticalGeometry.marginPx,
                    paddingPx,
                )
                val offset = (newVertical.firstCellPx - oldVertical.firstCellPx)
                    .toFloat().coerceIn(0f, newVertical.maxScrollPx).toInt()
                val (index, itemOffset) = verticalGeometry.itemAt(offset)
                vertical.requestScrollToItem(index, itemOffset)
            }
            previousExtra = extraX to extraY
        }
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
        val grid = remember(
            state,
            editorState,
            editorSnapshot.isBusy,
            editorSnapshot.selecting,
            actions,
            tableController,
            canChooseImage,
            sharedImagePending,
            rectangleActive,
            appColors,
            tileSize,
            tilePx,
            edgePx,
            viewportWidth,
            scrollPx,
            geometry,
            visibleColumns,
            firstColumnOffset,
            afterLastOffset,
            leftEdgeOffset,
            verticalGeometry,
        ) {
            TableGridContext(
                state,
                editorState,
                actions,
                tableController,
                canChooseImage,
                sharedImagePending,
                rectangleActive,
                appColors,
                tileSize,
                tilePx,
                edgePx,
                viewportWidth,
                scrollPx,
                geometry,
                visibleColumns,
                firstColumnOffset,
                afterLastOffset,
                leftEdgeOffset,
                verticalGeometry,
            )
        }
        Box(modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewportWidth = it.width }
                    .tableScrollIndicators(vertical, verticalGeometry, paddingPx, maxOffset) {
                        horizontalOffset
                    }
                    .testTag("table-scroll-indicators")
                    .tableViewportGestures(
                        view,
                        table,
                        editorState,
                        tilePx,
                        edgePx,
                        extraX,
                        extraY,
                        paddingPx,
                        maxOffset,
                        rectangleActive,
                        { start, end -> completeRectangle(start, end) },
                        horizontalState,
                    ),
            ) {
                grid.TableGridContent(vertical)
                grid.TableMergedOverlay(vertical)
                TableDestinationPreview(
                    actions.destinationRegions,
                    vertical,
                    verticalGeometry,
                    geometry.firstCellPx - scrollPx,
                    appColors.fgDestination,
                )
                if (rectangleActive) TableRectanglePreview(rectanglePreview, rectangleColor)
            }
            if (choosingTarget) {
                TableDestinationConfirmButton(
                    editorState = editorState,
                    actions = actions,
                    canChooseImage = canChooseImage,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                )
            }
            DragControlBar(
                value = if (choosingTarget) DragControl.Pan else dragControl,
                enabled = !choosingTarget && canChooseImage && !editorSnapshot.isBusy,
                onChange = state::setDragControl,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
            )
        }
    }
}

/** Draw the same logical destination inside and outside the original table. */
@Composable
private fun TableDestinationPreview(
    regions: List<TableDestinationRegion>,
    vertical: LazyListState,
    geometry: TableVerticalGeometry,
    columnOrigin: Int,
    color: Color,
) {
    if (regions.isNotEmpty()) {
        Canvas(Modifier.fillMaxSize().testTag("destination-preview")) {
            val layout = vertical.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull()
            if (item != null) {
                val rowOrigin = item.offset - layout.viewportStartOffset - geometry.itemTop(item.index)
                val tilePx = geometry.tilePx
                // The source border remains visible outside the destination border, including at fractional density.
                val stroke = ceil(TABLE_SELECTION_BORDER_DP.dp.toPx())
                val inset = stroke * 1.5f
                for (region in regions) {
                    val left = columnOrigin + region.left * tilePx
                    val top = rowOrigin + region.top * tilePx
                    val width = (region.right - region.left + 1) * tilePx
                    val height = (region.bottom - region.top + 1) * tilePx
                    if (left + width <= 0 || top + height <= 0 || left >= size.width || top >= size.height) {
                        continue
                    }
                    drawRect(
                        color,
                        Offset(left + inset, top + inset),
                        Size(width - inset * 2, height - inset * 2),
                        style = Stroke(stroke),
                    )
                }
            }
        }
    }
}

/** Draw the in-progress selection above the grid without affecting its layout. */
@Composable
private fun TableRectanglePreview(rect: Rect?, color: Color) {
    if (rect != null) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(color.copy(alpha = .18f), rect.topLeft, rect.size)
            drawRect(color, rect.topLeft, rect.size, style = Stroke(2.dp.toPx()))
        }
    }
}
