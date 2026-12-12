package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.foundation.border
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
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.theme.appColors
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.roundToInt

private const val MIN_TABLE_ZOOM = 0.96f
private const val MAX_TABLE_ZOOM = 2.5f

@Composable
internal fun Modifier.tableViewportGestures(
    view: TableViewportState,
    table: ProjectTable,
    editorState: State<EditorSnapshot>,
    tilePx: Int,
    edgePx: Int,
    extraX: Int,
    extraY: Int,
    paddingPx: Int,
    maxOffset: Float,
    rectangleActive: Boolean,
    completeRectangle: (Offset, Offset) -> Unit,
    horizontalState: androidx.compose.foundation.gestures.ScrollableState,
): Modifier = with(view) {
    val editorSnapshot by editorState
    val tableKeyScope = rememberCoroutineScope()
    val appColors = appColors()
    val density = LocalDensity.current
    this@tableViewportGestures
        .onFocusChanged { tableFocused = it.isFocused }
        .then(
            when {
                tableFocused -> Modifier.border(2.dp, appColors.fgAccent)
                else -> Modifier
            },
        )
        .onKeyEvent { event ->
            if (editorSnapshot.isBusy || event.type != KeyEventType.KeyDown) {
                false
            } else {
                when (event.key) {
                    Key.DirectionLeft -> {
                        horizontalOffset = (horizontalOffset - tilePx).coerceIn(0f, maxOffset)
                        true
                    }

                    Key.DirectionRight -> {
                        horizontalOffset = (horizontalOffset + tilePx).coerceIn(0f, maxOffset)
                        true
                    }

                    Key.DirectionUp -> {
                        tableKeyScope.launch { vertical.scrollBy(-tilePx.toFloat()) }
                        true
                    }

                    Key.DirectionDown -> {
                        tableKeyScope.launch { vertical.scrollBy(tilePx.toFloat()) }
                        true
                    }

                    else -> false
                }
            }
        }
        .focusable()
        .tableWheelZoom(view, table, edgePx, extraX, extraY, paddingPx, density, editorState)
        .scrollable(horizontalState, Orientation.Horizontal)
        .tableTouchPanZoom(view, table.columns, edgePx, extraX, extraY, paddingPx, density, rectangleActive)
        .tableMousePan(view, maxOffset, rectangleActive)
        .then(
            if (rectangleActive) {
                Modifier.rectangleSelectionGesture(
                    key = Triple(table.revision, tilePx, viewportWidth),
                    onPreview = { rectanglePreview = it },
                    onComplete = completeRectangle,
                )
            } else {
                Modifier
            },
        )
}

/** Ctrl+wheel changes only the table scale; consume it before either scrollable sees it. */
private fun Modifier.tableWheelZoom(
    view: TableViewportState,
    table: ProjectTable,
    edgePx: Int,
    extraX: Int,
    extraY: Int,
    paddingPx: Int,
    density: Density,
    editorState: State<EditorSnapshot>,
): Modifier = with(view) {
    this@tableWheelZoom.pointerInput(
        table.columns,
        table.rows,
        edgePx,
        extraX,
        extraY,
        paddingPx,
        density,
        editorState,
    ) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull()
                if (event.type != PointerEventType.Scroll || !event.keyboardModifiers.isCtrlPressed ||
                    change == null || change.type != PointerType.Mouse || change.scrollDelta.y == 0f
                ) {
                    continue
                }
                event.changes.forEach { it.consume() }
                if (!editorState.value.isBusy) {
                    zoomWithWheel(
                        table,
                        size,
                        change.position,
                        change.scrollDelta.y,
                        edgePx,
                        extraX,
                        extraY,
                        paddingPx,
                        density,
                    )
                }
            }
        }
    }
}

private fun TableViewportState.zoomWithWheel(
    table: ProjectTable,
    viewport: IntSize,
    position: Offset,
    delta: Float,
    edgePx: Int,
    extraX: Int,
    extraY: Int,
    paddingPx: Int,
    density: Density,
) {
    val oldZoom = tableZoom
    val newZoom = (oldZoom * 1.1f.pow(-delta.coerceIn(-3f, 3f))).coerceIn(MIN_TABLE_ZOOM, MAX_TABLE_ZOOM)
    if (newZoom == oldZoom) return
    val oldTile = with(density) { (100.dp * oldZoom).roundToPx().coerceAtLeast(1) }
    val newTile = with(density) { (100.dp * newZoom).roundToPx().coerceAtLeast(1) }
    horizontalOffset = tableZoomScrollOffset(
        horizontalOffset,
        position.x,
        oldTile,
        newTile,
        tableHorizontalGeometry(table.columns, viewport.width, oldTile, maxOf(edgePx, extraX * oldTile), paddingPx),
        tableHorizontalGeometry(table.columns, viewport.width, newTile, maxOf(edgePx, extraX * newTile), paddingPx),
    )
    val oldVertical = TableVerticalGeometry(table.rows, oldTile, edgePx, extraY)
    val newVertical = TableVerticalGeometry(table.rows, newTile, edgePx, extraY)
    val oldOffset = oldVertical.contentOffset(vertical.firstVisibleItemIndex, vertical.firstVisibleItemScrollOffset)
    val newOffset = tableZoomScrollOffset(
        oldOffset.toFloat(),
        position.y,
        oldTile,
        newTile,
        tableHorizontalGeometry(table.rows, viewport.height, oldTile, oldVertical.marginPx, paddingPx),
        tableHorizontalGeometry(table.rows, viewport.height, newTile, newVertical.marginPx, paddingPx),
    ).roundToInt()
    tableZoom = newZoom
    val (index, offset) = newVertical.itemAt(newOffset)
    vertical.requestScrollToItem(index, offset)
}

private fun Modifier.tableTouchPanZoom(
    view: TableViewportState,
    columns: Int,
    edgePx: Int,
    extraX: Int,
    extraY: Int,
    paddingPx: Int,
    density: Density,
    rectangleActive: Boolean,
): Modifier = with(view) {
    this@tableTouchPanZoom
        .pointerInput(vertical, columns, edgePx, extraX, extraY, paddingPx, viewportWidth, density, rectangleActive) {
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
                            kotlin.math.abs(1f - accumulatedZoom) * event.calculateCentroidSize(
                                useCurrent = false,
                            )
                        dragging =
                            accumulatedPan.getDistance() > viewConfiguration.touchSlop ||
                                zoomMotion > viewConfiguration.touchSlop
                    }
                    if (dragging) {
                        val oldZoom = tableZoom
                        val newZoom = (oldZoom * scale).coerceIn(MIN_TABLE_ZOOM, MAX_TABLE_ZOOM)
                        val centroid = event.calculateCentroid(useCurrent = false)
                        val oldTilePx = (100.dp * oldZoom).roundToPx().coerceAtLeast(1)
                        val newTilePx = (100.dp * newZoom).roundToPx().coerceAtLeast(1)
                        val oldGeometry =
                            tableHorizontalGeometry(
                                columns,
                                viewportWidth,
                                oldTilePx,
                                maxOf(edgePx, extraX * oldTilePx),
                                paddingPx,
                            )
                        val newGeometry =
                            tableHorizontalGeometry(
                                columns,
                                viewportWidth,
                                newTilePx,
                                maxOf(edgePx, extraX * newTilePx),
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
}

private fun Modifier.tableMousePan(
    view: TableViewportState,
    maxOffset: Float,
    rectangleActive: Boolean,
): Modifier = with(view) {
    this@tableMousePan
        .pointerInput(maxOffset, vertical, rectangleActive) {
            if (rectangleActive) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.type != PointerType.Mouse ||
                    !currentEvent.buttons.isPrimaryPressed
                ) {
                    return@awaitEachGesture
                }
                val started = awaitTouchSlopOrCancellation(down.id) { change, beyond ->
                    horizontalOffset = (horizontalOffset - beyond.x).coerceIn(0f, maxOffset)
                    vertical.dispatchRawDelta(-beyond.y)
                    change.consume()
                }
                if (started != null) {
                    drag(started.id) { change ->
                        val movement = change.positionChange()
                        horizontalOffset = (horizontalOffset - movement.x).coerceIn(0f, maxOffset)
                        vertical.dispatchRawDelta(-movement.y)
                        change.consume()
                    }
                }
            }
        }
}
