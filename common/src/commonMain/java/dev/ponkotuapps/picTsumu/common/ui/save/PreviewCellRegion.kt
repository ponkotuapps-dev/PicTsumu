package dev.ponkotuapps.picTsumu.common.ui.save

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import dev.ponkotuapps.picTsumu.common.model.DrawBounds
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.previewPlan
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.dialog.editCell
import dev.ponkotuapps.picTsumu.common.ui.dialogRegistry
import dev.ponkotuapps.picTsumu.common.ui.dialogScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/** Image-only hit regions in the exact coordinate system of the rendered preview. */
internal data class PreviewCellRegion(val cell: ProjectTable.Point, val bounds: DrawBounds)

internal fun PreviewRequestKey.cellRegions(): List<PreviewCellRegion> {
    val indices = mutableMapOf<Int, ProjectTable.Point>()
    val plan = TableLayout.previewPlan(layout, "/preview", "/work", width, height, options, maxPixels) { cell, index ->
        indices[index] = cell
    }
    val (w, h) = requireNotNull(plan.outputSize())

    // Match the renderer's pixel-center rule; a subpixel rectangle may not draw any pixels.
    fun edge(value: Float, limit: Int): Float =
        ceil(value.toString().toDouble() - 0.5).coerceIn(0.0, limit.toDouble()).toFloat() / limit
    return indices.mapNotNull { (index, cell) ->
        val b = requireNotNull(plan.commands[index].visibleBounds)
        val left = edge(b.left, w)
        val top = edge(b.top, h)
        val right = edge(b.right, w)
        val bottom = edge(b.bottom, h)
        if (left < right && top < bottom) PreviewCellRegion(cell, DrawBounds(left, top, right, bottom)) else null
    }
}

internal fun List<PreviewCellRegion>.cellAt(point: Offset): ProjectTable.Point? =
    lastOrNull { (_, b) -> point.x >= b.left && point.x < b.right && point.y >= b.top && point.y < b.bottom }?.cell

/** Use the same dialog/commit path as the table tab, never edit a stale preview. */
@Composable
internal fun rememberPreviewCellEditor(
    controller: PicTsumuController,
    key: PreviewRequestKey,
): (Offset) -> Unit {
    val state = controller.uiState
    val registry = dialogRegistry()
    val scope = dialogScope()
    val tableController = controller.tableController
    var regions by remember(key) { mutableStateOf(emptyList<PreviewCellRegion>()) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(key) {
        regions = withContext(controller.dispatchers.io) {
            runCatching { key.cellRegions() }.getOrDefault(emptyList())
        }
    }
    return { point ->
        val current = state.snapshot.value
        val ready = !editing && !current.isBusy && current.loadStatus == LoadStatus.READY &&
            current.previewRequestKey == key && current.previewImage != null && current.previewError == null &&
            PreviewRequestKey.create(current.table, key.width, key.height, key.options, key.maxPixels) == key
        if (ready) {
            val target = regions.cellAt(point)
            val table = current.table.detached()
            val cell = target?.let { hit -> table.cells.firstOrNull { it.x == hit.x && it.y == hit.y } }
            if (cell != null) {
                editing = true
                scope.launch {
                    try {
                        registry.editCell(cell to table, tableController::onLoadThumbnail, true)?.let {
                            tableController.onCellSettings(cell.x, cell.y, it, table)
                        }
                    } finally {
                        editing = false
                    }
                }
            }
        }
    }
}
