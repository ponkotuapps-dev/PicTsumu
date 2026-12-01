package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_confirm
import dev.ponkotuapps.picTsumu.common.resources.importing_archive
import dev.ponkotuapps.picTsumu.common.resources.exporting_archive
import dev.ponkotuapps.picTsumu.common.resources.saving_image
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.copy_saved_file
import dev.ponkotuapps.picTsumu.common.resources.developer
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.loading
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image
import dev.ponkotuapps.picTsumu.common.resources.open_settings
import dev.ponkotuapps.picTsumu.common.resources.process_log
import dev.ponkotuapps.picTsumu.common.resources.project_load_failed
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.save_permission_denied
import dev.ponkotuapps.picTsumu.common.resources.saved_image_actions
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.share_saved_image
import dev.ponkotuapps.picTsumu.common.resources.shared_image_select_cell
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.ui.advanced.DeveloperScreen
import dev.ponkotuapps.picTsumu.common.ui.dialog.FailureHistoryDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.ImageImportDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.WindowProgressDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.OssInfoDialog
import dev.ponkotuapps.picTsumu.common.ui.icon.DownloadIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.GridOnIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.QuestionMarkIcon
import dev.ponkotuapps.picTsumu.common.ui.icon.SettingsIcon
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreen
import dev.ponkotuapps.picTsumu.common.ui.table.TableBusyOverlay
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreen
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreen
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

@Composable
fun ProjectLoadStatus(failed: Boolean) {
    MaterialTheme {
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
    preferences: AppPref? = null,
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
    appearanceSettings: @Composable (Boolean) -> Unit = {},
    loadOssInfo: suspend () -> List<String>,
    onEditGrid: (GridEdit, Int, ProjectTable) -> Unit,
    onMoveCells: (Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit,
    onSwapImages: (ProjectTable.Point, ProjectTable.Point, ProjectTable) -> Unit,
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
    onOpenSavedImage: () -> Unit = {},
    showOpenSavedImage: Boolean = false,
    savedImageMessage: String? = null,
    onDismissSavedImage: () -> Unit = {},
    onShareSavedImage: () -> Unit = {},
    showShareSavedImage: Boolean = false,
    savedImageShareByClipboard: Boolean = false,
    onDarkThemeChanged: (Boolean) -> Unit = {},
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
    archiveMessage: String? = null,
    onDismissArchiveMessage: () -> Unit = {},
) {
    val editorSnapshot by state.snapshot.collectAsState()
    var showingFailureHistory by remember { mutableStateOf(false) }
    var showingOssInfo by remember { mutableStateOf(false) }
    val theme by (preferences?.theme?.flow
        ?: kotlinx.coroutines.flow.flowOf(AppTheme.System)).collectAsState(AppTheme.System)
    val dark = when (theme) {
        AppTheme.System -> isSystemInDarkTheme(); AppTheme.Light -> false; AppTheme.Dark -> true
    }
    val themeCallback by rememberUpdatedState(onDarkThemeChanged)
    LaunchedEffect(dark) { themeCallback(dark) }
    val snackbar = remember { SnackbarHostState() }
    val historyLabel = stringResource(Res.string.failure_history)
    val openImageLabel = stringResource(Res.string.open_saved_image)
    val savedActionsLabel = stringResource(Res.string.saved_image_actions)
    val openSavedImage by rememberUpdatedState(onOpenSavedImage)
    val shareSavedImageAvailable by rememberUpdatedState(showShareSavedImage)
    val openSavedImageAvailable by rememberUpdatedState(showOpenSavedImage)
    var desktopSavedMessage by remember { mutableStateOf<String?>(null) }
    var desktopActionMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(archiveMessage) {
        if (archiveMessage != null) {
            snackbar.showSnackbar(archiveMessage, withDismissAction = true, duration = SnackbarDuration.Long)
            onDismissArchiveMessage()
        }
    }
    LaunchedEffect(saveMessage, failureHistoryAvailable) {
        if (saveMessage != null && desktopSavedMessage != null && saveMessage != desktopSavedMessage && !failureHistoryAvailable) {
            desktopActionMessage = saveMessage
            onDismissSaveMessage()
        } else if (saveMessage != null) {
            val showHistory = failureHistoryAvailable && failureDatabase != null
            val snackbarMessage = shortSnackbarMessage(saveMessage)
            val result = snackbar.showSnackbar(
                snackbarMessage,
                actionLabel = if (showHistory) historyLabel else if (shareSavedImageAvailable) savedActionsLabel else if (openSavedImageAvailable) openImageLabel else null,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (showHistory) showingFailureHistory = true
                else if (shareSavedImageAvailable) desktopSavedMessage = saveMessage
                else if (openSavedImageAvailable) openSavedImage()
            }
            onDismissSaveMessage()
        }
    }
    LaunchedEffect(openFailureHistory, failureDatabase) {
        if (openFailureHistory && failureDatabase != null) {
            showingFailureHistory = true
            onFailureHistoryOpened()
        }
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        if (showingFailureHistory && failureDatabase != null) FailureHistoryDialog(failureDatabase) {
            showingFailureHistory = false
        }
        val shownSavedMessage = savedImageMessage ?: desktopSavedMessage
        if (shownSavedMessage != null && errorMessage == null) {
            val dismiss = {
                if (savedImageMessage != null) onDismissSavedImage() else {
                    desktopSavedMessage = null
                    desktopActionMessage = null
                }
            }
            AlertDialog(
                onDismissRequest = dismiss,
                text = {
                    Column {
                        Text(
                            shownSavedMessage,
                            modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                        )
                        desktopActionMessage?.takeIf { savedImageMessage == null }?.let {
                            Spacer(Modifier.height(12.dp))
                            Text(it, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                },
                confirmButton = {
                    FlowRow {
                        if (showOpenSavedImage) TextButton(onClick = { onOpenSavedImage() }) {
                            Text(stringResource(Res.string.open_saved_image))
                        }
                        if (showShareSavedImage) TextButton(
                            onClick = {
                                desktopActionMessage = null; onShareSavedImage()
                            },
                        ) {
                            Text(stringResource(if (savedImageShareByClipboard) Res.string.copy_saved_file else Res.string.share_saved_image))
                        }
                        TextButton(onClick = dismiss) { Text(stringResource(Res.string.close)) }
                    }
                },
            )
        }
        if (permissionDenied) {
            AlertDialog(
                onDismissRequest = onDismissPermission,
                text = { Text(stringResource(Res.string.save_permission_denied)) },
                confirmButton = { TextButton(onClick = onOpenAppSettings) { Text(stringResource(Res.string.open_settings)) } },
                dismissButton = { TextButton(onClick = onDismissPermission) { Text(stringResource(Res.string.cancel)) } },
            )
        }
        if (errorMessage != null && !showingFailureHistory) {
            AlertDialog(
                onDismissRequest = onDismissError,
                confirmButton = {
                    Row {
                        if (failureHistoryAvailable && failureDatabase != null) TextButton(
                            onClick = {
                                onDismissError(); showingFailureHistory = true
                            },
                        ) { Text(stringResource(Res.string.failure_history)) }
                        TextButton(onClick = onDismissError) { Text(stringResource(Res.string.close)) }
                    }
                },
                text = {
                    Text(
                        errorMessage,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                    )
                },
            )
        }
        val windowProgress = saving || importCopiedBytes != null || editorSnapshot.busyReason in setOf(
            BusyReason.SAVING, BusyReason.IMPORTING_IMAGE, BusyReason.IMPORTING_ARCHIVE, BusyReason.EXPORTING_ARCHIVE,
        )
        if (archiveConfirmationPending && !windowProgress) {
            AlertDialog(
                onDismissRequest = onDismissArchive,
                text = { Text(stringResource(Res.string.archive_confirm)) },
                confirmButton = { TextButton(onClick = onConfirmArchive) { Text(stringResource(Res.string.ok)) } },
                dismissButton = { TextButton(onClick = onDismissArchive) { Text(stringResource(Res.string.cancel)) } },
            )
        }
        if (showingOssInfo) OssInfoDialog(loadOssInfo) { showingOssInfo = false }
        Surface(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                    val screens = listOf(
                        Triple(Screen.Table, Res.string.table, GridOnIcon),
                        Triple(Screen.Save, Res.string.save, DownloadIcon),
                        Triple(Screen.Settings, Res.string.settings, SettingsIcon),
                        Triple(Screen.Developer, Res.string.developer, QuestionMarkIcon),
                    )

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
                    BoxWithConstraints(
                        Modifier.align(Alignment.CenterHorizontally).widthIn(max = 500.dp)
                            .fillMaxWidth().testTag("navigation-tabs"),
                    ) {
                        val selected = screens.indexOfFirst { it.first == editorSnapshot.screen }
                        val minWidth = (48 * screens.size).dp
                        if (maxWidth < minWidth) {
                            ScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp) { ScreenTabs() }
                        } else {
                            TabRow(selectedTabIndex = selected) { ScreenTabs() }
                        }
                    }
                    if (sharedImagePending) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(Res.string.shared_image_select_cell),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onClick = onCancelSharedImage) { Text(stringResource(Res.string.cancel)) }
                        }
                    }
                    val showBusy = editorSnapshot.isBusy && editorSnapshot.busyReason != BusyReason.PICKING_IMAGE &&
                        editorSnapshot.busyReason != BusyReason.PICKING_DESTINATION && !windowProgress
                    val busyProgress =
                        if (editorSnapshot.busyReason == BusyReason.PREVIEW) editorSnapshot.previewProgress else progress
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (editorSnapshot.screen) {
                            Screen.Settings -> SettingsScreen(
                                preferences,
                                !editorSnapshot.isBusy,
                                { showingFailureHistory = true },
                                temporaryWorkBytes,
                                onRefreshTemporaryWork,
                                onClearTemporaryWork,
                                platformSettings,
                                appearanceSettings,
                                { showingOssInfo = true },
                                showFailureHistory = failureDatabase != null,
                            )

                            Screen.Table -> {
                                TableScreen(
                                    state,
                                    preferences,
                                    onChooseImage,
                                    onRemoveImage,
                                    onRemoveSelectedImages,
                                    onResetTable,
                                    onCellSettings,
                                    onResetCellSettings,
                                    onUpdateCellDefaults,
                                    onPatchCellSettings,
                                    onEditGrid,
                                    onMoveCells,
                                    onSwapImages,
                                    onMergeCells,
                                    onUnmergeCell,
                                    onLoadThumbnail,
                                    canChooseImage,
                                    sharedImagePending,
                                    onImageDropTarget,
                                )
                            }

                            Screen.Save -> SaveScreen(
                                state,
                                preferences,
                                previewScreenSize,
                                canEditOutputName,
                                onOutputNameChange,
                                onOutputFolderChange,
                                onOutputSettingsChange,
                                onSave,
                                onPreview,
                                previewImage,
                                previewLoading,
                                previewError,
                                processLog,
                                onCheckSource,
                                onWorkSpaceBytes,
                                desktopOutputDirectory,
                                onChooseDesktopOutputDirectory,
                                onDestinationSpaceBytes,
                                onDestinationNameExists,
                                showDesktopOutputFolder = showDesktopOutputFolder,
                                showAndroidOutputFolder = showAndroidOutputFolder,
                                previewEnabled = previewEnabled,
                            )

                            Screen.Developer -> DeveloperScreen(!editorSnapshot.isBusy, onExportArchive, onChooseArchive)
                        }
                        // プレビューは保存タブ内の進捗を利用し、他のタブでは内容だけを覆う。
                        if (showBusy && !(editorSnapshot.screen == Screen.Save && editorSnapshot.busyReason == BusyReason.PREVIEW)) {
                            TableBusyOverlay(busyProgress, onCancel, showCancel = cancelEnabled)
                        }
                    }
                }
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp),
                )
            }
        }
        // 受付直後から完了まで、進捗データがまだない場合も含めて全画面をモーダルに覆う。
        when {
            saving || editorSnapshot.busyReason == BusyReason.SAVING -> {
                val logScroll = rememberScrollState()
                LaunchedEffect(processLog) { logScroll.scrollTo(logScroll.maxValue) }
                WindowProgressDialog(
                    title = stringResource(Res.string.saving_image),
                    onCancel = onCancel,
                    showCancel = saving,
                    cancelEnabled = cancelEnabled,
                ) {
                    if (progress != null && progress.second > 0) {
                        Text(renderProgressText(progress))
                        if (isPostProcessing(progress.first, progress.second)) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(
                                progress = { (progress.first.toFloat() / progress.second.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else CircularProgressIndicator()
                    if (!processLog.isNullOrBlank()) {
                        Text(stringResource(Res.string.process_log), style = MaterialTheme.typography.titleSmall)
                        Text(processLog, Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(logScroll),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            importCopiedBytes != null || editorSnapshot.busyReason == BusyReason.IMPORTING_IMAGE ->
                ImageImportDialog(importCopiedBytes, onCancelImport, importGeneratingThumbnail, importThumbnailProgress,
                    cancelEnabled = importCancelEnabled)
            editorSnapshot.busyReason == BusyReason.IMPORTING_ARCHIVE ||
                editorSnapshot.busyReason == BusyReason.EXPORTING_ARCHIVE -> WindowProgressDialog(
                    title = stringResource(if (editorSnapshot.busyReason == BusyReason.IMPORTING_ARCHIVE)
                        Res.string.importing_archive else Res.string.exporting_archive),
                ) { CircularProgressIndicator() }
        }

    }
}

/** 表のツールバー・セル全体を覆い、サイズを変えずに入力を禁止する。 */
