@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.buildFailureDatabase
import dev.ponkotuapps.picTsumu.common.model.DEFAULT_PREVIEW_MAX_PIXELS
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import kotlinx.coroutines.flow.MutableStateFlow

/** UIの契約は本番と同じ。試験に不要な操作のスタブは、このテスト用境界にだけ置く。 */
@Composable
internal fun TestPicTsumuScreen(
    state: PicTsumuUiState,
    preferences: AppPref = AppPref(PrefStoreMock()),
    previewScreenSize: IntSize = IntSize(4096, 4096),
    onChooseImage: (Int, Int) -> Unit = { _, _ -> },
    onRemoveImage: (Int, Int) -> Unit = { _, _ -> },
    onCellSettings: (Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit = { _, _, _, _ -> },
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
    outputFolderType: OutputFolderType = OutputFolderType.Android,
    onChooseDesktopOutputDirectory: () -> Unit = {},
    onDestinationSpaceBytes: (String) -> Long = { 1L shl 40 },
    onOutputNameChange: (String) -> Unit = state::updateOutputName,
    onOutputFolderChange: (String) -> Unit = { preferences.androidOutputFolder.set(it) },
    onOutputSettingsChange: (ProjectTable.OutputSettings) -> Unit = state::updateOutputSettings,
    onSave: () -> Unit = {},
    onPreview: (Int, Int) -> Unit = { width, height ->
        state.enqueuePreview(
            state.table,
            width,
            height,
            preferences.layoutOptions(),
            preferences.previewMaxPixels.value.takeIf { it > 0 } ?: DEFAULT_PREVIEW_MAX_PIXELS,
        ) { state.previewImage = ImageBitmap(1, 1) }
    },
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
        val scope = rememberCoroutineScope()
        val androidFolder = preferences.androidOutputFolder.state().value
        val directory = if (outputFolderType == OutputFolderType.Android) androidFolder else desktopOutputDirectory
        val folder = remember { MutableStateFlow(directory) }
        SideEffect { folder.value = directory }
        val savedImage = rememberUpdatedState(
            SavedImagePresentation(
                message = savedImageMessage?.let { UiText.Literal(it) },
                actionMessage = savedImageActionMessage,
                actions = savedImageActions,
            ),
        )
        val currentDismissSavedImage = rememberUpdatedState(onDismissSavedImage)
        val importProgress = ImageImportProgress(
            copiedBytes = importCopiedBytes,
            cancelEnabled = importCancelEnabled,
        )
        val imageImportState = remember { MutableStateFlow(importProgress) }
        SideEffect { imageImportState.value = importProgress }
        val currentCancelSave = rememberUpdatedState(onCancel)
        val currentCancelImport = rememberUpdatedState(onCancelImport)
        val controller = remember(state, scope, preferences, outputFolderType) {
            PicTsumuController(
                uiState = state,
                preferences = preferences,
                dispatchers = testDispatchers,
                dialogContext = scope.coroutineContext,
                createTableController = { parent ->
                    TestTableController(
                        parent,
                        onChooseImage = onChooseImage,
                        onRemoveImage = onRemoveImage,
                        onCellSettings = onCellSettings,
                        onResetTable = onResetTable,
                        onUpdateCellDefaults = onUpdateCellDefaults,
                        onMoveCells = onMoveCells,
                        onSwapImages = onSwapImages,
                        onLoadThumbnail = onLoadThumbnail,
                    )
                },
                createSaveController = { parent ->
                    TestSaveController(
                        parent,
                        outputFolderType = outputFolderType,
                        outputFolder = folder,
                        onOutputNameChange = onOutputNameChange,
                        onOutputFolderChange = onOutputFolderChange,
                        onOutputSettingsChange = onOutputSettingsChange,
                        onSave = onSave,
                        onPreview = onPreview,
                        onCheckSource = onCheckSource,
                        onWorkSpaceBytes = onWorkSpaceBytes,
                        onChooseDesktopOutputDirectory = onChooseDesktopOutputDirectory,
                        onDestinationSpaceBytes = onDestinationSpaceBytes,
                    )
                },
                createSettingsController = { parent ->
                    TestSettingsController(
                        parent,
                        failureDatabase = { failureDatabase },
                        platformSettings = platformSettings,
                    )
                },
                createAdvancedController = { TestAdvancedController(it) },
                createDialogController = { parent ->
                    TestDialogController(parent, dialogState, savedImage) { currentDismissSavedImage.value() }
                },
                createOperationController = {
                    TestOperationController(
                        it,
                        imageImport = imageImportState,
                        cancelSave = { currentCancelSave.value() },
                        cancelImport = { currentCancelImport.value() },
                    )
                },
            )
        }
        val colors = selectedAppColors(preferences)
        AppTheme(colors) {
            PicTsumuScreen(
                picTsumuController = controller,
                colors = colors,
                previewSizeLimit = remember { mutableStateOf(previewScreenSize) },
            )
        }
    }
}
