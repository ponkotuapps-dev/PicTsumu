package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableController
import dev.ponkotuapps.picTsumu.common.model.editGrid
import dev.ponkotuapps.picTsumu.common.model.updateAxisSize

/** UI テストのための明示的な操作スタブ。 */
internal class TestTableController(
    picTsumuController: PicTsumuController,
    onChooseImage: (Int, Int) -> Unit = { _, _ -> },
    onRemoveImage: (Int, Int) -> Unit = { _, _ -> },
    onCellSettings: (Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit = { _, _, _, _ -> },
    onResetTable: (ProjectTable) -> Unit = {},
    onUpdateCellDefaults: (ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit =
        { _, _, _, _ -> },
    onMoveCells: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit = { _, _, _ -> },
    onSwapImages: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit = { _, _, _ -> },
    onLoadThumbnail: (String) -> ImageBitmap? = { null },
) : TableController(picTsumuController) {
    private val chooseImageAction = onChooseImage
    private val removeImageAction = onRemoveImage
    private val cellSettingsAction = onCellSettings
    private val resetTableAction = onResetTable
    private val updateCellDefaultsAction = onUpdateCellDefaults
    private val moveCellsAction = onMoveCells
    private val swapImagesAction = onSwapImages
    private val loadThumbnailAction = onLoadThumbnail

    override fun onChooseImage(x: Int, y: Int) = chooseImageAction(x, y)

    override fun onRemoveImage(x: Int, y: Int) = removeImageAction(x, y)

    override fun onRemoveSelectedImages(points: Set<ProjectTable.Point>, expected: ProjectTable) = Unit

    override fun onResetTable(expected: ProjectTable) = resetTableAction(expected)

    override fun onCellSettings(x: Int, y: Int, settings: ProjectTable.ImageSettings, expected: ProjectTable) =
        cellSettingsAction(x, y, settings, expected)

    override fun onResetCellSettings(
        points: Set<ProjectTable.Point>,
        defaults: ProjectTable.ImageSettings,
        expected: ProjectTable,
    ) = Unit

    override fun onUpdateCellDefaults(
        new: ProjectTable.ImageSettings,
        old: ProjectTable.ImageSettings,
        apply: Boolean,
        expected: ProjectTable,
    ) = updateCellDefaultsAction(new, old, apply, expected)

    override fun onPatchCellSettings(
        points: Set<ProjectTable.Point>,
        patch: ImageSettingsPatch,
        expected: ProjectTable,
    ) = Unit

    override fun onAxisSize(row: Boolean, index: Int, size: ProjectTable.AxisSize, expected: ProjectTable) {
        picTsumuController.uiState.replaceTable(expected.updateAxisSize(row, index, size))
    }

    override fun onEditGrid(operation: GridEdit, index: Int, expected: ProjectTable) {
        picTsumuController.uiState.replaceTable(expected.editGrid(operation, index))
    }

    override fun onMoveCells(
        selected: Set<ProjectTable.Point>,
        target: ProjectTable.Point,
        expected: ProjectTable,
    ) = moveCellsAction(selected, target, expected)

    override fun onSwapImages(
        selected: Set<ProjectTable.Point>,
        target: ProjectTable.Point,
        expected: ProjectTable,
    ) = swapImagesAction(selected, target, expected)

    override fun onMergeCells(selected: Set<ProjectTable.Point>, expected: ProjectTable) = Unit

    override fun onUnmergeCell(x: Int, y: Int, expected: ProjectTable) = Unit

    override fun onLoadThumbnail(imageFile: String): ImageBitmap? = loadThumbnailAction(imageFile)

    @Composable
    override fun onImageDropTarget(x: Int, y: Int, color: Color): Modifier = Modifier

    override fun editStoredTable(
        cleanup: Boolean,
        saveUnchanged: Boolean,
        transform: ProjectTable.() -> ProjectTable,
    ): ProjectTable = error("Unexpected persistence in UI test")

    override suspend fun reportCleanupWarnings(succeeded: Boolean) = Unit
}
