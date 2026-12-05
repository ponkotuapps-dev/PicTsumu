package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.unit.IntRect
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.table.rectangleSelectionPoints

/** 選択を空にして複数選択モードを開始する。 */
fun PicTsumuUiState.startSelection() {
    updateEditorSnapshot {
        it.checkEditable()
        it.copy(selectedCells = emptySet(), selecting = true)
    }
}

/** 選択を消去して複数選択モードを終了する。 */
fun PicTsumuUiState.endSelection() {
    updateEditorSnapshot { it.copy(selectedCells = emptySet(), selecting = false) }
}

/** 指定セルの選択を切り替え、結合セルは内部全体を一度に切り替える。 */
fun PicTsumuUiState.toggleSelection(x: Int, y: Int) {
    updateEditorSnapshot {
        it.checkEditable()
        check(it.selecting)
        require(x in 0 until it.table.columns && y in 0 until it.table.rows)
        val merge =
            it.table.merges.firstOrNull { merge -> x in merge.left..merge.right && y in merge.top..merge.bottom }
        val point = if (merge == null) ProjectTable.Point(x, y) else ProjectTable.Point(merge.left, merge.top)
        val deselect = point in it.selectedCells
        val selected = it.selectedCells.toMutableSet()
        if (merge == null) {
            if (deselect) selected.remove(point) else selected.add(point)
        } else {
            for (row in merge.top..merge.bottom) for (column in merge.left..merge.right) {
                val member = ProjectTable.Point(column, row)
                if (deselect) selected.remove(member) else selected.add(member)
            }
        }
        it.copy(selectedCells = selected)
    }
}

/** 矩形内の選択状態を一括で反転して複数選択モードに入る。 */
internal fun PicTsumuUiState.toggleRectangleSelection(bounds: IntRect, expectedRevision: Long) {
    updateEditorSnapshot {
        if (it.loadStatus != LoadStatus.READY || it.isBusy || it.table.revision !=
            expectedRevision
        ) {
            return@updateEditorSnapshot it
        }
        val points = it.table.rectangleSelectionPoints(bounds)
        if (points.isEmpty()) return@updateEditorSnapshot it
        val selected = it.selectedCells.toMutableSet()
        for (point in points) if (!selected.add(point)) selected.remove(point)
        it.copy(selecting = true, selectedCells = selected)
    }
}
