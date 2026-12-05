@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.buildFailureDatabase
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors

/** UIの契約は本番と同じ。試験に不要な操作のスタブは、このテスト用境界にだけ置く。 */
@Composable
internal fun TestPicTsumuApp(
    state: PicTsumuUiState,
    preferences: AppPref = AppPref(PrefStoreMock()),
    previewScreenSize: IntSize = IntSize(4096, 4096),
    onChooseImage: (Int, Int) -> Unit = { _, _ -> },
    onRemoveImage: (Int, Int) -> Unit = { _, _ -> },
    onResetTable: (ProjectTable) -> Unit = {},
    onUpdateCellDefaults: (
        ProjectTable.ImageSettings,
        ProjectTable.ImageSettings,
        Boolean,
        ProjectTable
    ) -> Unit = { _, _, _, _ -> },
    onMoveCells: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit = { _, _, _ -> },
    onSwapImages: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit = { _, _, _ -> },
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
    onCancel: () -> Unit = {},
    importCopiedBytes: Long? = null,
    onCancelImport: () -> Unit = {},
    importCancelEnabled: Boolean = false,
    dialogState: State<AppDialogState> = remember { mutableStateOf(AppDialogState()) },
    savedImageMessage: String? = null,
    savedImageActionMessage: String? = null,
    onDismissSavedImage: () -> Unit = {},
    savedImageActions: @Composable ColumnScope.() -> Unit = {},
) {
    val failureDatabase = remember {
        buildFailureDatabase(Room.inMemoryDatabaseBuilder<FailureDatabase>(), dispatchers = testDispatchers)
    }
    DisposableEffect(failureDatabase) {
        onDispose { failureDatabase.close() }
    }
    WithTestDispatchers {
        val colors = selectedAppColors(preferences)
        AppTheme(colors) {
            PicTsumuApp(
                failureDatabase = failureDatabase,
                state = state,
                preferences = preferences,
                colors = colors,
                platformConfig = AppPlatformConfig(
                    previewScreenSize = previewScreenSize,
                    showDesktopOutputFolder = showDesktopOutputFolder,
                    showAndroidOutputFolder = showAndroidOutputFolder,
                ),
                tableScreenCallbacks = TableScreenCallbacks(
                    onChooseImage = onChooseImage,
                    onRemoveImage = onRemoveImage,
                    onRemoveSelectedImages = { _, _ -> },
                    onResetTable = onResetTable,
                    onCellSettings = { _, _, _, _ -> },
                    onResetCellSettings = { _, _, _ -> },
                    onUpdateCellDefaults = onUpdateCellDefaults,
                    onPatchCellSettings = { _, _, _ -> },
                    onEditGrid = { _, _, _ -> },
                    onMoveCells = onMoveCells,
                    onSwapImages = onSwapImages,
                    onMergeCells = { _, _ -> },
                    onUnmergeCell = { _, _, _ -> },
                    onLoadThumbnail = onLoadThumbnail,
                ),
                settingsCallbacks = SettingsScreenCallbacks(
                    loadOssInfo = { emptyList() },
                    onRefreshTemporaryWork = {},
                    onClearTemporaryWork = {},
                    platformSettings = platformSettings,
                ),
                saveScreenCallbacks = SaveScreenCallbacks(
                    onOutputNameChange = onOutputNameChange,
                    onOutputFolderChange = onOutputFolderChange,
                    onOutputSettingsChange = onOutputSettingsChange,
                    onSave = onSave,
                    onPreview = onPreview,
                    onCheckSource = onCheckSource,
                    onWorkSpaceBytes = onWorkSpaceBytes,
                    onChooseDesktopOutputDirectory = onChooseDesktopOutputDirectory,
                    onDestinationSpaceBytes = onDestinationSpaceBytes,
                ),
                interactionState = rememberUpdatedState(
                    AppInteractionState(
                        previewEnabled = previewEnabled,
                    ),
                ),
                desktopOutputFolder = rememberUpdatedState(desktopOutputDirectory),
                operationCallbacks = AppOperationCallbacks(
                    onCancelSave = onCancel,
                    onCancelImport = onCancelImport,
                ),
                imageImport = rememberUpdatedState(
                    ImageImportProgress(
                        copiedBytes = importCopiedBytes,
                        cancelEnabled = importCancelEnabled,
                    ),
                ),
                advancedCallbacks = AdvancedScreenCallbacks(
                    onExport = {},
                    onImport = {},
                ),
                savedImage = rememberUpdatedState(
                    SavedImagePresentation(
                        message = savedImageMessage?.let { UiText.Literal(it) },
                        actionMessage = savedImageActionMessage,
                        actions = savedImageActions,
                    ),
                ),
                dialogState = dialogState,
                dialogCallbacks = AppDialogCallbacks(
                    onDismissSavedImage = onDismissSavedImage,
                ),
            )
        }
    }
}
