package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref

/** UIの契約は本番と同じ。試験に不要な操作のスタブは、このテスト用境界にだけ置く。 */
@Composable
internal fun TestPicTsumuApp(
    state: PicTsumuUiState,
    preferences: AppPref? = null,
    previewScreenSize: IntSize = IntSize(4096, 4096),
    onChooseImage: (Int, Int) -> Unit = { _, _ -> },
    onRemoveImage: (Int, Int) -> Unit = { _, _ -> },
    onResetTable: (ProjectTable) -> Unit = {},
    onUpdateCellDefaults: (ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit = { _, _, _, _ -> },
    onMoveCells: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit = { _, _, _ -> },
    onSwapImages: (ProjectTable.Point, ProjectTable.Point, ProjectTable) -> Unit = { _, _, _ -> },
    onLoadThumbnail: (String) -> ImageBitmap? = { null },
    platformSettings: @Composable (Boolean) -> Unit = {},
    onCheckSource: (String) -> Boolean = { true },
    onWorkSpaceBytes: () -> Long = { 1L shl 40 },
    desktopOutputDirectory: String? = null,
    showDesktopOutputFolder: Boolean = false,
    showAndroidOutputFolder: Boolean = false,
    onChooseDesktopOutputDirectory: () -> Unit = {},
    onDestinationSpaceBytes: (String) -> Long = { 1L shl 40 },
    onOutputNameChange: (String) -> Unit = state::updateOutputName,
    onOutputFolderChange: (String) -> Unit = state::updateOutputFolder,
    onOutputSettingsChange: (ProjectTable.OutputSettings) -> Unit = state::updateOutputSettings,
    onSave: () -> Unit = {},
    onPreview: (Int, Int) -> Unit = { _, _ -> },
    previewEnabled: Boolean = false,
    previewImage: ImageBitmap? = null,
    previewLoading: Boolean = false,
    previewError: String? = null,
    onCancel: () -> Unit = {},
    cancelEnabled: Boolean = false,
    importCopiedBytes: Long? = null,
    onCancelImport: () -> Unit = {},
    importCancelEnabled: Boolean = false,
    saving: Boolean = false,
    progress: Pair<Long, Long>? = null,
) {
    PicTsumuApp(
        state = state, preferences = preferences, previewScreenSize = previewScreenSize,
        onChooseImage = onChooseImage, onRemoveImage = onRemoveImage,
        onRemoveSelectedImages = { _, _ -> }, onResetTable = onResetTable,
        onCellSettings = { _, _, _, _ -> }, onResetCellSettings = { _, _, _ -> },
        onPatchCellSettings = { _, _, _ -> }, onUpdateCellDefaults = onUpdateCellDefaults,
        onEditGrid = { _, _, _ -> }, onMoveCells = onMoveCells, onSwapImages = onSwapImages,
        onMergeCells = { _, _ -> }, onUnmergeCell = { _, _, _ -> }, onLoadThumbnail = onLoadThumbnail,
        platformSettings = platformSettings, loadOssInfo = { emptyList() },
        onRefreshTemporaryWork = {}, onClearTemporaryWork = {},
        onCheckSource = onCheckSource, onWorkSpaceBytes = onWorkSpaceBytes,
        desktopOutputDirectory = desktopOutputDirectory, showDesktopOutputFolder = showDesktopOutputFolder,
        showAndroidOutputFolder = showAndroidOutputFolder, onChooseDesktopOutputDirectory = onChooseDesktopOutputDirectory,
        onDestinationSpaceBytes = onDestinationSpaceBytes,
        onOutputNameChange = onOutputNameChange, onOutputFolderChange = onOutputFolderChange,
        onOutputSettingsChange = onOutputSettingsChange, onSave = onSave, onPreview = onPreview,
        previewEnabled = previewEnabled, previewImage = previewImage, previewLoading = previewLoading,
        previewError = previewError, onCancel = onCancel, cancelEnabled = cancelEnabled,
        importCopiedBytes = importCopiedBytes, onCancelImport = onCancelImport, importCancelEnabled = importCancelEnabled,
        saving = saving, progress = progress, onExportArchive = {}, onChooseArchive = {},
    )
}
