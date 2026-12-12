package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.runtime.State
import androidx.compose.ui.unit.Dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColors
import dev.ponkotuapps.picTsumu.common.util.enableAlpha

/** Render inputs shared by lazy row cells and the separately drawn merged-cell overlay. */
internal class TableGridContext(
    val state: PicTsumuUiState,
    private val editorState: State<EditorSnapshot>,
    val actions: TableActions,
    val tableController: TableController,
    val canChooseImage: Boolean,
    val sharedImagePending: Boolean,
    val rectangleActive: Boolean,
    val appColors: AppColors,
    val tileSize: Dp,
    val tilePx: Int,
    val edgePx: Int,
    val viewportWidth: Int,
    val scrollPx: Int,
    val geometry: TableHorizontalGeometry,
    val visibleColumns: IntRange,
    val firstColumnOffset: Int,
    val afterLastOffset: Int,
    val leftEdgeOffset: Int,
    val verticalGeometry: TableVerticalGeometry,
) {
    val editorSnapshot get() = editorState.value
    val table get() = actions.table
    val cells get() = actions.cells
    val choosingMove get() = actions.choosingMove
    val choosingSwap get() = actions.choosingSwap
    val choosingTarget get() = actions.choosingTarget
    val dropHighlightColor get() = appColors.fgAccent
    val cellIconTint = appColors.fgMain.enableAlpha(canChooseImage && !editorSnapshot.isBusy)
    val showEdges = choosingTarget || !editorSnapshot.selecting

    fun showEdgeTarget(x: Int, y: Int) = showEdges && targetAllowed(x, y)
    fun targetAllowed(x: Int, y: Int) = actions.targetAllowed(x, y)
    fun isSource(point: ProjectTable.Point) = actions.isSource(point)
    fun chooseDestination(x: Int, y: Int) = actions.chooseDestination(x, y)
    fun openCellMenu(x: Int, y: Int) = actions.openCellMenu(x, y)
}
