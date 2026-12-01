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
import dev.ponkotuapps.picTsumu.common.resources.processing
import dev.ponkotuapps.picTsumu.common.resources.project_load_failed
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.save_permission_denied
import dev.ponkotuapps.picTsumu.common.resources.saved_image_actions
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.share_saved_image
import dev.ponkotuapps.picTsumu.common.resources.shared_image_select_cell
import dev.ponkotuapps.picTsumu.common.resources.stop
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.ui.advanced.DeveloperScreen
import dev.ponkotuapps.picTsumu.common.ui.dialog.FailureHistoryDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.ImageImportDialog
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
    onChooseImage: ((Int, Int) -> Unit)? = null,
    onImageDropTarget: (@Composable (Int, Int, Color) -> Modifier)? = null,
    onRemoveImage: ((Int, Int) -> Unit)? = null,
    onRemoveSelectedImages: ((Set<ProjectTable.Point>, ProjectTable) -> Unit)? = null,
    onResetTable: ((ProjectTable) -> Unit)? = null,
    onCellSettings: ((Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit)? = null,
    onResetCellSettings: ((Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable) -> Unit)? = null,
    onPatchCellSettings: ((Set<ProjectTable.Point>, ImageSettingsPatch, ProjectTable) -> Unit)? = null,
    onUpdateCellDefaults: ((ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit)? = null,
    platformSettings: (@Composable (Boolean) -> Unit)? = null,
    appearanceSettings: (@Composable (Boolean) -> Unit)? = null,
    loadOssInfo: (suspend () -> List<String>)? = null,
    onEditGrid: ((GridEdit, Int, ProjectTable) -> Unit)? = null,
    onMoveCells: ((Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit)? = null,
    onSwapImages: ((ProjectTable.Point, ProjectTable.Point, ProjectTable) -> Unit)? = null,
    onMergeCells: ((Set<ProjectTable.Point>, ProjectTable) -> Unit)? = null,
    onUnmergeCell: ((Int, Int, ProjectTable) -> Unit)? = null,
    onLoadThumbnail: ((String) -> ImageBitmap?)? = null,
    onCheckSource: ((String) -> Boolean)? = null,
    onWorkSpaceBytes: (() -> Long)? = null,
    temporaryWorkBytes: Long? = null,
    onRefreshTemporaryWork: (() -> Unit)? = null,
    onClearTemporaryWork: (() -> Unit)? = null,
    desktopOutputDirectory: String? = null,
    onChooseDesktopOutputDirectory: (() -> Unit)? = null,
    onDestinationSpaceBytes: ((String) -> Long)? = null,
    onDestinationNameExists: ((String, String) -> Boolean)? = null,
    canChooseImage: Boolean = true,
    sharedImagePending: Boolean = false,
    onCancelSharedImage: () -> Unit = {},
    canEditOutputName: Boolean = true,
    onOutputNameChange: ((String) -> Unit)? = null,
    onOutputFolderChange: ((String) -> Unit)? = null,
    onOutputSettingsChange: ((ProjectTable.OutputSettings) -> Unit)? = null,
    onSave: (() -> Unit)? = null,
    onPreview: ((Int, Int) -> Unit)? = null,
    previewImage: ImageBitmap? = null,
    previewLoading: Boolean = false,
    previewError: String? = null,
    onCancel: (() -> Unit)? = null,
    importCopiedBytes: Long? = null,
    onCancelImport: (() -> Unit)? = null,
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
    onOpenSavedImage: (() -> Unit)? = null,
    savedImageMessage: String? = null,
    onDismissSavedImage: () -> Unit = {},
    onShareSavedImage: (() -> Unit)? = null,
    savedImageShareByClipboard: Boolean = false,
    onDarkThemeChanged: (Boolean) -> Unit = {},
    failureDatabase: FailureDatabase? = null,
    failureHistoryAvailable: Boolean = false,
    openFailureHistory: Boolean = false,
    onFailureHistoryOpened: () -> Unit = {},
    onDismissError: () -> Unit = {},
    onExportArchive: (() -> Unit)? = null,
    onChooseArchive: (() -> Unit)? = null,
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
    val shareSavedImage by rememberUpdatedState(onShareSavedImage)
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
                actionLabel = if (showHistory) historyLabel else if (shareSavedImage != null) savedActionsLabel else if (openSavedImage != null) openImageLabel else null,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (showHistory) showingFailureHistory = true
                else if (shareSavedImage != null) desktopSavedMessage = saveMessage
                else openSavedImage?.invoke()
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
                        if (onOpenSavedImage != null) TextButton(onClick = { onOpenSavedImage() }) {
                            Text(stringResource(Res.string.open_saved_image))
                        }
                        if (onShareSavedImage != null) TextButton(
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
        if (saving) {
            val logScroll = rememberScrollState()
            LaunchedEffect(processLog) { logScroll.scrollTo(logScroll.maxValue) }
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(Res.string.processing)) },
                text = {
                    Column {
                        if (progress != null && progress.second > 0) {
                            Text(renderProgressText(progress))
                            if (isPostProcessing(
                                    progress.first,
                                    progress.second,
                                )
                            ) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(
                                progress = {
                                    (progress.first.toFloat() / progress.second.toFloat()).coerceIn(
                                        0f,
                                        1f,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else CircularProgressIndicator()
                        if (!processLog.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(Res.string.process_log), style = MaterialTheme.typography.titleSmall)
                            Text(
                                processLog,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(logScroll),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { onCancel?.invoke() }, enabled = onCancel != null) {
                        Text(stringResource(Res.string.cancel))
                    }
                },
            )
        }
        if (importCopiedBytes != null) {
            ImageImportDialog(importCopiedBytes, onCancelImport, importGeneratingThumbnail, importThumbnailProgress)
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
        if (archiveConfirmationPending) {
            AlertDialog(
                onDismissRequest = onDismissArchive,
                text = { Text(stringResource(Res.string.archive_confirm)) },
                confirmButton = { TextButton(onClick = onConfirmArchive) { Text(stringResource(Res.string.ok)) } },
                dismissButton = { TextButton(onClick = onDismissArchive) { Text(stringResource(Res.string.cancel)) } },
            )
        }
        if (showingOssInfo && loadOssInfo != null) OssInfoDialog(loadOssInfo) { showingOssInfo = false }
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
                                onClick = { state.select(screen) },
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
                        editorSnapshot.busyReason != BusyReason.PICKING_DESTINATION && !saving
                    val busyProgress =
                        if (editorSnapshot.busyReason == BusyReason.PREVIEW) editorSnapshot.previewProgress else progress
                    // 表の表示位置を変えず、保存タブのプレビュー内の進捗とも重複させない。
                    if (showBusy && editorSnapshot.screen != Screen.Table &&
                        !(editorSnapshot.screen == Screen.Save && editorSnapshot.busyReason == BusyReason.PREVIEW)
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (busyProgress != null) renderProgressText(busyProgress) else stringResource(Res.string.processing))
                            if (onCancel != null) TextButton(onClick = onCancel) { Text(stringResource(Res.string.stop)) }
                        }
                    }
                    when (editorSnapshot.screen) {
                        Screen.Settings -> SettingsScreen(
                            preferences,
                            !editorSnapshot.isBusy,
                            if (failureDatabase != null) ({ showingFailureHistory = true }) else null,
                            temporaryWorkBytes,
                            onRefreshTemporaryWork,
                            onClearTemporaryWork,
                            platformSettings,
                            appearanceSettings,
                            if (loadOssInfo != null) ({ showingOssInfo = true }) else null,
                        )

                        Screen.Table -> Box(Modifier.weight(1f).fillMaxWidth()) {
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
                            if (showBusy) TableBusyOverlay(busyProgress, onCancel)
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
                        )

                        Screen.Developer -> DeveloperScreen(!editorSnapshot.isBusy, onExportArchive, onChooseArchive)
                    }
                }
                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp),
                )
            }
        }
    }
}

/** 表のツールバー・セル全体を覆い、サイズを変えずに入力を禁止する。 */
