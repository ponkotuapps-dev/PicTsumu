package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Point
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.ui.AppDialogCallbacks
import dev.ponkotuapps.picTsumu.common.ui.AppOperationCallbacks
import dev.ponkotuapps.picTsumu.common.ui.AppPlatformConfig
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuApp
import dev.ponkotuapps.picTsumu.common.ui.ProjectLoadStatus
import dev.ponkotuapps.picTsumu.common.ui.Screen
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.progress.ImageImportOverlay
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.flow.update

/** Android's Compose host: observe project state, bridge lifecycle events, and display shared UI. */
@Composable
internal fun MainActivityContent(
    viewModel: MainViewModel,
    lifecycle: Lifecycle,
    window: Window,
    windowManager: WindowManager,
    settingsCallbacks: SettingsScreenCallbacks,
    advancedCallbacks: AdvancedScreenCallbacks,
    dialogCallbacks: AppDialogCallbacks,
    tableCallbacks: TableScreenCallbacks,
    saveCallbacks: SaveScreenCallbacks,
    operationCallbacks: AppOperationCallbacks,
    onLaunchPublishedImage: (PublishedImage, Boolean, String) -> Unit,
) {
    val uiState = viewModel.uiState
    val loadStatus = viewModel.loadStatus.collectAsState()
    val busyReason = viewModel.busyReason.collectAsState()
    val saving = viewModel.saving.collectAsState()
    val importing = viewModel.importing.collectAsState()
    val pendingSharedImage = viewModel.pendingSharedImage.collectAsState()
    val pendingPickedImage = viewModel.pendingPickedImageState.collectAsState()
    val deferredShareError = viewModel.deferredShareError.collectAsState()
    val imageImport = viewModel.imageImport.collectAsState()
    val windowProgressActive = viewModel.windowProgressActive.collectAsState()
    val permissionRequest = viewModel.permissionRequest.collectAsState()
    val importFailed = viewModel.importFailed.collectAsState()
    val lifecycleState = lifecycle.currentStateFlow.collectAsState()
    val editorState = uiState.takeIf { loadStatus.value == LoadStatus.READY }
    // 進捗表示はActivity内のレイヤーなので、Androidの戻る操作を明示的に抑止する。
    BackHandler(enabled = windowProgressActive.value) {}

    // A picker result can arrive while the process-wide project is loading.
    LaunchedEffect(
        editorState,
        busyReason.value,
        pendingSharedImage.value,
        pendingPickedImage.value,
        importing.value,
    ) {
        if (editorState != null) {
            if (pendingSharedImage.value != null) editorState.select(Screen.Table)
            viewModel.imageImportController.resumePendingSelection()
        }
    }
    LaunchedEffect(
        editorState,
        importFailed.value,
        lifecycleState.value,
    ) {
        if (editorState != null &&
            importFailed.value &&
            lifecycleState.value.isAtLeast(Lifecycle.State.RESUMED) &&
            AndroidImportJob.takeFailure()
        ) {
            uiState.operationError = OperationError.LOAD
        }
    }

    // deferredShareError を importError に移動する
    LaunchedEffect(
        editorState,
        busyReason.value,
        saving.value,
        importing.value,
        permissionRequest.value,
        deferredShareError.value,
    ) {
        if (viewModel.activityState.value.deferredShareError != null &&
            editorState != null &&
            !saving.value &&
            !editorState.isBusy &&
            !importing.value &&
            permissionRequest.value == null
        ) {
            uiState.operationError = viewModel.activityState.value.deferredShareError
            viewModel.activityState.update { it.copy(deferredShareError = null) }
        }
    }
    val colors = selectedAppColors(appPref)
    LaunchedEffect(colors) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !colors.isDark
            isAppearanceLightNavigationBars = !colors.isDark
        }
    }
    CompositionLocalProvider(LocalPublishedImageLauncher provides onLaunchPublishedImage) {
        val windowSize = if (Build.VERSION.SDK_INT >= 30) {
            windowManager.maximumWindowMetrics.bounds.let { IntSize(it.width(), it.height()) }
        } else {
            @Suppress("DEPRECATION")
            Point().also { windowManager.defaultDisplay.getRealSize(it) }
                .let { IntSize(it.x, it.y) }
        }
        AppTheme(colors) {
            when {
                loadStatus.value == LoadStatus.FAILED -> ProjectLoadStatus(failed = true)
                editorState == null -> Box(Modifier.fillMaxSize()) {
                    ProjectLoadStatus(failed = false)
                    val current = imageImport.value
                    if (current.copiedBytes != null) {
                        ImageImportOverlay(
                            current.copiedBytes,
                            AndroidImportJob::cancel,
                            cancelEnabled = current.cancelEnabled,
                            generatingThumbnail = current.generatingThumbnail,
                            thumbnailProgress = current.thumbnailProgress,
                        )
                    }
                }

                else -> PicTsumuApp(
                    contentRegistry = viewModel.contentRegistry,
                    dialogScope = viewModel.dialogScope,
                    state = editorState,
                    preferences = appPref,
                    colors = colors,
                    platformConfig = remember(windowSize) {
                        AppPlatformConfig(
                            previewScreenSize = windowSize,
                            showAndroidOutputFolder = true,
                        )
                    },
                    settingsCallbacks = settingsCallbacks,
                    advancedCallbacks = advancedCallbacks,
                    dialogCallbacks = dialogCallbacks,
                    tableScreenCallbacks = tableCallbacks,
                    saveScreenCallbacks = saveCallbacks,
                    operationCallbacks = operationCallbacks,
                    desktopOutputFolder = remember { mutableStateOf(null) },
                    imageImport = imageImport,
                    failureDatabase = koin.get<FailureDatabase>(),
                    interactionState = viewModel.presentation.interactionState.collectAsState(),
                    dialogState = viewModel.presentation.dialogState.collectAsState(),
                    savedImage = viewModel.presentation.savedImagePresentation.collectAsState(),
                )
            }
        }
    }
}
