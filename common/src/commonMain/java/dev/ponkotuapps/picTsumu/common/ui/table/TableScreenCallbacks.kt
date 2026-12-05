package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable

/** 表の操作・画像読込みをプラットフォーム側へ委譲するコールバック集合。 */
data class TableScreenCallbacks(
    val onChooseImage: (Int, Int) -> Unit,
    val onRemoveImage: (Int, Int) -> Unit,
    val onRemoveSelectedImages: (Set<ProjectTable.Point>, ProjectTable) -> Unit,
    val onResetTable: (ProjectTable) -> Unit,
    val onCellSettings: (Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit,
    val onResetCellSettings: (Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable) -> Unit,
    val onUpdateCellDefaults: (ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit,
    val onPatchCellSettings: (Set<ProjectTable.Point>, ImageSettingsPatch, ProjectTable) -> Unit,
    val onEditGrid: (GridEdit, Int, ProjectTable) -> Unit,
    val onMoveCells: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit,
    val onSwapImages: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit,
    val onMergeCells: (Set<ProjectTable.Point>, ProjectTable) -> Unit,
    val onUnmergeCell: (Int, Int, ProjectTable) -> Unit,
    val onLoadThumbnail: (String) -> ImageBitmap?,
    val onImageDropTarget: @Composable (Int, Int, Color) -> Modifier = { _, _, _ -> Modifier },
)
