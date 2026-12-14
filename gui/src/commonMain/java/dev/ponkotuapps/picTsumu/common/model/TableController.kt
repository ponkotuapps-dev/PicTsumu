package dev.ponkotuapps.picTsumu.common.model

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import kotlinx.coroutines.withContext

/** 表の操作を担当する。プラットフォーム固有の操作は派生クラスで実装する。 */
abstract class TableController(
    override val picTsumuController: PicTsumuController,
) : HasPicTsumuController {
    abstract fun onChooseImage(x: Int, y: Int)

    open fun onRemoveImage(x: Int, y: Int) {
        editTable(OperationError.REMOVE, cleanup = true) { removeImage(x, y) }
    }

    open fun onRemoveSelectedImages(points: Set<ProjectTable.Point>, expected: ProjectTable) {
        editTable(OperationError.REMOVE, expected, cleanup = true) { removeImages(points) }
    }

    open fun onResetTable(expected: ProjectTable) {
        editTable(OperationError.RESET, expected, cleanup = true) { resetAllCells() }
    }

    open fun onCellSettings(x: Int, y: Int, settings: ProjectTable.ImageSettings, expected: ProjectTable) {
        editTable(OperationError.CELL_SETTINGS, expected, saveUnchanged = false) { updateImageSettings(x, y, settings) }
    }

    open fun onResetCellSettings(
        points: Set<ProjectTable.Point>,
        defaults: ProjectTable.ImageSettings,
        expected: ProjectTable,
    ) {
        editTable(
            OperationError.CELL_SETTINGS,
            expected,
            saveUnchanged = false
        ) { resetImageSettings(points, defaults) }
    }

    open fun onUpdateCellDefaults(
        new: ProjectTable.ImageSettings,
        old: ProjectTable.ImageSettings,
        apply: Boolean,
        expected: ProjectTable,
    ) {
        editTable(OperationError.CELL_SETTINGS, expected, saveUnchanged = false) {
            prepareCellDefaults(picTsumuController.preferences, new, old, apply)
        }
    }

    open fun onPatchCellSettings(
        points: Set<ProjectTable.Point>,
        patch: ImageSettingsPatch,
        expected: ProjectTable,
    ) {
        editTable(OperationError.CELL_SETTINGS, expected, saveUnchanged = false) { patchImageSettings(points, patch) }
    }

    open fun onAxisSize(row: Boolean, index: Int, size: ProjectTable.AxisSize, expected: ProjectTable) {
        editTable(OperationError.GRID_EDIT, expected, saveUnchanged = false) { updateAxisSize(row, index, size) }
    }

    open fun onEditGrid(operation: GridEdit, index: Int, expected: ProjectTable) {
        editTable(OperationError.GRID_EDIT, expected) { editGrid(operation, index) }
    }

    open fun onMoveCells(
        selected: Set<ProjectTable.Point>,
        target: ProjectTable.Point,
        expected: ProjectTable,
    ) {
        editTable(OperationError.MOVE, expected, cleanup = true) { prepareMove(selected, target).apply() }
    }

    open fun onSwapImages(
        selected: Set<ProjectTable.Point>,
        target: ProjectTable.Point,
        expected: ProjectTable,
    ) {
        editTable(OperationError.SWAP, expected) { prepareSwap(selected, target).apply() }
    }

    open fun onMergeCells(selected: Set<ProjectTable.Point>, expected: ProjectTable) {
        editTable(OperationError.MERGE, expected, cleanup = true) { prepareMerge(selected).apply() }
    }

    open fun onUnmergeCell(x: Int, y: Int, expected: ProjectTable) {
        editTable(OperationError.MERGE, expected) { unmergeAt(x, y) }
    }

    abstract fun onLoadThumbnail(imageFile: String): ImageBitmap?

    @Composable
    abstract fun onImageDropTarget(x: Int, y: Int, color: Color): Modifier

    /** 永続化済みの表を排他的に読み、変換・保存・必要な画像回収まで行う。 */
    protected abstract fun editStoredTable(
        cleanup: Boolean,
        saveUnchanged: Boolean,
        transform: ProjectTable.() -> ProjectTable,
    ): ProjectTable

    /** 保存結果に応じ、管理画像の回収警告を通知する。 */
    protected abstract suspend fun reportCleanupWarnings(succeeded: Boolean)

    /** 表編集エラーの記録と共通編集状態への通知。 */
    private fun reportEditFailure(error: OperationError, failure: Throwable) {
        reportFailure(failure)
        picTsumuController.uiState.setOperationError(error, failure.message ?: failure.toString())
    }

    /** 表の編集を直列実行し、確定済みの結果を共通画面状態に反映する。 */
    private fun editTable(
        error: OperationError,
        expected: ProjectTable? = null,
        cleanup: Boolean = false,
        saveUnchanged: Boolean = true,
        operation: ProjectTable.() -> ProjectTable,
    ) {
        val state = picTsumuController.uiState
        if (state.isNotLoaded) return
        state.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            var succeeded = false
            try {
                val table = withContext(picTsumuController.dispatchers.io) {
                    editStoredTable(cleanup, saveUnchanged) {
                        if (expected != null) requireSameCellContent(expected)
                        operation()
                    }
                }
                state.replaceTableWhileBusy(table, BusyReason.EDITING_TABLE)
                succeeded = true
            } catch (failure: Throwable) {
                reportEditFailure(error, failure)
            } finally {
                if (cleanup) reportCleanupWarnings(succeeded)
            }
        }
    }
}
