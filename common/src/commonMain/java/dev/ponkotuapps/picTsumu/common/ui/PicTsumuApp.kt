package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.resources.archive_confirm
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.developer
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.loading
import dev.ponkotuapps.picTsumu.common.resources.project_load_failed
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.shared_image_select_cell
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.ui.advanced.DeveloperScreen
import dev.ponkotuapps.picTsumu.common.ui.dialog.ErrorDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavePermissionDeniedDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavedImageDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.dialog.showFailureHistory
import dev.ponkotuapps.picTsumu.common.ui.dialog.showOssInfo
import dev.ponkotuapps.picTsumu.common.ui.icon.DownloadIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.GridOnIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.QuestionMarkIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.SettingsIcon
import dev.ponkotuapps.picTsumu.common.ui.progress.ArchiveProgressOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.ImageImportOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.SaveProgressOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import dev.ponkotuapps.picTsumu.common.ui.progress.blockedByWindowProgress
import dev.ponkotuapps.picTsumu.common.ui.progress.windowProgressKind
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreen
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreen
import dev.ponkotuapps.picTsumu.common.ui.table.TableBusyOverlay
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreen
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColors
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun ProjectLoadStatus(failed: Boolean) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Text(
            when {
                failed -> stringResource(Res.string.project_load_failed)
                else -> stringResource(Res.string.loading)
            },
        )
    }
}

/** 長い通知を短縮し、UTF-16 のサロゲートペアを分断しない。 */
internal fun shortSnackbarMessage(message: String): String {
    if (message.length <= 160) return message
    var end = 157
    if (message[end - 1] in '\uD800'..'\uDBFF' && message[end] in '\uDC00'..'\uDFFF') end--
    return message.take(end) + "…"
}

@Composable
fun PicTsumuApp(
    state: PicTsumuUiState = remember { PicTsumuUiState() },
    preferences: AppPref,
    colors: AppColors,
    previewScreenSize: IntSize = IntSize(4096, 4096),
    onChooseImage: (Int, Int) -> Unit,
    onImageDropTarget: @Composable (Int, Int, Color) -> Modifier = { _, _, _ -> Modifier },
    onRemoveImage: (Int, Int) -> Unit,
    onRemoveSelectedImages: (Set<ProjectTable.Point>, ProjectTable) -> Unit,
    onResetTable: (ProjectTable) -> Unit,
    onCellSettings: (Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit,
    onResetCellSettings: (Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable) -> Unit,
    onPatchCellSettings: (Set<ProjectTable.Point>, ImageSettingsPatch, ProjectTable) -> Unit,
    onUpdateCellDefaults: (ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit,
    platformSettings: @Composable (Boolean) -> Unit = {},
    platformDialogs: @Composable () -> Unit = {},
    appearanceSettings: @Composable (Boolean) -> Unit = {},
    loadOssInfo: suspend () -> List<String>,
    onEditGrid: (GridEdit, Int, ProjectTable) -> Unit,
    onMoveCells: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit,
    onSwapImages: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit,
    onMergeCells: (Set<ProjectTable.Point>, ProjectTable) -> Unit,
    onUnmergeCell: (Int, Int, ProjectTable) -> Unit,
    onLoadThumbnail: (String) -> ImageBitmap?,
    onCheckSource: (String) -> Boolean,
    onWorkSpaceBytes: () -> Long,
    temporaryWorkBytes: Long? = null,
    onRefreshTemporaryWork: () -> Unit,
    onClearTemporaryWork: () -> Unit,
    desktopOutputDirectory: String? = null,
    showDesktopOutputFolder: Boolean = false,
    showAndroidOutputFolder: Boolean = false,
    onChooseDesktopOutputDirectory: () -> Unit = {},
    onDestinationSpaceBytes: (String) -> Long,
    onDestinationNameExists: (String, String) -> Boolean = { _, _ -> false },
    canChooseImage: Boolean = true,
    sharedImagePending: Boolean = false,
    onCancelSharedImage: () -> Unit = {},
    canEditOutputName: Boolean = true,
    onOutputNameChange: (String) -> Unit,
    onOutputFolderChange: (String) -> Unit = {},
    onOutputSettingsChange: (ProjectTable.OutputSettings) -> Unit,
    onSave: () -> Unit,
    onPreview: (Int, Int) -> Unit,
    previewEnabled: Boolean = true,
    previewImage: ImageBitmap? = null,
    previewLoading: Boolean = false,
    previewError: String? = null,
    onCancel: () -> Unit = {},
    cancelEnabled: Boolean = false,
    importCopiedBytes: Long? = null,
    onCancelImport: () -> Unit = {},
    importCancelEnabled: Boolean = false,
    importGeneratingThumbnail: Boolean = false,
    importThumbnailProgress: Pair<Long, Long>? = null,
    saving: Boolean = false,
    permissionDenied: Boolean = false,
    onDismissPermission: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    progress: Pair<Long, Long>? = null,
    processLog: String? = null,
    errorMessage: String? = null,
    saveMessage: String? = null,
    onDismissSaveMessage: () -> Unit = {},
    savedImageMessage: String? = null,
    savedImageActionMessage: String? = null,
    onDismissSavedImage: () -> Unit = {},
    savedImageActions: @Composable ColumnScope.() -> Unit = {},
    failureDatabase: FailureDatabase? = null,
    failureHistoryAvailable: Boolean = false,
    openFailureHistory: Boolean = false,
    onFailureHistoryOpened: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onExportArchive: () -> Unit,
    onChooseArchive: () -> Unit,
    archiveConfirmationPending: Boolean = false,
    onConfirmArchive: () -> Unit = {},
    onDismissArchive: () -> Unit = {},
    contentRegistry: ContentRegistry = remember { ContentRegistry() },
    dialogScope: CoroutineScope = rememberDialogScope(),
    archiveMessage: String? = null,
    onDismissArchiveMessage: () -> Unit = {},
) {
    DisposableEffect(contentRegistry) {
        onDispose { contentRegistry.cancelTransient() }
    }
    val editorSnapshot by state.snapshot.collectAsState()
    val dragControl by preferences.dragControl.flow.collectAsState(preferences.dragControl.value)
    var showingFailureHistory by remember { mutableStateOf(false) }
    fun openFailureHistoryDialog() {
        val database = failureDatabase ?: return
        if (showingFailureHistory) return
        showingFailureHistory = true
        dialogScope.launch {
            try {
                contentRegistry.showFailureHistory(database)
            } finally {
                showingFailureHistory = false
            }
        }
    }

    val snackbar = remember { SnackbarHostState() }
    val historyLabel = stringResource(Res.string.failure_history)
    LaunchedEffect(archiveMessage) {
        if (archiveMessage != null) {
            snackbar.showSnackbar(archiveMessage, withDismissAction = true, duration = SnackbarDuration.Long)
            onDismissArchiveMessage()
        }
    }
    LaunchedEffect(saveMessage, failureHistoryAvailable) {
        if (saveMessage != null) {
            val showHistory = failureHistoryAvailable && failureDatabase != null
            val result = snackbar.showSnackbar(
                shortSnackbarMessage(saveMessage),
                actionLabel = if (showHistory) historyLabel else null,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed && showHistory) openFailureHistoryDialog()
            onDismissSaveMessage()
        }
    }
    LaunchedEffect(openFailureHistory, failureDatabase) {
        if (openFailureHistory && failureDatabase != null) {
            openFailureHistoryDialog()
            onFailureHistoryOpened()
        }
    }
    val confirmArchive by rememberUpdatedState(onConfirmArchive)
    val dismissArchive by rememberUpdatedState(onDismissArchive)
    LaunchedEffect(archiveConfirmationPending, contentRegistry, dialogScope) {
        if (archiveConfirmationPending) {
            val job = dialogScope.launch {
                if (contentRegistry.dialogConfirm(Res.string.archive_confirm)) confirmArchive() else dismissArchive()
            }
            try {
                job.join()
            } finally {
                job.cancel()
            }
        }
    }
    AppTheme(colors) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().background(colors.bgMain).safeDrawingPadding(),
        ) {
            val appWidth = maxWidth
            val appHeight = maxHeight
            val progressKind = windowProgressKind(saving, importCopiedBytes, editorSnapshot.busyReason)
            val windowProgress = progressKind != null
            CompositionLocalProvider(
                LocalContentRegistry provides contentRegistry,
                LocalDialogScope provides dialogScope,
                LocalDialogEditingEnabled provides !editorSnapshot.isBusy,
                LocalDialogMetadataEnabled provides (canEditOutputName && editorSnapshot.canEditOutputMetadata),
            ) {
                Surface(modifier = Modifier.fillMaxSize().blockedByWindowProgress(windowProgress)) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            val screens = listOf(
                                Triple(Screen.Table, Res.string.table, GridOnIcon),
                                Triple(Screen.Save, Res.string.save, DownloadIcon),
                                Triple(Screen.Settings, Res.string.settings, SettingsIcon),
                                Triple(Screen.Developer, Res.string.developer, QuestionMarkIcon),
                            )

                            // タブ-ストリップ
                            Box(
                                Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .widthIn(max = 500.dp)
                                    .fillMaxWidth()
                                    .testTag("navigation-tabs"),
                            ) {
                                val selected = screens.indexOfFirst { it.first == editorSnapshot.screen }
                                val minWidth = (48 * screens.size).dp

                                @Composable
                                fun ScreenTabs() {
                                    screens.forEach { (screen, label, icon) ->
                                        Tab(
                                            selected = editorSnapshot.screen == screen,
                                            enabled = !windowProgress,
                                            onClick = { if (!windowProgress) state.select(screen) },
                                            icon = { Icon(icon, contentDescription = stringResource(label)) },
                                        )
                                    }
                                }

                                when {
                                    appWidth < minWidth -> {
                                        SecondaryScrollableTabRow(
                                            selectedTabIndex = selected,
                                            edgePadding = 0.dp,
                                            containerColor = TabRowDefaults.primaryContainerColor,
                                            contentColor = TabRowDefaults.primaryContentColor,
                                        ) { ScreenTabs() }
                                    }

                                    else -> {
                                        SecondaryTabRow(
                                            selectedTabIndex = selected,
                                            containerColor = TabRowDefaults.primaryContainerColor,
                                            contentColor = TabRowDefaults.primaryContentColor,
                                        ) { ScreenTabs() }
                                    }
                                }
                            }

                            // 共有された画像をどこに置くか促すガイド表示
                            if (sharedImagePending) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.shared_image_select_cell),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    TextButton(onClick = onCancelSharedImage, enabled = !windowProgress) {
                                        Text(stringResource(Res.string.cancel))
                                    }
                                }
                            }
                            val showBusy = editorSnapshot.isBusy &&
                                editorSnapshot.busyReason != BusyReason.PICKING_IMAGE &&
                                editorSnapshot.busyReason != BusyReason.PICKING_DESTINATION &&
                                !windowProgress
                            val busyProgress = when (editorSnapshot.busyReason) {
                                BusyReason.PREVIEW -> editorSnapshot.previewProgress
                                else -> progress
                            }

                            // タブ別の表示
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when (editorSnapshot.screen) {
                                    Screen.Settings -> SettingsScreen(
                                        preferences = preferences,
                                        enabled = !editorSnapshot.isBusy && !windowProgress,
                                        onFailureHistory = { openFailureHistoryDialog() },
                                        temporaryWorkBytes = temporaryWorkBytes,
                                        onRefreshTemporaryWork = onRefreshTemporaryWork,
                                        onClearTemporaryWork = onClearTemporaryWork,
                                        platformSettings = platformSettings,
                                        appearanceSettings = appearanceSettings,
                                        onOssInfo = { dialogScope.launch { contentRegistry.showOssInfo(loadOssInfo) } },
                                        showFailureHistory = failureDatabase != null,
                                    )

                                    Screen.Table -> TableScreen(
                                        state = state,
                                        dragControl = dragControl,
                                        onDragControlChange = preferences.dragControl::set,
                                        preferences = preferences,
                                        onChooseImage = onChooseImage,
                                        onRemoveImage = onRemoveImage,
                                        onRemoveSelectedImages = onRemoveSelectedImages,
                                        onResetTable = onResetTable,
                                        onCellSettings = onCellSettings,
                                        onResetCellSettings = onResetCellSettings,
                                        onUpdateCellDefaults = onUpdateCellDefaults,
                                        onPatchCellSettings = onPatchCellSettings,
                                        onEditGrid = onEditGrid,
                                        onMoveCells = onMoveCells,
                                        onSwapImages = onSwapImages,
                                        onMergeCells = onMergeCells,
                                        onUnmergeCell = onUnmergeCell,
                                        onLoadThumbnail = onLoadThumbnail,
                                        canChooseImage = canChooseImage && !windowProgress,
                                        sharedImagePending = sharedImagePending,
                                        onImageDropTarget = onImageDropTarget,
                                    )

                                    Screen.Save -> SaveScreen(
                                        state = state,
                                        preferences = preferences,
                                        previewScreenSize = previewScreenSize,
                                        canEditOutputName = canEditOutputName,
                                        onOutputNameChange = onOutputNameChange,
                                        onOutputFolderChange = onOutputFolderChange,
                                        onOutputSettingsChange = onOutputSettingsChange,
                                        onSave = onSave,
                                        onPreview = onPreview,
                                        previewImage = previewImage,
                                        previewLoading = previewLoading,
                                        previewError = previewError,
                                        processLog = processLog,
                                        onCheckSource = onCheckSource,
                                        onWorkSpaceBytes = onWorkSpaceBytes,
                                        desktopOutputDirectory = desktopOutputDirectory,
                                        onChooseDesktopOutputDirectory = onChooseDesktopOutputDirectory,
                                        onDestinationSpaceBytes = onDestinationSpaceBytes,
                                        onDestinationNameExists = onDestinationNameExists,
                                        showDesktopOutputFolder = showDesktopOutputFolder,
                                        showAndroidOutputFolder = showAndroidOutputFolder,
                                        previewEnabled = previewEnabled,
                                        appHeight = appHeight,
                                    )

                                    Screen.Developer -> DeveloperScreen(
                                        enabled = !editorSnapshot.isBusy && !windowProgress,
                                        onExport = onExportArchive,
                                        onImport = onChooseArchive,
                                    )
                                }
                                // プレビュー更新中のプレビュータブ以外での表示
                                if (showBusy &&
                                    !(editorSnapshot.screen == Screen.Save &&
                                        editorSnapshot.busyReason == BusyReason.PREVIEW)
                                ) {
                                    TableBusyOverlay(busyProgress, onCancel, showCancel = cancelEnabled)
                                }
                            }
                        }
                        SnackbarHost(
                            hostState = snackbar,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .safeDrawingPadding()
                                .padding(16.dp),
                        )
                    }
                }
                // 進捗が最優先。保留中の要求はRegistryに残し、表示だけを停止する。
                if (!windowProgress) {
                    contentRegistry.Compose()
                    platformDialogs()
                    SavedImageDialog(
                        message = savedImageMessage,
                        hasError = errorMessage != null,
                        actionMessage = savedImageActionMessage,
                        onDismiss = onDismissSavedImage,
                        actions = savedImageActions,
                    )
                    SavePermissionDeniedDialog(
                        visible = permissionDenied,
                        onDismiss = onDismissPermission,
                        onOpenSettings = onOpenAppSettings,
                    )
                    ErrorDialog(
                        message = errorMessage,
                        showingFailureHistory = showingFailureHistory,
                        onDismiss = onDismissError,
                        isSaveError = failureHistoryAvailable && failureDatabase != null,
                        onOpenFailureHistory = {
                            onDismissError()
                            openFailureHistoryDialog()
                        },
                    )
                }
                // 進捗未受信時から優先順位に従って1種類のモーダルを表示する。
                SaveProgressOverlay(
                    visible = progressKind == WindowProgressKind.SAVE,
                    progress = progress,
                    processLog = processLog,
                    onCancel = onCancel,
                    showCancel = saving,
                    cancelEnabled = cancelEnabled,
                )
                ImageImportOverlay(
                    visible = progressKind == WindowProgressKind.IMAGE_IMPORT,
                    bytes = importCopiedBytes,
                    onCancel = onCancelImport,
                    generatingThumbnail = importGeneratingThumbnail,
                    thumbnailProgress = importThumbnailProgress,
                    cancelEnabled = importCancelEnabled,
                )
                ArchiveProgressOverlay(
                    kind = progressKind,
                )
            }
        }
    }
}
