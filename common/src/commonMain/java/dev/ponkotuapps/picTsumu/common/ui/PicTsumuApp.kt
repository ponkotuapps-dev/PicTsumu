package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_confirm
import dev.ponkotuapps.picTsumu.common.resources.archive_exported
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.shared_image_select_cell
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreen
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.dialog.ErrorDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavePermissionDeniedDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavedImageDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.dialog.showFailureHistory
import dev.ponkotuapps.picTsumu.common.ui.progress.ArchiveProgressOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.ImageImportOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.SaveProgressOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import dev.ponkotuapps.picTsumu.common.ui.progress.blockedByWindowProgress
import dev.ponkotuapps.picTsumu.common.ui.progress.windowProgressKind
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreen
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreen
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.table.TableBusyOverlay
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreen
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun PicTsumuApp(
    preferences: AppPref,
    state: PicTsumuUiState = remember(preferences) { PicTsumuUiState(preferences = preferences) },
    colors: AppColors,
    tableScreenCallbacks: TableScreenCallbacks,
    saveScreenCallbacks: SaveScreenCallbacks,
    settingsCallbacks: SettingsScreenCallbacks,
    advancedCallbacks: AdvancedScreenCallbacks,
    platformConfig: AppPlatformConfig = AppPlatformConfig(),
    interactionState: State<AppInteractionState> = remember { mutableStateOf(AppInteractionState()) },
    operationCallbacks: AppOperationCallbacks = AppOperationCallbacks(),
    dialogCallbacks: AppDialogCallbacks = AppDialogCallbacks(),
    imageImport: State<ImageImportProgress> = remember { mutableStateOf(ImageImportProgress()) },
    dialogState: State<AppDialogState> = remember { mutableStateOf(AppDialogState()) },
    savedImage: State<SavedImagePresentation> = remember { mutableStateOf(SavedImagePresentation()) },
    failureDatabase: FailureDatabase,
    contentRegistry: ContentRegistry = remember { ContentRegistry() },
    dialogScope: CoroutineScope = rememberDialogScope(),
    desktopOutputFolder: State<String?>,
) {
    DisposableEffect(contentRegistry) {
        onDispose { contentRegistry.cancelTransient() }
    }
    val editorSnapshot by state.snapshot.collectAsState()
    val saveState by state.saveState.collectAsState()
    val saveProgress by state.saveProgress.collectAsState()
    val archiveState by state.archive.collectAsState()
    val saving = saveState is SaveState.Running
    val progress = if (saving) saveProgress.row to saveProgress.total else null
    val processLog = saveProgress.log
    val failureHistoryAvailable = saveState is SaveState.Failed
    val archiveConfirmationPending = archiveState.pending != null
    val archiveMessage = archiveState.message?.let { stringResource(Res.string.archive_exported, it) }
    var showingFailureHistory by remember { mutableStateOf(false) }
    val openFailureHistoryDialog: () -> Unit = open@{
        if (showingFailureHistory) return@open
        showingFailureHistory = true
        dialogScope.launch {
            try {
                contentRegistry.showFailureHistory(failureDatabase)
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
            dialogCallbacks.onDismissArchiveMessage()
        }
    }
    val saveMessage by remember(dialogState) { derivedStateOf { dialogState.value.saveMessage } }
    val openFailureHistory by remember(dialogState) { derivedStateOf { dialogState.value.openFailureHistory } }
    LaunchedEffect(saveMessage, failureHistoryAvailable) {
        val message = saveMessage
        if (message != null) {
            val result = snackbar.showSnackbar(
                shortSnackbarMessage(message),
                actionLabel = if (failureHistoryAvailable) historyLabel else null,
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed && failureHistoryAvailable) openFailureHistoryDialog()
            dialogCallbacks.onDismissSaveMessage()
        }
    }
    LaunchedEffect(openFailureHistory, failureDatabase) {
        if (openFailureHistory) {
            openFailureHistoryDialog()
            dialogCallbacks.onFailureHistoryOpened()
        }
    }
    val confirmArchive by rememberUpdatedState(dialogCallbacks.onConfirmArchive)
    val dismissArchive by rememberUpdatedState(dialogCallbacks.onDismissArchive)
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
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(colors.bgMain).safeDrawingPadding(),
    ) {
        val appWidth = maxWidth
        val appHeight = maxHeight
        val progressKind = windowProgressKind(saving, imageImport.value.copiedBytes, editorSnapshot.busyReason)
        val windowProgress = progressKind != null
        val metadataEnabled = interactionState.value.canEditOutputName && editorSnapshot.canEditOutputMetadata
        CompositionLocalProvider(
            LocalContentRegistry provides contentRegistry,
            LocalDialogScope provides dialogScope,
            LocalDialogEditingEnabled provides !editorSnapshot.isBusy,
            LocalDialogMetadataEnabled provides metadataEnabled,
        ) {
            Surface(modifier = Modifier.fillMaxSize().blockedByWindowProgress(windowProgress)) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        AppTabStrip(
                            selectedScreen = editorSnapshot.screen,
                            appWidth = appWidth,
                            enabled = !windowProgress,
                            onSelect = state::select,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )

                        // 共有された画像をどこに置くか促すガイド表示
                        if (interactionState.value.sharedImagePending) {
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
                                TextButton(
                                    onClick = operationCallbacks.onCancelSharedImage,
                                    enabled = !windowProgress,
                                ) {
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
                                    temporaryWorkBytes = editorSnapshot.temporaryWorkBytes,
                                    callbacks = settingsCallbacks,
                                )

                                Screen.Table -> TableScreen(
                                    state = state,
                                    preferences = preferences,
                                    callbacks = tableScreenCallbacks,
                                    canChooseImage = interactionState.value.canChooseImage && !windowProgress,
                                    sharedImagePending = interactionState.value.sharedImagePending,
                                )

                                Screen.Save -> SaveScreen(
                                    state = state,
                                    preferences = preferences,
                                    callbacks = saveScreenCallbacks,
                                    interactionState = interactionState,
                                    previewScreenSize = platformConfig.previewScreenSize,
                                    previewImage = editorSnapshot.previewImage,
                                    previewLoading = editorSnapshot.previewLoading,
                                    previewError = editorSnapshot.previewError,
                                    processLog = processLog,
                                    showDesktopOutputFolder = platformConfig.showDesktopOutputFolder,
                                    showAndroidOutputFolder = platformConfig.showAndroidOutputFolder,
                                    appHeight = appHeight,
                                    desktopOutputFolderState = desktopOutputFolder,
                                )

                                Screen.Developer -> AdvancedScreen(
                                    enabled = !editorSnapshot.isBusy && !windowProgress,
                                    callbacks = advancedCallbacks,
                                )
                            }
                            // プレビュー更新中のプレビュータブ以外での表示
                            if (showBusy &&
                                !(
                                    editorSnapshot.screen == Screen.Save &&
                                        editorSnapshot.busyReason == BusyReason.PREVIEW
                                    )
                            ) {
                                TableBusyOverlay(busyProgress, operationCallbacks.onCancelSave, showCancel = saving)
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
                dialogCallbacks.platformDialogs()
                SavedImageDialog(
                    message = savedImage.value.message?.resolve(),
                    hasError = dialogState.value.errorMessage != null,
                    actionMessage = savedImage.value.actionMessage,
                    onDismiss = dialogCallbacks.onDismissSavedImage,
                    actions = savedImage.value.actions,
                )
                SavePermissionDeniedDialog(
                    visible = dialogState.value.permissionDenied,
                    onDismiss = dialogCallbacks.onDismissPermission,
                    onOpenSettings = dialogCallbacks.onOpenAppSettings,
                )
                ErrorDialog(
                    message = dialogState.value.errorMessage?.resolve(),
                    showingFailureHistory = showingFailureHistory,
                    onDismiss = dialogCallbacks.onDismissError,
                    isSaveError = failureHistoryAvailable,
                    onOpenFailureHistory = {
                        dialogCallbacks.onDismissError()
                        openFailureHistoryDialog()
                    },
                )
            }
            // 進捗未受信時から優先順位に従って1種類のモーダルを表示する。
            SaveProgressOverlay(
                visible = progressKind == WindowProgressKind.SAVE,
                progress = progress,
                processLog = processLog,
                onCancel = operationCallbacks.onCancelSave,
                showCancel = saving,
                cancelEnabled = saving,
            )
            ImageImportOverlay(
                visible = progressKind == WindowProgressKind.IMAGE_IMPORT,
                bytes = imageImport.value.copiedBytes,
                onCancel = operationCallbacks.onCancelImport,
                generatingThumbnail = imageImport.value.generatingThumbnail,
                thumbnailProgress = imageImport.value.thumbnailProgress,
                cancelEnabled = imageImport.value.cancelEnabled,
            )
            ArchiveProgressOverlay(kind = progressKind)
        }
    }
}
