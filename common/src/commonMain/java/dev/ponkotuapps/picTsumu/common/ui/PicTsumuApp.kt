package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import dev.ponkotuapps.picTsumu.common.resources.*
import org.jetbrains.compose.resources.stringResource
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefItemLong
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.GridEdit
import dev.ponkotuapps.picTsumu.common.model.canRemoveRow
import dev.ponkotuapps.picTsumu.common.model.canRemoveColumn
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.OutputName
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareMerge
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ProjectLoadStatus(failed: Boolean) {
    MaterialTheme { Text(
        when {
            failed -> stringResource(Res.string.project_load_failed)
            else -> stringResource(Res.string.loading)
        }
    ) }
}

@Composable
fun ImageImportDialog(bytes: Long, onCancel: (() -> Unit)?, generatingThumbnail: Boolean = false, thumbnailProgress: Pair<Long, Long>? = null) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(Res.string.importing_image)) },
        text = { Column {
            if (generatingThumbnail) {
                Text(stringResource(Res.string.import_generating_thumbnail))
                if (thumbnailProgress != null) {
                    Text(stringResource(Res.string.import_thumbnail_rows, thumbnailProgress.first.toString(), thumbnailProgress.second.toString()))
                }
            } else {
                Text(stringResource(Res.string.import_copied_bytes, bytes.toString()))
            }
            Spacer(Modifier.height(8.dp))
            if (generatingThumbnail && thumbnailProgress != null) {
                LinearProgressIndicator(
                    progress = { thumbnailProgress.first.toFloat() / thumbnailProgress.second.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (onCancel == null) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(Res.string.import_cancelling))
            }
        } },
        confirmButton = { TextButton(onClick = { onCancel?.invoke() }, enabled = onCancel != null) { Text(stringResource(Res.string.cancel)) } },
    )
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
    loadOssInfo: (suspend () -> List<String>)? = null,
    onEditGrid: ((GridEdit, Int, ProjectTable) -> Unit)? = null,
    onMoveCells: ((Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit)? = null,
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
    val theme by (preferences?.theme?.flow ?: kotlinx.coroutines.flow.flowOf(AppTheme.System)).collectAsState(AppTheme.System)
    val dark = when (theme) { AppTheme.System -> isSystemInDarkTheme(); AppTheme.Light -> false; AppTheme.Dark -> true }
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
            val result = snackbar.showSnackbar(snackbarMessage, actionLabel = if (showHistory) historyLabel else if (shareSavedImage != null) savedActionsLabel else if (openSavedImage != null) openImageLabel else null,
                withDismissAction = true, duration = SnackbarDuration.Long)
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
        if (showingFailureHistory && failureDatabase != null) FailureHistoryDialog(failureDatabase) { showingFailureHistory = false }
        val shownSavedMessage = savedImageMessage ?: desktopSavedMessage
        if (shownSavedMessage != null && errorMessage == null) {
            val dismiss = {
                if (savedImageMessage != null) onDismissSavedImage() else {
                    desktopSavedMessage = null
                    desktopActionMessage = null
                }
            }
            AlertDialog(onDismissRequest = dismiss,
                text = {
                    Column {
                        Text(shownSavedMessage, modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()))
                        desktopActionMessage?.takeIf { savedImageMessage == null }?.let {
                            Spacer(Modifier.height(12.dp))
                            Text(it, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                },
                confirmButton = { FlowRow {
                    if (onOpenSavedImage != null) TextButton(onClick = { onOpenSavedImage() }) { Text(stringResource(Res.string.open_saved_image)) }
                    if (onShareSavedImage != null) TextButton(onClick = { desktopActionMessage = null; onShareSavedImage() }) {
                        Text(stringResource(if (savedImageShareByClipboard) Res.string.copy_saved_file else Res.string.share_saved_image))
                    }
                    TextButton(onClick = dismiss) { Text(stringResource(Res.string.close)) }
                } })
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
                            Text(stringResource(Res.string.processing_progress, progress.first.toString(), progress.second.toString()))
                            LinearProgressIndicator(progress = { (progress.first.toFloat() / progress.second.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        } else CircularProgressIndicator()
                        if (!processLog.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(Res.string.process_log), style = MaterialTheme.typography.titleSmall)
                            Text(processLog, modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(logScroll),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { onCancel?.invoke() }, enabled = onCancel != null) { Text(stringResource(Res.string.cancel)) } },
            )
        }
        if (importCopiedBytes != null) {
            ImageImportDialog(importCopiedBytes, onCancelImport, importGeneratingThumbnail, importThumbnailProgress)
        }
        if (errorMessage != null && !showingFailureHistory) {
            AlertDialog(
                onDismissRequest = onDismissError,
                confirmButton = { Row {
                    if (failureHistoryAvailable && failureDatabase != null) TextButton(onClick = { onDismissError(); showingFailureHistory = true }) { Text(stringResource(Res.string.failure_history)) }
                    TextButton(onClick = onDismissError) { Text(stringResource(Res.string.close)) }
                } },
                text = {
                    Text(errorMessage, modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()))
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
                val screens = listOf(Screen.Settings to stringResource(Res.string.settings), Screen.Table to stringResource(Res.string.table), Screen.Save to stringResource(Res.string.save), Screen.Developer to stringResource(Res.string.developer))
                @Composable fun ScreenTabs() {
                    screens.forEach { (screen, label) ->
                        Tab(
                            selected = editorSnapshot.screen == screen,
                            onClick = { state.select(screen) },
                            text = { Text(label) },
                        )
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val selected = screens.indexOfFirst { it.first == editorSnapshot.screen }
                    val minWidth = with(LocalDensity.current) { (96 * screens.size * fontScale).dp }
                    if (maxWidth < minWidth) {
                        ScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp) { ScreenTabs() }
                    } else {
                        TabRow(selectedTabIndex = selected) { ScreenTabs() }
                    }
                }
                if (sharedImagePending) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.shared_image_select_cell), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onCancelSharedImage) { Text(stringResource(Res.string.cancel)) }
                    }
                }
                if (editorSnapshot.isBusy && editorSnapshot.busyReason != BusyReason.PICKING_IMAGE &&
                    editorSnapshot.busyReason != BusyReason.PICKING_DESTINATION && !saving) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (progress != null) stringResource(Res.string.processing_progress, progress.first.toString(), progress.second.toString()) else stringResource(Res.string.processing))
                        if (onCancel != null) TextButton(onClick = onCancel) { Text(stringResource(Res.string.stop)) }
                    }
                }
                when (editorSnapshot.screen) {
                    Screen.Settings -> SettingsScreen(state, preferences, !editorSnapshot.isBusy, onUpdateCellDefaults, if (failureDatabase != null) ({ showingFailureHistory = true }) else null,
                        temporaryWorkBytes, onRefreshTemporaryWork, onClearTemporaryWork, platformSettings,
                        if (loadOssInfo != null) ({ showingOssInfo = true }) else null)
                    Screen.Table -> TableScreen(state, preferences, onChooseImage, onRemoveImage, onRemoveSelectedImages, onResetTable, onCellSettings, onResetCellSettings, onPatchCellSettings, onEditGrid, onMoveCells, onMergeCells, onUnmergeCell, onLoadThumbnail, canChooseImage, sharedImagePending, onImageDropTarget)
                    Screen.Save -> SaveScreen(state, preferences, canEditOutputName, onOutputNameChange, onOutputFolderChange, onOutputSettingsChange, onSave, onPreview, previewImage, previewLoading, previewError, processLog, onCheckSource, onWorkSpaceBytes, desktopOutputDirectory, onChooseDesktopOutputDirectory, onDestinationSpaceBytes, onDestinationNameExists)
                    Screen.Developer -> DeveloperScreen(!editorSnapshot.isBusy, onExportArchive, onChooseArchive)
                }
            }
            SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp))
          }
        }
    }
}

@Composable
private fun DeveloperScreen(enabled: Boolean, onExport: (() -> Unit)?, onImport: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(Res.string.developer), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(Res.string.archive_description), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onExport?.invoke() }, enabled = enabled && onExport != null) {
            Text(stringResource(Res.string.archive_export))
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { onImport?.invoke() }, enabled = enabled && onImport != null) {
            Text(stringResource(Res.string.archive_import))
        }
    }
}

@Composable
private fun SettingsScreen(state: PicTsumuUiState, preferences: AppPref?, enabled: Boolean,
    onUpdateCellDefaults: ((ProjectTable.ImageSettings, ProjectTable.ImageSettings, Boolean, ProjectTable) -> Unit)?,
    onFailureHistory: (() -> Unit)?, temporaryWorkBytes: Long?, onRefreshTemporaryWork: (() -> Unit)?, onClearTemporaryWork: (() -> Unit)?,
    platformSettings: (@Composable (Boolean) -> Unit)?, onOssInfo: (() -> Unit)?) {
    var confirmingTemporaryWork by remember { mutableStateOf(false) }
    val refreshTemporaryWork by rememberUpdatedState(onRefreshTemporaryWork)
    LaunchedEffect(Unit) { refreshTemporaryWork?.invoke() }
    if (confirmingTemporaryWork) AlertDialog(onDismissRequest = { confirmingTemporaryWork = false },
        text = { Text(stringResource(Res.string.temporary_work_confirm)) },
        confirmButton = { TextButton(enabled = enabled, onClick = { confirmingTemporaryWork = false; onClearTemporaryWork?.invoke() }) { Text(stringResource(Res.string.temporary_work_clear)) } },
        dismissButton = { TextButton(onClick = { confirmingTemporaryWork = false }) { Text(stringResource(Res.string.cancel)) } })
    var editingDefaults by remember { mutableStateOf<ProjectTable.ImageSettings?>(null) }
    var pendingDefaults by remember { mutableStateOf<Triple<ProjectTable.ImageSettings, ProjectTable.ImageSettings, ProjectTable>?>(null) }
    var invalidDefaults by remember { mutableStateOf(false) }
    if (invalidDefaults) AlertDialog(onDismissRequest = { invalidDefaults = false },
        text = { Text(stringResource(Res.string.invalid_cell_defaults)) },
        confirmButton = { TextButton(onClick = { invalidDefaults = false }) { Text(stringResource(Res.string.close)) } })
    editingDefaults?.let { old ->
        CellSettingsDialog(ProjectTable.Cell(0, 0, "/defaults", settings = old), null, showImage = false, enabled = enabled,
            onDismiss = { editingDefaults = null }, onConfirm = { new ->
                editingDefaults = null
                if (old != new) {
                    val snapshot = state.table.detached()
                    if (snapshot.cells.isEmpty()) onUpdateCellDefaults?.invoke(new, old, false, snapshot)
                    else pendingDefaults = Triple(new, old, snapshot)
                }
            })
    }
    pendingDefaults?.let { (new, old, snapshot) ->
        val labels = listOfNotNull(
            Res.string.pref_cell_padding_left.takeIf { new.padding.left != old.padding.left },
            Res.string.pref_cell_padding_top.takeIf { new.padding.top != old.padding.top },
            Res.string.pref_cell_padding_right.takeIf { new.padding.right != old.padding.right },
            Res.string.pref_cell_padding_bottom.takeIf { new.padding.bottom != old.padding.bottom },
            Res.string.pref_cell_background.takeIf { new.backgroundArgb != old.backgroundArgb },
            Res.string.pref_cell_size_limit_mode.takeIf { new.sizeLimit != old.sizeLimit },
        )
        AlertDialog(onDismissRequest = { pendingDefaults = null }, text = {
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                Text(stringResource(Res.string.cell_defaults_confirmation, snapshot.cells.size.toString()))
                Spacer(Modifier.height(8.dp))
                labels.forEach { Text("• " + stringResource(it)) }
            }
        }, confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(enabled = enabled, onClick = { pendingDefaults = null; onUpdateCellDefaults?.invoke(new, old, true, snapshot) }) { Text(stringResource(Res.string.apply_to_existing)) }
                TextButton(enabled = enabled, onClick = { pendingDefaults = null; onUpdateCellDefaults?.invoke(new, old, false, snapshot) }) { Text(stringResource(Res.string.defaults_only)) }
                TextButton(onClick = { pendingDefaults = null }) { Text(stringResource(Res.string.cancel)) }
            }
        })
    }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(Res.string.settings), style = MaterialTheme.typography.titleLarge)
        if (preferences != null) {
            Spacer(Modifier.height(12.dp))
            val theme by preferences.theme.flow.collectAsState(preferences.theme.value)
            Text(stringResource(Res.string.pref_theme), style = MaterialTheme.typography.titleMedium)
            Row {
                AppTheme.entries.forEach { option ->
                    val label = when (option) { AppTheme.System -> Res.string.pref_system; AppTheme.Light -> Res.string.pref_theme_light; AppTheme.Dark -> Res.string.pref_theme_dark }
                    FilterChip(selected = theme == option, onClick = { preferences.theme.set(option) }, enabled = enabled,
                        label = { Text(stringResource(label)) }, modifier = Modifier.padding(end = 8.dp))
                }
            }
            val statisticsLabel = stringResource(Res.string.pref_usage_statistics)
            val sendStatistics by preferences.sendUsageStatistics.flow.collectAsState(preferences.sendUsageStatistics.value)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.pref_usage_statistics), modifier = Modifier.weight(1f))
                Switch(checked = sendStatistics, onCheckedChange = { preferences.sendUsageStatistics.set(it) }, enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = statisticsLabel })
            }
            MinimumSizeField(preferences.emptyColumnWidth, enabled)
            Spacer(Modifier.height(8.dp))
            MinimumSizeField(preferences.emptyRowHeight, enabled)
            if (onUpdateCellDefaults != null) {
                Spacer(Modifier.height(16.dp))
                Text(stringResource(Res.string.pref_cell_defaults_desc), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { runCatching { preferences.defaultImageSettings() }.fold(
                    onSuccess = { editingDefaults = it }, onFailure = { invalidDefaults = true }) }, enabled = enabled) {
                    Text(stringResource(Res.string.edit_cell_defaults))
                }
            }
        }
        platformSettings?.invoke(enabled)
        if (onOssInfo != null) TextButton(onClick = onOssInfo) { Text(stringResource(Res.string.oss_title)) }
        if (onFailureHistory != null) TextButton(onClick = onFailureHistory, enabled = enabled) { Text(stringResource(Res.string.failure_history)) }
        if (onRefreshTemporaryWork != null && onClearTemporaryWork != null) {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(Res.string.pref_temporary_data), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.temporary_work_description), style = MaterialTheme.typography.bodyMedium)
            Text(if (temporaryWorkBytes == null) stringResource(Res.string.workspace_checking)
                else stringResource(Res.string.temporary_work_size, formatStorageSpace(temporaryWorkBytes)))
            FlowRow {
                TextButton(onClick = onRefreshTemporaryWork, enabled = enabled) { Text(stringResource(Res.string.temporary_work_refresh)) }
                TextButton(onClick = { confirmingTemporaryWork = true }, enabled = enabled && temporaryWorkBytes != null && temporaryWorkBytes > 0) {
                    Text(stringResource(Res.string.temporary_work_clear))
                }
            }
        }
    }
}

@Composable
private fun MinimumSizeField(item: PrefItemLong, enabled: Boolean) {
    val current by item.flow.collectAsState(item.value)
    var draft by remember(item, current) { mutableStateOf(current.toString()) }
    val parsed = draft.toLongOrNull()
    val valid = parsed != null && parsed >= 0
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it; val number = it.toLongOrNull(); if (number != null && number >= 0) item.set(number) },
        label = { Text(stringResource(item.titleId)) },
        supportingText = { if (!valid) Text(stringResource(Res.string.nonnegative_integer_required)) else item.descId?.let { Text(stringResource(it)) } },
        isError = !valid,
        enabled = enabled,
        singleLine = true,
    )
}

@Composable
private fun TableScreen(
    state: PicTsumuUiState,
    preferences: AppPref?,
    onChooseImage: ((Int, Int) -> Unit)?,
    onRemoveImage: ((Int, Int) -> Unit)?,
    onRemoveSelectedImages: ((Set<ProjectTable.Point>, ProjectTable) -> Unit)?,
    onResetTable: ((ProjectTable) -> Unit)?,
    onCellSettings: ((Int, Int, ProjectTable.ImageSettings, ProjectTable) -> Unit)?,
    onResetCellSettings: ((Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable) -> Unit)?,
    onPatchCellSettings: ((Set<ProjectTable.Point>, ImageSettingsPatch, ProjectTable) -> Unit)?,
    onEditGrid: ((GridEdit, Int, ProjectTable) -> Unit)?,
    onMoveCells: ((Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable) -> Unit)?,
    onMergeCells: ((Set<ProjectTable.Point>, ProjectTable) -> Unit)?,
    onUnmergeCell: ((Int, Int, ProjectTable) -> Unit)?,
    onLoadThumbnail: ((String) -> ImageBitmap?)?,
    canChooseImage: Boolean,
    sharedImagePending: Boolean,
    onImageDropTarget: (@Composable (Int, Int, Color) -> Modifier)?,
) {
    val editorSnapshot by state.snapshot.collectAsState()
    var horizontalOffset by remember { mutableFloatStateOf(0f) }
    var tableZoom by remember { mutableFloatStateOf(1f) }
    val vertical = rememberLazyListState()
    val tableKeyScope = rememberCoroutineScope()
    var tableFocused by remember { mutableStateOf(false) }
    var viewportWidth by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val table = editorSnapshot.table
    val dropHighlightColor = MaterialTheme.colorScheme.primary
    val cells = remember(table.cells) { table.cells.associateBy { it.x to it.y } }
    var selected by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var moving by remember { mutableStateOf<Set<ProjectTable.Point>?>(null) }
    var pendingMerge by remember { mutableStateOf<Pair<Set<ProjectTable.Point>, ProjectTable>?>(null) }
    var mergeError by remember { mutableStateOf(false) }
    var selectionMenu by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf<Triple<Set<ProjectTable.Point>, ProjectTable.Point, ProjectTable>?>(null) }
    var moveError by remember { mutableStateOf(false) }
    var bulkEditing by remember { mutableStateOf<Pair<Set<ProjectTable.Point>, ProjectTable>?>(null) }
    bulkEditing?.let { (points, snapshot) ->
        BulkCellSettingsDialog(points.size, enabled = !editorSnapshot.isBusy, onDismiss = { bulkEditing = null }, onConfirm = { patch ->
            bulkEditing = null
            onPatchCellSettings?.invoke(points, patch, snapshot)
        })
    }
    var removingSelection by remember { mutableStateOf<Pair<Set<ProjectTable.Point>, ProjectTable>?>(null) }
    removingSelection?.let { (points, snapshot) ->
        AlertDialog(onDismissRequest = { removingSelection = null },
            text = { Text(stringResource(Res.string.remove_selected_confirmation, points.size.toString())) },
            confirmButton = { TextButton(enabled = !editorSnapshot.isBusy, onClick = { removingSelection = null; onRemoveSelectedImages?.invoke(points, snapshot) }) { Text(stringResource(Res.string.remove)) } },
            dismissButton = { TextButton(onClick = { removingSelection = null }) { Text(stringResource(Res.string.cancel)) } })
    }
    var removing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var resetCells by remember { mutableStateOf<Triple<Set<ProjectTable.Point>, ProjectTable.ImageSettings, ProjectTable>?>(null) }
    var invalidDefaults by remember { mutableStateOf(false) }
    fun requestResetCells(points: Set<ProjectTable.Point>) {
        val actual = points.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
        if (actual.isEmpty()) return
        val defaults = runCatching { requireNotNull(preferences).defaultImageSettings() }
        defaults.fold(onSuccess = { resetCells = Triple(actual, it, table.detached()) }, onFailure = { invalidDefaults = true })
    }
    if (invalidDefaults) AlertDialog(onDismissRequest = { invalidDefaults = false },
        text = { Text(stringResource(Res.string.invalid_cell_defaults)) },
        confirmButton = { TextButton(onClick = { invalidDefaults = false }) { Text(stringResource(Res.string.close)) } })
    resetCells?.let { (points, defaults, snapshot) ->
        AlertDialog(onDismissRequest = { resetCells = null },
            text = { Text(stringResource(Res.string.reset_cell_settings_confirmation, points.size.toString())) },
            confirmButton = { TextButton(enabled = !editorSnapshot.isBusy, onClick = { resetCells = null; onResetCellSettings?.invoke(points, defaults, snapshot) }) { Text(stringResource(Res.string.reset_action)) } },
            dismissButton = { TextButton(onClick = { resetCells = null }) { Text(stringResource(Res.string.cancel)) } })
    }
    var editingCell by remember { mutableStateOf<Pair<ProjectTable.Cell, ProjectTable>?>(null) }
    editingCell?.let { (cell, snapshot) ->
        val thumbnail = rememberThumbnail(cell.imageFile, onLoadThumbnail)
        CellSettingsDialog(cell, thumbnail, enabled = !editorSnapshot.isBusy, onDismiss = { editingCell = null }, onConfirm = { settings ->
            editingCell = null
            onCellSettings?.invoke(cell.x, cell.y, settings, snapshot)
        })
    }
    var resetting by remember { mutableStateOf<ProjectTable?>(null) }
    resetting?.let { snapshot ->
        AlertDialog(
            onDismissRequest = { resetting = null },
            text = { Text(stringResource(Res.string.reset_table_confirmation)) },
            confirmButton = { TextButton(enabled = !editorSnapshot.isBusy, onClick = { resetting = null; onResetTable?.invoke(snapshot) }) { Text(stringResource(Res.string.reset_table)) } },
            dismissButton = { TextButton(onClick = { resetting = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    fun chooseDestination(x: Int, y: Int) {
        val points = moving ?: return
        val target = ProjectTable.Point(x, y)
        val snapshot = table.detached()
        val result = runCatching { snapshot.prepareMove(points, target) }
        result.fold(onSuccess = { move ->
            val request = Triple(points, target, snapshot)
            if (move.overwrittenImages.isNotEmpty()) pendingMove = request
            else { moving = null; onMoveCells?.invoke(request.first, request.second, request.third) }
        }, onFailure = { moveError = true })
    }
    fun requestMerge() {
        val points = editorSnapshot.selectedCells.toSet()
        val snapshot = table.detached()
        runCatching { snapshot.prepareMerge(points) }.fold(onSuccess = { proposal ->
            if (proposal.removedImages.isNotEmpty()) pendingMerge = points to snapshot
            else onMergeCells?.invoke(points, snapshot)
        }, onFailure = { mergeError = true })
    }
    if (mergeError) AlertDialog(
        onDismissRequest = { mergeError = false },
        text = { Text(stringResource(Res.string.merge_invalid)) },
        confirmButton = { TextButton(onClick = { mergeError = false }) { Text(stringResource(Res.string.close)) } },
    )
    pendingMerge?.let { (points, snapshot) ->
        AlertDialog(
            onDismissRequest = { pendingMerge = null },
            text = { Text(stringResource(Res.string.merge_confirmation)) },
            confirmButton = { TextButton(enabled = !editorSnapshot.isBusy, onClick = { pendingMerge = null; onMergeCells?.invoke(points, snapshot) }) { Text(stringResource(Res.string.merge)) } },
            dismissButton = { TextButton(onClick = { pendingMerge = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    if (moveError) AlertDialog(
        onDismissRequest = { moveError = false },
        text = { Text(stringResource(Res.string.move_invalid)) },
        confirmButton = { TextButton(onClick = { moveError = false }) { Text(stringResource(Res.string.close)) } },
    )
    pendingMove?.let { request ->
        AlertDialog(
            onDismissRequest = { pendingMove = null },
            text = { Text(stringResource(Res.string.move_overwrite_confirmation)) },
            confirmButton = { TextButton(enabled = !editorSnapshot.isBusy, onClick = { pendingMove = null; moving = null; onMoveCells?.invoke(request.first, request.second, request.third) }) { Text(stringResource(Res.string.move)) } },
            dismissButton = { TextButton(onClick = { pendingMove = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    removing?.let { (x, y) ->
        AlertDialog(
            onDismissRequest = { removing = null },
            text = { Text(stringResource(Res.string.remove_image_confirmation)) },
            confirmButton = { TextButton(enabled = !editorSnapshot.isBusy, onClick = { removing = null; onRemoveImage?.invoke(x, y) }) { Text(stringResource(Res.string.remove)) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    selected?.let { (x, y) ->
        val selectedCell = cells[x to y]
        AlertDialog(
            onDismissRequest = { selected = null },
            text = {
                Column(modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    if (!selectedCell?.warnings.isNullOrEmpty()) {
                        Text(stringResource(Res.string.image_warnings), style = MaterialTheme.typography.titleMedium)
                        selectedCell.warnings.forEach { Text(it) }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (selectedCell == null && onChooseImage != null) TextButton(enabled = !editorSnapshot.isBusy, onClick = { selected = null; onChooseImage(x, y) }) { Text(stringResource(if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image)) }
                    if (selectedCell != null && onCellSettings != null) TextButton(enabled = !editorSnapshot.isBusy, onClick = { selected = null; editingCell = selectedCell to table.detached() }) { Text(stringResource(Res.string.cell_settings)) }
                    if (selectedCell != null && preferences != null && onResetCellSettings != null) TextButton(enabled = !editorSnapshot.isBusy, onClick = { selected = null; requestResetCells(setOf(ProjectTable.Point(x, y))) }) { Text(stringResource(Res.string.reset_cell_settings)) }
                    if (onMoveCells != null) TextButton(enabled = !editorSnapshot.isBusy, onClick = { selected = null; moving = setOf(ProjectTable.Point(x, y)) }) { Text(stringResource(Res.string.move)) }
                    if (onUnmergeCell != null && table.merges.any { x in it.left..it.right && y in it.top..it.bottom }) TextButton(enabled = !editorSnapshot.isBusy, onClick = { selected = null; onUnmergeCell(x, y, table.detached()) }) { Text(stringResource(Res.string.unmerge)) }
                    if (selectedCell != null && onRemoveImage != null) TextButton(enabled = !editorSnapshot.isBusy, onClick = { selected = null; removing = x to y }) { Text(stringResource(Res.string.remove)) }
                    if (onEditGrid != null) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        fun edit(operation: GridEdit, index: Int) { selected = null; onEditGrid(operation, index, table.detached()) }
                        if (y > 0 && table.rows < 1024) TextButton(enabled = !editorSnapshot.isBusy, onClick = { edit(GridEdit.INSERT_ROW, y) }) { Text(stringResource(Res.string.grid_insert_above)) }
                        if (y < table.rows - 1 && table.rows < 1024) TextButton(enabled = !editorSnapshot.isBusy, onClick = { edit(GridEdit.INSERT_ROW, y + 1) }) { Text(stringResource(Res.string.grid_insert_below)) }
                        if (table.canRemoveRow(y)) TextButton(enabled = !editorSnapshot.isBusy, onClick = { edit(GridEdit.REMOVE_ROW, y) }) { Text(stringResource(Res.string.grid_remove_row)) }
                        if (x > 0 && table.columns < 1024) TextButton(enabled = !editorSnapshot.isBusy, onClick = { edit(GridEdit.INSERT_COLUMN, x) }) { Text(stringResource(Res.string.grid_insert_left)) }
                        if (x < table.columns - 1 && table.columns < 1024) TextButton(enabled = !editorSnapshot.isBusy, onClick = { edit(GridEdit.INSERT_COLUMN, x + 1) }) { Text(stringResource(Res.string.grid_insert_right)) }
                        if (table.canRemoveColumn(x)) TextButton(enabled = !editorSnapshot.isBusy, onClick = { edit(GridEdit.REMOVE_COLUMN, x) }) { Text(stringResource(Res.string.grid_remove_column)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (moving != null) stringResource(Res.string.choose_move_target) else if (editorSnapshot.selecting) stringResource(Res.string.selected_count, editorSnapshot.selectedCells.size.toString()) else stringResource(Res.string.table), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (editorSnapshot.selecting && moving == null) {
                val menuDescription = stringResource(Res.string.selection_actions)
                Box {
                    TextButton(onClick = { selectionMenu = true }, enabled = !editorSnapshot.isBusy && canChooseImage,
                        modifier = Modifier.semantics { contentDescription = menuDescription }) { Text("⋮") }
                    DropdownMenu(expanded = selectionMenu, onDismissRequest = { selectionMenu = false }) {
                        if (onRemoveSelectedImages != null) DropdownMenuItem(text = { Text(stringResource(Res.string.remove)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells }, onClick = {
                                selectionMenu = false
                                val points = editorSnapshot.selectedCells.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
                                removingSelection = points to table.detached()
                            })
                        if (onPatchCellSettings != null) DropdownMenuItem(text = { Text(stringResource(Res.string.bulk_cell_settings)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells }, onClick = {
                                selectionMenu = false
                                val points = editorSnapshot.selectedCells.filterTo(mutableSetOf()) { (it.x to it.y) in cells }
                                bulkEditing = points to table.detached()
                            })
                        if (preferences != null && onResetCellSettings != null) DropdownMenuItem(text = { Text(stringResource(Res.string.reset_cell_settings)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.any { (it.x to it.y) in cells }, onClick = { selectionMenu = false; requestResetCells(editorSnapshot.selectedCells) })
                        if (onMergeCells != null) DropdownMenuItem(text = { Text(stringResource(Res.string.merge)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.size >= 2, onClick = { selectionMenu = false; requestMerge() })
                        if (onMoveCells != null) DropdownMenuItem(text = { Text(stringResource(Res.string.move)) },
                            enabled = !editorSnapshot.isBusy && editorSnapshot.selectedCells.isNotEmpty(), onClick = { selectionMenu = false; moving = editorSnapshot.selectedCells.toSet() })
                    }
                }
            }
            if (moving != null) TextButton(onClick = { moving = null }, enabled = !editorSnapshot.isBusy) { Text(stringResource(Res.string.cancel)) }
            TextButton(onClick = { if (editorSnapshot.selecting) state.endSelection() else state.startSelection() }, enabled = !editorSnapshot.isBusy && canChooseImage && moving == null) {
                Text(stringResource(if (editorSnapshot.selecting) Res.string.finish_selection else Res.string.select_cells))
            }
        }
        if (!editorSnapshot.selecting && moving == null && onResetTable != null) {
            TextButton(onClick = { resetting = table.detached() }, enabled = !editorSnapshot.isBusy && canChooseImage && table.cells.isNotEmpty()) {
                Text(stringResource(Res.string.reset_table))
            }
        }
        Spacer(Modifier.height(12.dp))
        val showEdges = onChooseImage != null && !editorSnapshot.selecting && moving == null
        val tileSize = (100 * tableZoom).dp
        val tilePx = with(density) { tileSize.roundToPx().coerceAtLeast(1) }
        val leadingPx = if (showEdges) with(density) { 48.dp.roundToPx() } else 0
        val maxOffset = (leadingPx.toLong() + table.columns.toLong() * tilePx + leadingPx - viewportWidth).coerceAtLeast(0).toFloat()
        LaunchedEffect(maxOffset) { horizontalOffset = horizontalOffset.coerceIn(0f, maxOffset) }
        val horizontalState = rememberScrollableState { delta ->
            val old = horizontalOffset
            horizontalOffset = (old - delta).coerceIn(0f, maxOffset)
            old - horizontalOffset
        }
        val visibleColumns = tableVisibleColumns(table.columns, horizontalOffset.toInt(), viewportWidth, tilePx, leadingPx)
        val firstColumnOffset = leadingPx + visibleColumns.first * tilePx - horizontalOffset.toInt()
        val afterLastOffset = leadingPx + table.columns * tilePx - horizontalOffset.toInt()
        val latestMaxOffset by rememberUpdatedState(maxOffset)
        LazyColumn(state = vertical, modifier = Modifier.weight(1f).onSizeChanged { viewportWidth = it.width }
            .onFocusChanged { tableFocused = it.isFocused }
            .then(if (tableFocused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary) else Modifier)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) false else when (event.key) {
                    Key.DirectionLeft -> { horizontalOffset = (horizontalOffset - tilePx).coerceIn(0f, maxOffset); true }
                    Key.DirectionRight -> { horizontalOffset = (horizontalOffset + tilePx).coerceIn(0f, maxOffset); true }
                    Key.DirectionUp -> { tableKeyScope.launch { vertical.scrollBy(-tilePx.toFloat()) }; true }
                    Key.DirectionDown -> { tableKeyScope.launch { vertical.scrollBy(tilePx.toFloat()) }; true }
                    else -> false
                }
            }
            .focusable()
            .scrollable(horizontalState, Orientation.Horizontal)
            .pointerInput(vertical, table.columns, leadingPx, viewportWidth, density) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.type != PointerType.Touch) return@awaitEachGesture
                    var accumulatedPan = Offset.Zero
                    var accumulatedZoom = 1f
                    var dragging = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } > 1) event.changes.forEach { it.consume() }
                        val pan = event.calculatePan()
                        val scale = event.calculateZoom()
                        if (!dragging) {
                            accumulatedPan += pan
                            accumulatedZoom *= scale
                            val zoomMotion = kotlin.math.abs(1f - accumulatedZoom) * event.calculateCentroidSize(useCurrent = false)
                            dragging = accumulatedPan.getDistance() > viewConfiguration.touchSlop || zoomMotion > viewConfiguration.touchSlop
                        }
                        if (dragging) {
                            val oldZoom = tableZoom
                            val newZoom = (oldZoom * scale).coerceIn(.5f, 2.5f)
                            val centroid = event.calculateCentroid(useCurrent = false)
                            if (newZoom != oldZoom && centroid.isSpecified) {
                                val ratio = newZoom / oldZoom
                                val newTilePx = (100.dp * newZoom).roundToPx().coerceAtLeast(1)
                                val newMax = (leadingPx.toLong() + table.columns.toLong() * newTilePx + leadingPx - viewportWidth).coerceAtLeast(0).toFloat()
                                horizontalOffset = ((horizontalOffset + centroid.x - leadingPx) * ratio - centroid.x + leadingPx).coerceIn(0f, newMax)
                                tableZoom = newZoom
                            }
                            horizontalOffset = (horizontalOffset - pan.x).coerceIn(0f, if (newZoom != oldZoom) {
                                val newTilePx = (100.dp * newZoom).roundToPx().coerceAtLeast(1)
                                (leadingPx.toLong() + table.columns.toLong() * newTilePx + leadingPx - viewportWidth).coerceAtLeast(0).toFloat()
                            } else latestMaxOffset)
                            vertical.dispatchRawDelta(-pan.y)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(maxOffset, vertical) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.type != PointerType.Mouse) return@awaitEachGesture
                    val started = awaitTouchSlopOrCancellation(down.id) { change, beyond ->
                        horizontalOffset = (horizontalOffset - beyond.x).coerceIn(0f, maxOffset)
                        vertical.dispatchRawDelta(-beyond.y)
                        change.consume()
                    }
                    if (started != null) drag(started.id) { change ->
                        val movement = change.positionChange()
                        horizontalOffset = (horizontalOffset - movement.x).coerceIn(0f, maxOffset)
                        vertical.dispatchRawDelta(-movement.y)
                        change.consume()
                    }
                }
            }) {
            if (onChooseImage != null && !editorSnapshot.selecting && moving == null) item {
                Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds()) {
                    Row(Modifier.offset { IntOffset(firstColumnOffset, 0) }.wrapContentWidth(Alignment.Start, unbounded = true)) {
                    for (x in visibleColumns) {
                        val description = stringResource(Res.string.add_image_above, (x + 1).toString())
                        TextButton(
                            onClick = { onChooseImage(x, -1) }, enabled = canChooseImage && !editorSnapshot.isBusy,
                            modifier = Modifier.width(tileSize).height(48.dp).semantics { contentDescription = description }.then(if (canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(x, -1, dropHighlightColor) ?: Modifier else Modifier),
                        ) { Text("＋") }
                    }
                    }
                }
            }
            items((0 until table.rows).toList()) { y ->
                val leftDescription = stringResource(Res.string.add_image_left, (y + 1).toString())
                val rightDescription = stringResource(Res.string.add_image_right, (y + 1).toString())
                // A merged image may occupy many columns, but is decoded only once per visible row.
                val mergedImages = table.merges.filter { y in it.top..it.bottom && it.right >= visibleColumns.first && it.left <= visibleColumns.last }.associateWith { merge ->
                    key(merge) { cells[merge.left to merge.top]?.let { rememberThumbnail(it.imageFile, onLoadThumbnail) } }
                }
                Box(Modifier.fillMaxWidth().height(tileSize).clipToBounds()) {
                    if (showEdges && horizontalOffset < leadingPx) TextButton(
                        onClick = { onChooseImage(-1, y) },
                        enabled = canChooseImage && !editorSnapshot.isBusy,
                        modifier = Modifier.offset { IntOffset(-horizontalOffset.toInt(), 0) }.width(48.dp).height(tileSize).semantics { contentDescription = leftDescription }.then(if (canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(-1, y, dropHighlightColor) ?: Modifier else Modifier), contentPadding = PaddingValues(0.dp),
                    ) { Text("＋") }
                    Row(Modifier.offset { IntOffset(firstColumnOffset, 0) }.wrapContentWidth(Alignment.Start, unbounded = true)) {
                    for (x in visibleColumns) {
                        val cell = cells[x to y]
                        val merge = table.merges.firstOrNull { x in it.left..it.right && y in it.top..it.bottom }
                        val merged = merge != null
                        val representative = if (merge == null) x to y else merge.left to merge.top
                        val displayCell = cells[representative]
                        val selectionPoint = if (merge == null) ProjectTable.Point(x, y) else ProjectTable.Point(merge.left, merge.top)
                        val isSelected = selectionPoint in editorSnapshot.selectedCells
                        val selectionDescription = stringResource(if (isSelected) Res.string.cell_selected else Res.string.cell_not_selected)
                        val position = stringResource(Res.string.cell_position, (y + 1).toString(), (x + 1).toString())
                        val cellDescription = if (merge == null) position else position + ". " + stringResource(
                            Res.string.cell_merged_range, (merge.top + 1).toString(), (merge.bottom + 1).toString(),
                            (merge.left + 1).toString(), (merge.right + 1).toString(),
                        )
                        val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        Box(
                            modifier = Modifier.size(tileSize).tableCellBorder(borderColor, isSelected, x, y, merge),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (moving != null) {
                                TextButton(onClick = { chooseDestination(x, y) }, enabled = canChooseImage && !editorSnapshot.isBusy,
                                    modifier = Modifier.semantics { contentDescription = cellDescription }) { Text(stringResource(Res.string.move_here)) }
                            } else if (editorSnapshot.selecting) {
                                Box(modifier = Modifier.size(tileSize).cellFocusIndicator().combinedClickable(enabled = canChooseImage && !editorSnapshot.isBusy,
                                    onClick = { state.toggleSelection(x, y) }, onLongClick = { state.toggleSelection(x, y) }).semantics { contentDescription = cellDescription; this.selected = isSelected; stateDescription = selectionDescription }, contentAlignment = Alignment.Center) {
                                    if (displayCell != null) {
                                        if (merge == null) CellThumbnail(displayCell, onLoadThumbnail)
                                        else MergedCellThumbnail(displayCell, mergedImages[merge], merge, x, y)
                                    } else if (merge == null || (x == (merge.left + merge.right) / 2 && y == (merge.top + merge.bottom) / 2)) {
                                        Text(stringResource(if (merged) Res.string.merged else Res.string.empty))
                                    }
                                }
                            } else if (onChooseImage != null || onRemoveImage != null || onMoveCells != null) {
                                Box(modifier = Modifier.size(tileSize).cellFocusIndicator().semantics { contentDescription = cellDescription }.then(if (displayCell == null && canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(representative.first, representative.second, dropHighlightColor) ?: Modifier else Modifier).combinedClickable(
                                    enabled = canChooseImage && !editorSnapshot.isBusy,
                                    onClick = { if (displayCell == null) onChooseImage?.invoke(representative.first, representative.second) else selected = representative },
                                    onLongClick = { selected = representative },
                                ), contentAlignment = Alignment.Center) {
                                    if (displayCell != null) {
                                        if (merge == null) CellThumbnail(displayCell, onLoadThumbnail)
                                        else MergedCellThumbnail(displayCell, mergedImages[merge], merge, x, y)
                                    } else if (merge == null || (x == (merge.left + merge.right) / 2 && y == (merge.top + merge.bottom) / 2)) {
                                        Text(stringResource(if (merged) Res.string.merged else if (sharedImagePending) Res.string.shared_image_place else Res.string.choose_image), modifier = Modifier.padding(8.dp), textAlign = TextAlign.Center)
                                    }
                                }
                            } else {
                                Text(
                                    if (cell != null) (if (cell.warnings.isEmpty()) stringResource(Res.string.image) else stringResource(Res.string.image_with_warning)) else if (merged) stringResource(Res.string.merged) else stringResource(Res.string.empty),
                                    modifier = Modifier.padding(8.dp),
                                )
                            }
                        }
                    }
                    }
                    if (showEdges && afterLastOffset < viewportWidth) TextButton(
                        onClick = { onChooseImage(table.columns, y) },
                        enabled = canChooseImage && !editorSnapshot.isBusy,
                        modifier = Modifier.offset { IntOffset(afterLastOffset, 0) }.width(48.dp).height(tileSize).semantics { contentDescription = rightDescription }.then(if (canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(table.columns, y, dropHighlightColor) ?: Modifier else Modifier), contentPadding = PaddingValues(0.dp),
                    ) { Text("＋") }
                }
            }
            if (onChooseImage != null && !editorSnapshot.selecting && moving == null) item {
                Box(Modifier.fillMaxWidth().height(48.dp).clipToBounds()) {
                    Row(Modifier.offset { IntOffset(firstColumnOffset, 0) }.wrapContentWidth(Alignment.Start, unbounded = true)) {
                    for (x in visibleColumns) {
                        val description = stringResource(Res.string.add_image_below, (x + 1).toString())
                        TextButton(
                            onClick = { onChooseImage(x, table.rows) }, enabled = canChooseImage && !editorSnapshot.isBusy,
                            modifier = Modifier.width(tileSize).height(48.dp).semantics { contentDescription = description }.then(if (canChooseImage && !editorSnapshot.isBusy) onImageDropTarget?.invoke(x, table.rows, dropHighlightColor) ?: Modifier else Modifier),
                        ) { Text("＋") }
                    }
                    }
                }
            }
        }
    }
}

/** セルのフォーカスを選択枠の内側に表示する。 */
@Composable
private fun Modifier.cellFocusIndicator(): Modifier {
    var focused by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.tertiary
    return onFocusChanged { focused = it.isFocused }.drawWithContent {
        drawContent()
        if (focused) {
            val inset = 5.dp.toPx()
            val width = (size.width - inset * 2).coerceAtLeast(0f)
            val height = (size.height - inset * 2).coerceAtLeast(0f)
            drawRect(color, topLeft = Offset(inset, inset), size = Size(width, height), style = Stroke(2.dp.toPx()))
        }
    }
}

private fun Modifier.tableCellBorder(color: Color, selected: Boolean, x: Int, y: Int, merge: ProjectTable.Merge?): Modifier =
    drawBehind {
        val thickness = (if (selected) 3.dp else 1.dp).toPx()
        val inset = thickness / 2f
        if (merge == null || x == merge.left) drawLine(color, Offset(inset, 0f), Offset(inset, size.height), thickness)
        if (merge == null || x == merge.right) drawLine(color, Offset(size.width - inset, 0f), Offset(size.width - inset, size.height), thickness)
        if (merge == null || y == merge.top) drawLine(color, Offset(0f, inset), Offset(size.width, inset), thickness)
        if (merge == null || y == merge.bottom) drawLine(color, Offset(0f, size.height - inset), Offset(size.width, size.height - inset), thickness)
    }

@Composable
private fun CellThumbnail(cell: ProjectTable.Cell, loader: ((String) -> ImageBitmap?)?) {
    val bitmap = rememberThumbnail(cell.imageFile, loader)
    Box(modifier = Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
        val label = stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_with_warning)
        val accessibleLabel = stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_warning_accessible)
        if (bitmap != null) Image(bitmap, contentDescription = accessibleLabel, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Text(label, modifier = Modifier.semantics { contentDescription = accessibleLabel }, textAlign = TextAlign.Center)
        if (bitmap != null && cell.warnings.isNotEmpty()) Text("⚠", modifier = Modifier.align(Alignment.TopEnd), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun rememberThumbnail(imageFile: String, loader: ((String) -> ImageBitmap?)?): ImageBitmap? {
    val currentLoader by rememberUpdatedState(loader)
    val bitmap by produceState<ImageBitmap?>(null, imageFile) {
        value = withContext(Dispatchers.IO) { loadThumbnailSafely(load = { currentLoader?.invoke(imageFile) }) }
    }
    return bitmap
}

/** Draw the visible part of one image in each row/column of a merged region.
 * Each tile remains lazy with its row and uses the same merged-region coordinate system.
 */
@Composable
private fun MergedCellThumbnail(
    cell: ProjectTable.Cell,
    bitmap: ImageBitmap?,
    merge: ProjectTable.Merge,
    x: Int,
    y: Int,
) {
    val label = stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_with_warning)
    val accessibleLabel = stringResource(if (cell.warnings.isEmpty()) Res.string.image else Res.string.image_warning_accessible)
    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = accessibleLabel }) {
                val totalWidth = size.width * (merge.right - merge.left + 1)
                val totalHeight = size.height * (merge.bottom - merge.top + 1)
                val padding = 4.dp.toPx()
                val scale = minOf((totalWidth - padding * 2) / image.width, (totalHeight - padding * 2) / image.height)
                val width = (image.width * scale).toInt().coerceAtLeast(1)
                val height = (image.height * scale).toInt().coerceAtLeast(1)
                val left = ((totalWidth - width) / 2 - (x - merge.left) * size.width).toInt()
                val top = ((totalHeight - height) / 2 - (y - merge.top) * size.height).toInt()
                drawImage(image, dstOffset = IntOffset(left, top), dstSize = IntSize(width, height))
            }
            if (cell.warnings.isNotEmpty() && x == merge.right && y == merge.top) {
                Text("⚠", modifier = Modifier.align(Alignment.TopEnd).padding(4.dp), color = MaterialTheme.colorScheme.error)
            }
        } else if (x == (merge.left + merge.right) / 2 && y == (merge.top + merge.bottom) / 2) {
            Text(label, modifier = Modifier.semantics { contentDescription = accessibleLabel }, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SaveScreen(
    state: PicTsumuUiState,
    preferences: AppPref?,
    canEditOutputName: Boolean,
    onOutputNameChange: ((String) -> Unit)?,
    onOutputFolderChange: ((String) -> Unit)?,
    onOutputSettingsChange: ((ProjectTable.OutputSettings) -> Unit)?,
    onSave: (() -> Unit)?,
    onPreview: ((Int, Int) -> Unit)?,
    previewImage: ImageBitmap?,
    previewLoading: Boolean,
    previewError: String?,
    processLog: String?,
    onCheckSource: ((String) -> Boolean)?,
    onWorkSpaceBytes: (() -> Long)?,
    desktopOutputDirectory: String?,
    onChooseDesktopOutputDirectory: (() -> Unit)?,
    onDestinationSpaceBytes: ((String) -> Long)?,
    onDestinationNameExists: ((String, String) -> Boolean)?,
) {
    val editorSnapshot by state.snapshot.collectAsState()
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    val emptyRow by (preferences?.emptyRowHeight?.flow ?: kotlinx.coroutines.flow.flowOf(0L)).collectAsState(0L)
    val emptyColumn by (preferences?.emptyColumnWidth?.flow ?: kotlinx.coroutines.flow.flowOf(0L)).collectAsState(0L)
    val currentPreview by rememberUpdatedState(onPreview)
    // Naming and destination edits do not change pixels and must not restart rendering.
    val layoutKey = editorSnapshot.table.copy(revision = 0, output = editorSnapshot.table.output.copy(nameTemplate = "PicTsumu", androidRelativeFolder = "", jpegQuality = 92, webpQuality = 85, pngCompressionLevel = null))
    val output = editorSnapshot.table.output
    val nameResultWithoutDestination = remember(editorSnapshot.outputName, output.format) {
        runCatching {
            val suffix = when (output.format) {
                ProjectTable.OutputFormat.PNG -> ".png"
                ProjectTable.OutputFormat.JPEG -> ".jpg"
                ProjectTable.OutputFormat.WEBP -> ".webp"
            }
            OutputName.candidate(editorSnapshot.outputName, Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()), suffix) { false }
        }
    }
    val destinationName = remember(editorSnapshot.outputName, output.format, desktopOutputDirectory, editorSnapshot.isBusy, onDestinationNameExists) { mutableStateOf<Result<String>?>(null) }
    LaunchedEffect(editorSnapshot.outputName, output.format, desktopOutputDirectory, editorSnapshot.isBusy, onDestinationNameExists) {
        if (!editorSnapshot.isBusy && desktopOutputDirectory != null && onDestinationNameExists != null) {
            val template = editorSnapshot.outputName
            val format = output.format
            val directory = desktopOutputDirectory
            val time = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            destinationName.value = withContext(Dispatchers.IO) {
                runCatching {
                    val suffix = when (format) {
                        ProjectTable.OutputFormat.PNG -> ".png"
                        ProjectTable.OutputFormat.JPEG -> ".jpg"
                        ProjectTable.OutputFormat.WEBP -> ".webp"
                    }
                    OutputName.candidate(template, time, suffix) { onDestinationNameExists(directory, it) }
                }
            }
        }
    }
    val destinationNameRequired = desktopOutputDirectory != null && onDestinationNameExists != null
    val nameResult = destinationName.value ?: nameResultWithoutDestination
    val dimensionsState = remember(layoutKey, emptyRow, emptyColumn) { mutableStateOf<Result<Pair<Int, Int>>?>(null) }
    LaunchedEffect(layoutKey, emptyRow, emptyColumn) {
        if (layoutKey.cells.isNotEmpty()) {
            dimensionsState.value = withContext(Dispatchers.IO) {
                runCatching { requireNotNull(TableLayout.plan(layoutKey, "/output", "/work", LayoutOptions(emptyRow.toFloat(), emptyColumn.toFloat())).outputSize()) }
            }
        }
    }
    val dimensions = dimensionsState.value
    val destinationDirectory = if (onChooseDesktopOutputDirectory != null) desktopOutputDirectory else if (onOutputFolderChange != null) editorSnapshot.outputFolder else null
    val currentDestinationDirectory by rememberUpdatedState(destinationDirectory)
    val destinationSpaceState = remember(destinationDirectory, onDestinationSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(destinationDirectory, onDestinationSpaceBytes, editorSnapshot.isBusy) {
        if (!editorSnapshot.isBusy && destinationDirectory != null && onDestinationSpaceBytes != null) {
            destinationSpaceState.value = withContext(Dispatchers.IO) {
                runCatching { onDestinationSpaceBytes(destinationDirectory).also { require(it >= 0) } }
            }
        }
    }
    val workSpaceState = remember(onWorkSpaceBytes) { mutableStateOf<Result<Long>?>(null) }
    LaunchedEffect(onWorkSpaceBytes, layoutKey, editorSnapshot.outputName, editorSnapshot.outputFolder, output, editorSnapshot.isBusy) {
        if (!editorSnapshot.isBusy && onWorkSpaceBytes != null) workSpaceState.value = withContext(Dispatchers.IO) {
            runCatching { onWorkSpaceBytes().also { require(it >= 0) } }
        }
    }
    val sourceFiles = remember(editorSnapshot.table.cells) { editorSnapshot.table.cells.map { it.imageFile }.distinct() }
    val sourceCheck = remember(sourceFiles, onCheckSource) { mutableStateOf<Boolean?>(if (onCheckSource == null) true else null) }
    val sourceCheckScope = rememberCoroutineScope()
    LaunchedEffect(sourceFiles, onCheckSource) {
        if (onCheckSource != null) sourceCheck.value = withContext(Dispatchers.IO) {
            sourceFiles.all { runCatching { onCheckSource(it) }.getOrDefault(false) }
        }
    }
    var editingLayout by remember { mutableStateOf<ProjectTable.OutputSettings?>(null) }
    editingLayout?.let { snapshot ->
        OutputLayoutDialog(snapshot, enabled = !editorSnapshot.isBusy, onDismiss = { editingLayout = null }, onConfirm = { updated ->
            editingLayout = null
            onOutputSettingsChange?.invoke(updated)
        })
    }
    val quality = when (output.format) {
        ProjectTable.OutputFormat.JPEG -> output.jpegQuality
        ProjectTable.OutputFormat.WEBP -> output.webpQuality
        ProjectTable.OutputFormat.PNG -> output.pngCompressionLevel
    }
    var qualityDraft by remember(output.format, quality) { mutableStateOf(quality?.toString() ?: "") }
    val qualityNumber = qualityDraft.toIntOrNull()
    val qualityValid = when (output.format) {
        ProjectTable.OutputFormat.JPEG -> qualityNumber != null && qualityNumber in 1..100
        ProjectTable.OutputFormat.WEBP -> qualityNumber != null && qualityNumber in 0..100
        ProjectTable.OutputFormat.PNG -> qualityDraft.isEmpty() || (qualityNumber != null && qualityNumber in 0..9)
    }
    var requested by remember(layoutKey, previewSize, emptyRow, emptyColumn) { mutableStateOf(false) }
    val currentPreviewRequested by rememberUpdatedState(requested)
    LaunchedEffect(layoutKey, previewSize, emptyRow, emptyColumn) {
        if (editorSnapshot.table.cells.isNotEmpty() && previewSize.width > 0 && previewSize.height > 0) {
            state.snapshot.first { !it.isBusy }
            currentPreview?.invoke(previewSize.width.coerceAtMost(16_383), previewSize.height.coerceAtMost(16_383))
            requested = true
        }
    }
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val previewHeight = (windowHeight * .3f).coerceIn(120.dp, 240.dp)
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
      Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(stringResource(Res.string.save), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        if (onPreview != null && editorSnapshot.table.cells.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().height(previewHeight).onSizeChanged { previewSize = it }.border(1.dp, MaterialTheme.colorScheme.outline), contentAlignment = Alignment.Center) {
                when {
                    !requested || previewLoading -> CircularProgressIndicator()
                    previewError != null -> Text(stringResource(Res.string.preview_failed, previewError), modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                    previewImage != null -> PreviewViewport(previewImage)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (editorSnapshot.table.cells.isNotEmpty()) {
            if (sourceCheck.value == null) Text(stringResource(Res.string.source_check_pending))
            if (sourceCheck.value == false) Text(stringResource(Res.string.source_check_failed), color = MaterialTheme.colorScheme.error)
            when {
                dimensions == null -> Text(stringResource(Res.string.output_dimensions_pending))
                dimensions.isFailure -> Text(stringResource(Res.string.output_dimensions_invalid, dimensions.exceptionOrNull()?.message ?: ""), color = MaterialTheme.colorScheme.error)
                else -> dimensions.getOrNull()?.let { (width, height) ->
                    Text(stringResource(Res.string.output_dimensions, width.toString(), height.toString(), (width.toLong() * height).toString()))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (onWorkSpaceBytes != null) {
            val space = workSpaceState.value
            when {
                space == null -> Text(stringResource(Res.string.workspace_checking))
                space.isFailure -> Text(stringResource(Res.string.workspace_unknown))
                else -> space.getOrNull()?.let { bytes ->
                    val amount = formatStorageSpace(bytes)
                    Text(stringResource(Res.string.workspace_available, amount))
                    if (bytes == 0L) Text(stringResource(Res.string.workspace_full), color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (onOutputFolderChange != null) {
            OutputFolderField(
                folder = editorSnapshot.outputFolder,
                enabled = canEditOutputName && !editorSnapshot.isBusy,
                onChange = onOutputFolderChange,
            )
            if (onDestinationSpaceBytes != null) {
                Spacer(Modifier.height(8.dp))
                DestinationSpaceIndicator(destinationSpaceState.value)
            }
            Spacer(Modifier.height(12.dp))
        }
        if (onChooseDesktopOutputDirectory != null) {
            OutlinedCard(onClick = onChooseDesktopOutputDirectory, enabled = !editorSnapshot.isBusy, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(Res.string.desktop_output_folder), style = MaterialTheme.typography.labelLarge)
                    Text(desktopOutputDirectory ?: stringResource(Res.string.output_folder_not_selected), style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (desktopOutputDirectory != null && onDestinationSpaceBytes != null) {
                DestinationSpaceIndicator(destinationSpaceState.value)
            }
            Spacer(Modifier.height(12.dp))
        }
        FileNameField(name = editorSnapshot.outputName, result = nameResult, enabled = canEditOutputName && !editorSnapshot.isBusy,
            validate = { draft -> runCatching {
                val suffix = when (output.format) {
                    ProjectTable.OutputFormat.PNG -> ".png"
                    ProjectTable.OutputFormat.JPEG -> ".jpg"
                    ProjectTable.OutputFormat.WEBP -> ".webp"
                }
                OutputName.candidate(draft, Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()), suffix) { false }
            } },
            onChange = onOutputNameChange ?: state::updateOutputName)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(Res.string.pref_output_format), style = MaterialTheme.typography.titleMedium)
        FlowRow {
            ProjectTable.OutputFormat.entries.forEach { format ->
                FilterChip(selected = output.format == format, onClick = { onOutputSettingsChange?.invoke(output.copy(format = format)) },
                    enabled = onOutputSettingsChange != null && !editorSnapshot.isBusy, label = { Text(format.name) }, modifier = Modifier.padding(end = 8.dp))
            }
        }
        val qualityTitle = when (output.format) {
            ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality
            ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality
            ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression
        }
        val qualityHelp = when (output.format) {
            ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality_desc
            ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality_desc
            ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression_desc
        }
        OutlinedTextField(
            value = qualityDraft,
            onValueChange = { input ->
                if (input.length <= 3) {
                    qualityDraft = input
                    val number = input.toIntOrNull()
                    val next = when (output.format) {
                        ProjectTable.OutputFormat.JPEG -> number?.takeIf { it in 1..100 }?.let { output.copy(jpegQuality = it) }
                        ProjectTable.OutputFormat.WEBP -> number?.takeIf { it in 0..100 }?.let { output.copy(webpQuality = it) }
                        ProjectTable.OutputFormat.PNG -> if (input.isEmpty()) output.copy(pngCompressionLevel = null) else number?.takeIf { it in 0..9 }?.let { output.copy(pngCompressionLevel = it) }
                    }
                    if (next != null) onOutputSettingsChange?.invoke(next)
                }
            },
            label = { Text(stringResource(qualityTitle)) }, supportingText = { Text(stringResource(qualityHelp)) },
            isError = !qualityValid, enabled = onOutputSettingsChange != null && !editorSnapshot.isBusy, singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { editingLayout = output }, enabled = onOutputSettingsChange != null && !editorSnapshot.isBusy) {
            Text(stringResource(Res.string.output_layout))
        }
        if (!processLog.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(Res.string.process_log), style = MaterialTheme.typography.titleMedium)
            Text(processLog)
        }
      }
      Spacer(Modifier.height(12.dp))
      Button(onClick = {
          if (onCheckSource == null && onWorkSpaceBytes == null && onDestinationSpaceBytes == null) onSave?.invoke()
          else {
              val tableSnapshot = editorSnapshot.table
              val nameSnapshot = editorSnapshot.outputName
              val folderSnapshot = editorSnapshot.outputFolder
              val qualitySnapshot = qualityDraft
              val destinationSnapshot = destinationDirectory
              sourceCheck.value = null
              sourceCheckScope.launch {
                  val (readable, space, destinationSpace) = withContext(Dispatchers.IO) {
                      val sourcesOk = onCheckSource == null || sourceFiles.all { runCatching { onCheckSource(it) }.getOrDefault(false) }
                      val available = onWorkSpaceBytes?.let { check -> runCatching { check().also { require(it >= 0) } } }
                      val destination = if (destinationSnapshot != null && onDestinationSpaceBytes != null) {
                          runCatching { onDestinationSpaceBytes(destinationSnapshot).also { require(it >= 0) } }
                      } else null
                      Triple(sourcesOk, available, destination)
                  }
                  sourceCheck.value = readable
                  if (space != null) workSpaceState.value = space
                  if (destinationSpace != null) destinationSpaceState.value = destinationSpace
                  if (readable && canSaveWithWorkSpace(onWorkSpaceBytes != null, space) &&
                      (onDestinationSpaceBytes == null || (destinationSnapshot != null && currentDestinationDirectory == destinationSnapshot &&
                          canSaveWithDestinationSpace(true, destinationSpace))) &&
                      (onChooseDesktopOutputDirectory == null || destinationSnapshot != null) && state.table == tableSnapshot && state.outputName == nameSnapshot &&
                      state.outputFolder == folderSnapshot && qualityDraft == qualitySnapshot && !state.isBusy &&
                      canSaveWithPreview(onPreview != null, currentPreviewRequested, state.previewLoading, state.previewError, state.previewImage != null)) onSave?.invoke()
              }
          }
      }, modifier = Modifier.testTag("save-output"),
          enabled = onSave != null && !editorSnapshot.isBusy && qualityValid && editorSnapshot.table.cells.isNotEmpty() &&
          sourceCheck.value == true && canSaveWithWorkSpace(onWorkSpaceBytes != null, workSpaceState.value) &&
          (onChooseDesktopOutputDirectory == null || desktopOutputDirectory != null) &&
          (onDestinationSpaceBytes == null || (destinationDirectory != null && canSaveWithDestinationSpace(true, destinationSpaceState.value))) &&
          (!destinationNameRequired || destinationName.value != null) && nameResult.isSuccess && dimensions?.isSuccess == true &&
          (onOutputFolderChange == null || validAndroidOutputFolder(editorSnapshot.outputFolder)) &&
          canSaveWithPreview(onPreview != null, requested, previewLoading, previewError, previewImage != null)) { Text(stringResource(Res.string.save)) }
    }
}

@Composable
private fun DestinationSpaceIndicator(space: Result<Long>?) {
    when {
        space == null -> Text(stringResource(Res.string.destination_checking))
        space.exceptionOrNull() is IllegalArgumentException -> Text(stringResource(Res.string.destination_invalid), color = MaterialTheme.colorScheme.error)
        space.isFailure -> Text(stringResource(Res.string.destination_unknown))
        else -> space.getOrNull()?.let { bytes ->
            Text(stringResource(Res.string.destination_available, formatStorageSpace(bytes)))
            if (bytes == 0L) Text(stringResource(Res.string.destination_full), color = MaterialTheme.colorScheme.error)
        }
    }
}
