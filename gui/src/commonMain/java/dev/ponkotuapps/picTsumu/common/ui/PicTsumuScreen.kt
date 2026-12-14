package dev.ponkotuapps.picTsumu.common.ui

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_exported
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.shared_image_select_cell
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreen
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import dev.ponkotuapps.picTsumu.common.ui.progress.blockedByWindowProgress
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreen
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreen
import dev.ponkotuapps.picTsumu.common.ui.table.TableBusyOverlay
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreen
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColors
import org.jetbrains.compose.resources.stringResource

@Composable
fun PicTsumuScreen(
    picTsumuController: PicTsumuController,
    colors: AppColors,
    previewSizeLimit: State<IntSize>,
) {
    val state = picTsumuController.uiState
    val operationController = picTsumuController.operationController
    val interactionState by operationController.interactionState.collectAsState()
    val progressKind by operationController.progressKind.collectAsState()
    val contentRegistry = picTsumuController.contentRegistry
    val dialogScope = picTsumuController.dialogScope
    DisposableEffect(contentRegistry) {
        onDispose { contentRegistry.cancelTransient() }
    }
    val editorSnapshot by state.snapshot.collectAsState()
    val saveState by state.saveState.collectAsState()
    val archiveState by state.archive.collectAsState()
    val saving = saveState is SaveState.Running
    val failureHistoryAvailable = saveState is SaveState.Failed
    val advancedController = picTsumuController.advancedController
    val archiveMessage = archiveState.message?.let { stringResource(Res.string.archive_exported, it) }
    val dialogController = picTsumuController.dialogController
    val dialogState = dialogController.dialogState.collectAsState()

    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(archiveMessage) {
        if (archiveMessage != null) {
            snackbar.showSnackbar(archiveMessage, withDismissAction = true, duration = SnackbarDuration.Long)
            advancedController.dismissArchiveMessage()
        }
    }
    val saveMessage by remember(dialogState) { derivedStateOf { dialogState.value.saveMessage } }
    val openFailureHistory by remember(dialogState) { derivedStateOf { dialogState.value.openFailureHistory } }
    val historyLabel = stringResource(Res.string.failure_history)
    LaunchedEffect(saveMessage, failureHistoryAvailable) {
        val message = saveMessage
        if (message != null) {
            val result = snackbar.showSnackbar(
                shortSnackbarMessage(message),
                actionLabel = when {
                    failureHistoryAvailable -> historyLabel
                    else -> null
                },
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed && failureHistoryAvailable) {
                dialogController.onSaveMessageAction()
            }
            dialogController.onDismissSaveMessage()
        }
    }
    LaunchedEffect(openFailureHistory, dialogController) {
        if (openFailureHistory) {
            dialogController.onRequestedFailureHistory()
        }
    }
    val pendingArchive = archiveState.pending
    LaunchedEffect(pendingArchive?.directory, advancedController) {
        pendingArchive?.let { advancedController.awaitPendingArchiveConfirmation(it) }
    }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(colors.bgMain).safeDrawingPadding(),
    ) {
        val appWidth = maxWidth
        val appHeight = maxHeight
        val windowProgress = progressKind != null
        val metadataEnabled = editorSnapshot.canEditOutputMetadata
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
                        if (interactionState.sharedImagePending) {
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
                                    onClick = operationController::onCancelSharedImage,
                                    enabled = !windowProgress,
                                ) {
                                    Text(stringResource(Res.string.cancel))
                                }
                            }
                        }
                        AppTabContents(
                            picTsumuController = picTsumuController,
                            progressKind = progressKind,
                            editorSnapshot = editorSnapshot,
                            previewSizeLimit = previewSizeLimit,
                            appHeight = appHeight,
                            saving = saving,
                        )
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
                dialogController.ComposeDialogs()
            }
            operationController.ComposeProgressOverlays(progressKind)
        }
    }
}

// タブ別の表示
@Composable
private fun ColumnScope.AppTabContents(
    picTsumuController: PicTsumuController,
    editorSnapshot: EditorSnapshot,
    progressKind: WindowProgressKind?,
    previewSizeLimit: State<IntSize>,
    appHeight: Dp,
    saving: Boolean,
) {
    val showBusy = editorSnapshot.isBusy &&
        editorSnapshot.busyReason != BusyReason.PICKING_IMAGE &&
        editorSnapshot.busyReason != BusyReason.PICKING_DESTINATION &&
        progressKind == null
    val busyProgress = when {
        editorSnapshot.busyReason == BusyReason.PREVIEW -> editorSnapshot.previewProgress
        saving -> with(picTsumuController.uiState.saveProgress.collectAsState().value) {
            row to total
        }

        else -> null
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        when (editorSnapshot.screen) {
            Screen.Table -> TableScreen(
                tableController = picTsumuController.tableController,
                windowProgressKind = progressKind,
            )

            Screen.Save -> SaveScreen(
                saveController = picTsumuController.saveController,
                previewSizeLimit = previewSizeLimit,
                appHeight = appHeight,
            )

            Screen.Settings -> SettingsScreen(
                settingsController = picTsumuController.settingsController,
                windowProgressKind = progressKind,
            )

            Screen.Advanced -> AdvancedScreen(
                advancedController = picTsumuController.advancedController,
                windowProgressKind = progressKind,
            )
        }
        // プレビュー更新中のプレビュータブ以外での表示
        if (showBusy &&
            !(
                editorSnapshot.screen == Screen.Save &&
                    editorSnapshot.busyReason == BusyReason.PREVIEW
                )
        ) {
            TableBusyOverlay(
                progress = busyProgress,
                onCancel = picTsumuController.operationController::onCancelSave,
                showCancel = saving,
            )
        }
    }
}
