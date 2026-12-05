package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Point
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuScreen
import dev.ponkotuapps.picTsumu.common.ui.ProjectLoadStatus
import dev.ponkotuapps.picTsumu.common.ui.Screen
import dev.ponkotuapps.picTsumu.common.ui.progress.ImageImportOverlay
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import kotlinx.coroutines.flow.update

/** Android's Compose host: observe project state, bridge lifecycle events, and display shared UI. */
@Composable
internal fun MainActivityContent(
    viewModel: MainViewModel,
    lifecycle: Lifecycle,
    window: Window,
    windowManager: WindowManager,
) {
    val uiState = viewModel.uiState
    val operationController = viewModel.picTsumuController.operationController
    val presentation = (operationController as AndroidOperationController).presentation
    val loadStatus = presentation.loadStatus.collectAsState()
    val busyReason = presentation.busyReason.collectAsState()
    val saving = presentation.saving.collectAsState()
    val importing = presentation.importing.collectAsState()
    val pendingSharedImage = presentation.pendingSharedImage.collectAsState()
    val permissionRequest = AndroidSaveJob.permissionRequest.collectAsState()
    val importFailed = AndroidImportJob.failure.collectAsState()
    val lifecycleState = lifecycle.currentStateFlow.collectAsState()
    val editorState = uiState.takeIf { loadStatus.value == LoadStatus.READY }
    // 進捗表示はActivity内のレイヤーなので、Androidの戻る操作を明示的に抑止する。
    BackHandler(enabled = operationController.windowProgressActive.collectAsState().value) {}

    // A picker result can arrive while the process-wide project is loading.
    LaunchedEffect(
        editorState,
        busyReason.value,
        pendingSharedImage.value,
        presentation.pendingPickedImage.collectAsState().value,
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
        presentation.deferredShareError.collectAsState().value,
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
                val current = operationController.imageImport.collectAsState().value
                if (current.copiedBytes != null) {
                    ImageImportOverlay(
                        current.copiedBytes,
                        operationController::onCancelImport,
                        cancelEnabled = current.cancelEnabled,
                        generatingThumbnail = current.generatingThumbnail,
                        thumbnailProgress = current.thumbnailProgress,
                    )
                }
            }

            else -> PicTsumuScreen(
                picTsumuController = viewModel.picTsumuController,
                colors = colors,
                previewSizeLimit = rememberUpdatedState(windowSize),
            )
        }
    }
}
