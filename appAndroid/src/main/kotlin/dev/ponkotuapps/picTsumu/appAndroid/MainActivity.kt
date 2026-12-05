package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.graphics.Point
import androidx.compose.ui.unit.IntSize
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.resources.archive_failed
import dev.ponkotuapps.picTsumu.common.resources.archive_exported
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.dialog_operation_failed
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_failed
import dev.ponkotuapps.picTsumu.common.resources.cleanup_failed
import dev.ponkotuapps.picTsumu.common.resources.grid_edit_failed
import dev.ponkotuapps.picTsumu.common.resources.image_access_request_failed
import dev.ponkotuapps.picTsumu.common.resources.image_access_settings_failed
import dev.ponkotuapps.picTsumu.common.resources.image_load_failed
import dev.ponkotuapps.picTsumu.common.resources.image_picker_failed
import dev.ponkotuapps.picTsumu.common.resources.image_remove_failed
import dev.ponkotuapps.picTsumu.common.resources.merge_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.move_failed
import dev.ponkotuapps.picTsumu.common.resources.swap_failed
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image
import dev.ponkotuapps.picTsumu.common.resources.open_saved_image_failed
import dev.ponkotuapps.picTsumu.common.resources.operation_cancelled
import dev.ponkotuapps.picTsumu.common.resources.reset_failed
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_name_failed
import dev.ponkotuapps.picTsumu.common.resources.save_succeeded
import dev.ponkotuapps.picTsumu.common.resources.share_saved_image
import dev.ponkotuapps.picTsumu.common.resources.share_saved_image_failed
import dev.ponkotuapps.picTsumu.common.resources.shared_image_busy
import dev.ponkotuapps.picTsumu.common.resources.shared_image_invalid
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_failed
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.progress.ImageImportOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.isWindowProgressActive
import dev.ponkotuapps.picTsumu.common.ui.dialog.FullWidthTextButton
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuApp
import dev.ponkotuapps.picTsumu.common.ui.ProjectLoadStatus
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.Screen
import dev.ponkotuapps.picTsumu.common.util.koin
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.selectedAppColors
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.stringResource
import java.io.File

/** Android の編集画面と画像選択・保存・共有などの OS 操作を接続する Activity。 */
class MainActivity : ComponentActivity() {

    companion object {
        /** Activity 内の操作や結果を記録するログ。 */
        private val log = LogTag("MainActivity")

        /**
         * Instrumentation substitutes an isolated directory.
         * no external intent can set it.
         */
        @Volatile
        internal var projectDirectoryOverride: File? = null
    }

    /** 画面再生成後も維持される Android 固有の画面状態と操作。 */
    internal val viewModel by lazy {
        ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                /** 共通状態とプロジェクト保存先を渡して ViewModel を作る。 */
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MainViewModel(koin.get(), application, projectDirectoryOverride ?: filesDir, appPref) as T
            },
        )[MainViewModel::class.java]
    }
    /** プロセス内で共有する編集・処理状態。 */
    private val uiState get() = viewModel.uiState
    /** プロジェクトと管理画像の保存先。 */
    private val repository get() = viewModel.repository
    /** 初期ロードが失敗したかどうか。 */
    internal val loadFailed: Boolean get() = uiState.loadStatus == LoadStatus.FAILED

    /** 保存に必要な実行時権限の要求とその結果を受け取る。 */
    private val savePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val request = AndroidSaveJob.takePermissionRequest() ?: return@registerForActivityResult
        when {
            missingSavePermissions().isEmpty() -> if (!startSave(request)) uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
            uiState.isNotLoaded -> {
                uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
                log.w("savePermissions: uiState not loaded.")
            }
            else -> {
                uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
                viewModel.activityState.update { it.copy(permissionDenied = true) }
            }
        }
    }

    /** ZIP ピッカーの結果を受け取る。 */
    private val archivePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.prepareArchive(uri, fromPicker = true)
        else uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
    }

    /** OS の写真ピッカーで選択した画像を受け取る。 */
    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia(), ::pickedImage)
    /** 画像アプリから選択された画像を受け取る。 */
    private val galleryPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        pickedImage(if (result.resultCode == RESULT_OK) result.data?.data else null)
    }

    /** ピッカー結果を ViewModel に引き渡す。 */
    private fun pickedImage(uri: Uri?) {
        viewModel.receivePickedImage(uri)
    }

    /** Android の状態復元に必要な画面情報を保存する。 */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewModel.saveState(outState)
    }

    /** 表のロードまたは状態復元を開始し、初回 Intent と Compose 画面を接続する。 */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.loadOrRestore(savedInstanceState)
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
        setContent {
            // 画像閲覧可能なら真
            var fullImageAccess by remember { mutableStateOf(hasFullImageAccess()) }

            // 画像閲覧権限の要求結果コールバック
            val imagePermissions = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions(),
            ) { fullImageAccess = hasFullImageAccess() }

            DisposableEffect(lifecycle) {
                val observer = LifecycleEventObserver { _, event ->
                    // onResumeタイミングで画像閲覧権限の有無を再確認
                    if (event == Lifecycle.Event.ON_RESUME) fullImageAccess = hasFullImageAccess()
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            val activityState by viewModel.activityState.collectAsState()
            val editorSnapshot by uiState.snapshot.collectAsState()
            val archiveState by uiState.archive.collectAsState()
            val editorState = uiState.takeIf { editorSnapshot.loadStatus == LoadStatus.READY }
            val saveState by uiState.saveState.collectAsState()
            val saveProgress by uiState.saveProgress.collectAsState()
            val permissionRequest by AndroidSaveJob.permissionRequest.collectAsState()
            val imageImport by AndroidImportJob.state.collectAsState()
            val importFailed by AndroidImportJob.failure.collectAsState()
            val lifecycleState by lifecycle.currentStateFlow.collectAsState()
            val saving = saveState is SaveState.Running
            // 進捗表示はActivity内のレイヤーなので、Androidの戻る操作を明示的に抑止する。
            BackHandler(enabled = isWindowProgressActive(saving, imageImport?.bytes, editorSnapshot.busyReason)) {}
            val published = (saveState as? SaveState.Succeeded)?.output?.let {
                PublishedImage(it.location.toUri(), it.displayName, it.relativePath)
            }
            val openFailed = stringResource(Res.string.open_saved_image_failed, "")
            val shareFailed = stringResource(Res.string.share_saved_image_failed, "")
            // A picker result can arrive while the process-wide project is loading.
            LaunchedEffect(editorState, editorSnapshot.busyReason, activityState.pendingSharedImage, activityState.pendingPickedImage, imageImport != null) {
                if (editorState != null) {
                    if (activityState.pendingSharedImage != null) editorState.select(Screen.Table)
                    if (!editorState.isBusy) {
                        val pending = viewModel.pendingPickedImage
                        if (pending != null) {
                            if (viewModel.acceptPickedImage(pending.first, pending.second, pending.third)) {
                                viewModel.activityState.update { state ->
                                    if (state.pendingPickedImage == pending) state.copy(pendingPickedImage = null) else state
                                }
                            }
                        } else if (viewModel.pendingPlacement != null) {
                            editorState.tryBeginBusy(BusyReason.PICKING_IMAGE)
                        }
                    }
                }
            }
            LaunchedEffect(
                editorState,
                importFailed,
                lifecycleState,
            ) {
                if (editorState != null &&
                    importFailed &&
                    lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
                    AndroidImportJob.takeFailure()
                ) uiState.operationError = OperationError.LOAD
            }

            // deferredShareError を importError に移動する
            LaunchedEffect(
                editorState,
                editorState?.busyReason,
                saving,
                imageImport,
                permissionRequest,
                activityState.deferredShareError,
            ) {
                if (viewModel.activityState.value.deferredShareError != null &&
                    editorState != null &&
                    !saving &&
                    !editorState.isBusy &&
                    imageImport == null &&
                    permissionRequest == null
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
            when {
                editorSnapshot.loadStatus == LoadStatus.FAILED -> AppTheme(colors) { ProjectLoadStatus(failed = true) }
                editorState == null -> AppTheme(colors) {
                    Box(Modifier.fillMaxSize()) {
                        ProjectLoadStatus(failed = false)
                        imageImport?.let {
                            ImageImportOverlay(
                                it.bytes,
                                AndroidImportJob::cancel,
                                cancelEnabled = !it.cancelling,
                                generatingThumbnail = it.generatingThumbnail,
                                thumbnailProgress = it.thumbnailProgress,
                            )
                        }
                    }
                }

                else -> PicTsumuApp(
                    contentRegistry = viewModel.contentRegistry,
                    dialogScope = viewModel.dialogScope,
                    state = editorState,
                    preferences = appPref,
                    colors = colors,
                    previewScreenSize = if (Build.VERSION.SDK_INT >= 30) {
                        windowManager.maximumWindowMetrics.bounds.let { IntSize(it.width(), it.height()) }
                    } else {
                        @Suppress("DEPRECATION")
                        Point().also { windowManager.defaultDisplay.getRealSize(it) }.let { IntSize(it.x, it.y) }
                    },
                    loadOssInfo = {
                        listOf(R.raw.gradle_dependencies, R.raw.rust_dependencies, R.raw.native_dependencies).map { id ->
                            resources.openRawResource(id).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        }
                    },
                    onExportArchive = { viewModel.exportArchive() },
                    onChooseArchive = {
                        if (uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)) {
                            try { archivePicker.launch(arrayOf("application/zip", "application/x-zip-compressed")) }
                            catch (failure: Exception) {
                                recordFailure(failure)
                                uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
                                viewModel.activityState.update { it.copy(activityError = failure.message ?: failure.toString()) }
                            }
                        }
                    },
                    archiveConfirmationPending = archiveState.pending != null,
                    onConfirmArchive = viewModel::confirmArchive,
                    onDismissArchive = viewModel::dismissArchive,
                    archiveMessage = archiveState.message?.let { stringResource(Res.string.archive_exported, it) },
                    onDismissArchiveMessage = { uiState.archive.update { it.copy(message = null) } },
                    onChooseImage = { x: Int, y: Int ->
                        if (uiState.isNotLoaded || uiState.isBusy) return@PicTsumuApp
                        activityState.pendingSharedImage?.let { uri ->
                            viewModel.acceptSharedImage(uri, x, y)
                            return@PicTsumuApp
                        }
                        if (!uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)) return@PicTsumuApp
                        viewModel.pendingPlacement = x to y
                        try {
                            when {
                                hasFullImageAccess() ->
                                    galleryPicker.launch(imageAppChooser())

                                else -> picker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            }
                        } catch (failure: RuntimeException) {
                            recordFailure(failure)
                            uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
                            viewModel.pendingPlacement = null
                            uiState.operationError = OperationError.PICKER
                        }
                    },
                    onRemoveImage = { x, y ->
                        // 指定セルの画像を表から外し、参照されない管理ファイルの回収を試みる
                        viewModel.editTable(OperationError.REMOVE, cleanup = true) {
                            repository.removeAt(x, y)
                        }
                    },
                    onRemoveSelectedImages = { points: Set<ProjectTable.Point>, expected: ProjectTable ->
                        // 選択した複数セルの画像を削除する
                        viewModel.editTable(OperationError.REMOVE, cleanup = true) {
                            repository.removeSelectedImages(points, expected)
                        }
                    },
                    onResetTable = { expected ->
                        // 期待した表を空表に戻し、不要になった管理ファイルを回収する
                        viewModel.editTable(OperationError.RESET, cleanup = true) {
                            repository.resetTable(expected)
                        }
                    },
                    onCellSettings = { x, y, settings, expected ->
                        // 指定セルの画像設定を期待した表に適用する
                        viewModel.editTable(OperationError.CELL_SETTINGS) {
                            repository.updateCellSettings(x, y, settings, expected)
                        }
                    },
                    onResetCellSettings = { points, defaults, expected ->
                        // 選択した画像の設定を指定された既定値へ戻す
                        viewModel.editTable(OperationError.CELL_SETTINGS) {
                            repository.resetCellSettings(points, defaults, expected)
                        }
                    },
                    onPatchCellSettings = { points, patch, expected ->
                        // 選択した画像設定の指定項目だけを変更する
                        viewModel.editTable(OperationError.CELL_SETTINGS) {
                            repository.patchCellSettings(points, patch, expected)
                        }
                    },
                    onUpdateCellDefaults = { new, old, apply, expected ->
                        // 新しい画像設定の既定値を保存し、指定時は既存画像にも適用する
                        viewModel.editTable(OperationError.CELL_SETTINGS) {
                            repository.updateCellDefaults(
                                newDefaults = new,
                                expectedDefaults = old,
                                applyToCells = apply,
                                expected = expected,
                            )
                        }
                    },
                    platformSettings = { enabled ->
                        val requestFailure = stringResource(Res.string.image_access_request_failed)
                        val settingsFailure = stringResource(Res.string.image_access_settings_failed)
                        AndroidImageAccessSettings(
                            full = fullImageAccess,
                            enabled = enabled && !editorState.isBusy,
                            request = {
                                try {
                                    imagePermissions.launch(imageReadPermissions(Build.VERSION.SDK_INT))
                                } catch (failure: RuntimeException) {
                                    recordFailure(failure)
                                    viewModel.activityState.update {
                                        it.copy(activityError = "$requestFailure: ${failure.message ?: failure}")
                                    }
                                }
                            },
                            openSettings = {
                                try {
                                    startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            "package:$packageName".toUri(),
                                        ),
                                    )
                                } catch (failure: RuntimeException) {
                                    recordFailure(failure)
                                    viewModel.activityState.update {
                                        it.copy(activityError = "$settingsFailure: ${failure.message ?: failure}")
                                    }
                                }
                            },
                        )
                    },
                    onEditGrid = { operation, index, expected ->
                        // 期待した表を前提に行または列の挿入・削除を行う
                        viewModel.editTable(OperationError.GRID_EDIT) {
                            repository.editGrid(operation, index, expected)
                        }
                    },
                    onMoveCells = { selected, target, expected ->
                        // 選択セルを指定位置へ移動し、上書きされた画像の回収を試みる
                        viewModel.editTable(OperationError.MOVE, cleanup = true) {
                            repository.moveCells(selected, target, expected)
                        }
                    },
                    onSwapImages = { selected, target, expected ->
                        viewModel.editTable(OperationError.SWAP) { repository.swapImages(selected, target, expected) }
                    },
                    onMergeCells = { selected, expected ->
                        // 選択範囲を結合セルにする
                        viewModel.editTable(OperationError.MERGE, cleanup = true) {
                            repository.mergeCells(selected, expected)
                        }
                    },
                    onUnmergeCell = { x, y, expected ->
                        // 指定セルを含む結合を解除する
                        viewModel.editTable(OperationError.MERGE, cleanup = true) {
                            repository.unmergeCell(x, y, expected)
                        }
                    },
                    onLoadThumbnail = ::loadThumbnail,
                    onCheckSource = { File(it).let { source -> source.isFile && source.canRead() } },
                    onWorkSpaceBytes = ::availableWorkBytes,
                    temporaryWorkBytes = editorSnapshot.temporaryWorkBytes,
                    onRefreshTemporaryWork = { viewModel.inspectTemporaryWork(false) },
                    onClearTemporaryWork = { viewModel.inspectTemporaryWork(true) },
                    onDestinationSpaceBytes = ::availableDestinationBytes,
                    onPreview = { width, height ->
                        viewModel.preview(width, height)
                    },
                    previewImage = editorSnapshot.previewImage,
                    previewLoading = editorSnapshot.previewLoading,
                    previewError = editorSnapshot.previewError,
                    canChooseImage = !editorState.isBusy,
                    sharedImagePending = activityState.pendingSharedImage != null,
                    onCancelSharedImage = { viewModel.activityState.update { it.copy(pendingSharedImage = null) } },
                    importCopiedBytes = imageImport?.bytes,
                    importGeneratingThumbnail = imageImport?.generatingThumbnail == true,
                    importThumbnailProgress = imageImport?.thumbnailProgress,
                    onCancelImport = AndroidImportJob::cancel,
                    importCancelEnabled = imageImport != null && imageImport?.cancelling == false,
                    onOutputNameChange = viewModel::editOutputName,
                    onOutputFolderChange = viewModel::editOutputFolder,
                    showAndroidOutputFolder = true,
                    onOutputSettingsChange = { viewModel.editOutputSettings(it) },
                    onSave = ::requestSave,
                    onCancel = AndroidSaveJob::cancel,
                    cancelEnabled = saving,
                    saving = saving,
                    failureDatabase = koin.get<FailureDatabase>(),
                    failureHistoryAvailable = saveState is SaveState.Failed,
                    openFailureHistory = activityState.openFailureHistory,
                    onFailureHistoryOpened = {
                        viewModel.activityState.update { it.copy(openFailureHistory = false) }
                        intent?.removeExtra(AndroidSaveService.EXTRA_FAILURE_HISTORY)
                        AndroidSaveJob.dismiss()
                    },
                    permissionDenied = activityState.permissionDenied,
                    onDismissPermission = {
                        viewModel.activityState.update { it.copy(permissionDenied = false) }
                    },
                    onOpenAppSettings = {
                        viewModel.activityState.update { it.copy(permissionDenied = false) }
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                "package:$packageName".toUri(),
                            ),
                        )
                    },
                    progress = if (saving) saveProgress.row to saveProgress.total else null,
                    processLog = saveProgress.log,
                    savedImageMessage = published?.let {
                        stringResource(
                            Res.string.save_succeeded,
                            "${it.relativePath.trimEnd('/')}/${it.displayName}",
                        )
                    },
                    onDismissSavedImage = AndroidSaveJob::dismiss,
                    savedImageActions = {
                        published?.let { image ->
                            FullWidthTextButton(stringResource(Res.string.open_saved_image)) {
                                launchPublishedImage(image, false, openFailed)
                            }
                            FullWidthTextButton(stringResource(Res.string.share_saved_image)) {
                                launchPublishedImage(image, true, shareFailed)
                            }
                        }
                    },
                    errorMessage = uiState.cleanupWarning?.let {
                        stringResource(
                            Res.string.cleanup_failed,
                            it.first,
                            it.second,
                        )
                    }
                        ?: uiState.temporaryWorkError?.let {
                            stringResource(Res.string.temporary_work_failed, it)
                        }
                        ?: archiveState.error?.let { stringResource(Res.string.message_with_detail, stringResource(Res.string.archive_failed), it) }
                        ?: activityState.activityError ?: when (val current = saveState) {
                            is SaveState.Failed -> stringResource(
                                Res.string.message_with_detail,
                                stringResource(Res.string.save_failed),
                                current.message,
                            )

                            SaveState.Cancelled -> stringResource(Res.string.operation_cancelled)
                            else -> null
                        } ?: when (uiState.operationError) {
                            OperationError.SAVE_NAME -> stringResource(Res.string.save_name_failed)
                            OperationError.PICKER -> stringResource(Res.string.image_picker_failed)
                            OperationError.LOAD -> stringResource(Res.string.image_load_failed)
                            OperationError.REMOVE -> stringResource(Res.string.image_remove_failed)
                            OperationError.MOVE -> stringResource(Res.string.move_failed)
                            OperationError.SWAP -> stringResource(Res.string.swap_failed)
                            OperationError.MERGE -> stringResource(Res.string.merge_failed)
                            OperationError.RESET -> stringResource(Res.string.reset_failed)
                            OperationError.CELL_SETTINGS -> stringResource(Res.string.cell_settings_failed)
                            OperationError.GRID_EDIT -> stringResource(Res.string.grid_edit_failed)
                            OperationError.SHARE_INVALID -> stringResource(Res.string.shared_image_invalid)
                            OperationError.SHARE_BUSY -> stringResource(Res.string.shared_image_busy)
                            OperationError.DIALOG -> stringResource(Res.string.dialog_operation_failed)
                            null -> null
                        },
                    onDismissError = {
                        when {
                            uiState.cleanupWarning != null -> uiState.dismissCleanupWarning()
                            uiState.temporaryWorkError != null -> uiState.temporaryWorkError = null
                            uiState.archive.value.error != null -> uiState.archive.update { it.copy(error = null) }
                            viewModel.activityState.value.activityError != null ->
                                viewModel.activityState.update { it.copy(activityError = null) }
                            AndroidSaveJob.state.value is SaveState.Failed ||
                                AndroidSaveJob.state.value is SaveState.Cancelled -> AndroidSaveJob.dismiss()
                            else -> uiState.operationError = null
                        }
                    },
                )
            }
        }
    }

    /** 起動済み Activity に届いた共有・失敗履歴要求を処理する。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** 失敗履歴の表示要求と画像共有 Intent をそれぞれ処理する。 */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(
                AndroidSaveService.EXTRA_FAILURE_HISTORY,
                false,
            )
        ) viewModel.activityState.update {
            it.copy(openFailureHistory = true)
        }
        receiveSharedImage(intent)
    }

    /** 保存済み画像を外部アプリで開くか、共有先を選択する。
     * @param image 操作対象の保存済み画像。
     * @param share true なら共有、false なら閲覧する。
     * @param failurePrefix 起動に失敗した場合にエラー詳細の先頭へ付ける文言。
     */
    private fun launchPublishedImage(image: PublishedImage, share: Boolean, failurePrefix: String) {
        try {
            val intent = publishedImageIntent(image, share)
            startActivity(
                when {
                    share -> Intent.createChooser(intent, null)
                    else -> intent
                },
            )
            AndroidSaveJob.dismiss()
        } catch (ex: Throwable) {
            recordFailure(ex)
            viewModel.activityState.update {
                it.copy(activityError = failurePrefix + (ex.message ?: ex.toString()))
            }
        }
    }

    /** 画面が非表示になる前に、失敗した出力設定の保存を再試行する。 */
    override fun onPause() {
        viewModel.savePendingOutputSettings()
        super.onPause()
    }

    /** Activity 終了時、未完了の保存権限要求を回収する。 */
    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations && AndroidSaveJob.takePermissionRequest() != null) {
            uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
        super.onDestroy()
    }

    /** 現在の表の保存を開始する。必要な権限があれば先に要求する。 */
    internal fun requestSave() {
        if (!uiState.tryBeginBusy(BusyReason.SAVE_PERMISSION)) return
        var retained = false
        try {
            if (AndroidImportJob.state.value != null || !validAndroidOutputFolder(uiState.outputFolder)) return
            val request = SaveJobRequest(
                table = uiState.table,
                options = appPref.layoutOptions(),
                folder = uiState.outputFolder,
            )
            val permissions = missingSavePermissions()
            when {
                permissions.isEmpty() -> retained = startSave(request)
                AndroidSaveJob.beginPermissionRequest(request) -> {
                    retained = true
                    savePermissions.launch(permissions.toTypedArray())
                }
            }
        } catch (failure: Exception) {
            recordFailure(failure)
            AndroidSaveJob.takePermissionRequest()
            retained = false
            viewModel.activityState.update { it.copy(activityError = failure.message ?: failure.toString()) }
        } finally {
            if (!retained) uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
    }

    /**
     * 不足している実行時権限を列挙する
     */
    private fun missingSavePermissions() = buildList {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) add(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** 保存要求を Foreground Service へ渡す。処理状態は AndroidSaveJob が管理する。 */
    private fun startSave(request: SaveJobRequest): Boolean {
        return try {
            val started =
                uiState.isLoaded && AndroidSaveJob.start(
                    context = this,
                    table = request.table,
                    options = request.options,
                    folder = request.folder,
                )
            started || AndroidSaveJob.state.value is SaveState.Running
        } catch (failure: Exception) {
            recordFailure(failure)
            viewModel.activityState.update {
                it.copy(activityError = failure.message ?: failure.toString())
            }
            false
        }
    }

    /** 捕捉した操作エラーをログと例外計測に渡す。 */
    private fun recordFailure(failure: Throwable) {
        log.e(failure)
        runCatching { telemetry.e(failure) }
    }

    /** 画像共有を受け取り、URI を配置先の選択まで保留する。 */
    private fun receiveSharedImage(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_SEND) return
        if (viewModel.activityState.value.pendingSharedImage != null ||
            viewModel.pendingPickedImage != null ||
            viewModel.pendingPlacement != null ||
            AndroidImportJob.state.value != null ||
            AndroidSaveJob.state.value is SaveState.Running ||
            AndroidSaveJob.permissionRequest.value != null ||
            (uiState.isLoaded && uiState.isBusy)
        ) {
            viewModel.activityState.update { it.copy(deferredShareError = OperationError.SHARE_BUSY) }
        } else {
            val uri = when {
                incoming.type?.startsWith("image/") == true -> runCatching {
                    IntentCompat.getParcelableExtra(incoming, Intent.EXTRA_STREAM, Uri::class.java)
                        ?: incoming.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                }.onFailure(::recordFailure).getOrNull()

                else -> null
            }
            if (uri == null || uri.scheme !in setOf("content", "file")) {
                viewModel.activityState.update { it.copy(deferredShareError = OperationError.SHARE_INVALID) }
                return
            }
            viewModel.activityState.update { it.copy(pendingSharedImage = uri) }
            if (uiState.isLoaded) uiState.select(Screen.Table)
        }
    }

    /** 管理画像のサムネイルを寸法・ファイルサイズ検査後に読み込む。 */
    private fun loadThumbnail(imageFile: String): ImageBitmap? {
        return loadAndroidThumbnail(imageFile)
    }

    /** キャッシュ領域を含むファイルシステムの利用可能バイト数を返す。 */
    private fun availableWorkBytes(): Long = android.os.StatFs(cacheDir.absolutePath).availableBytes

    /** Android の共有ストレージが使用可能か確認し、空き容量を返す。 */
    @Suppress("DEPRECATION")
    private fun availableDestinationBytes(folder: String): Long {
        require(validAndroidOutputFolder(folder))
        require(android.os.Environment.getExternalStorageState() == android.os.Environment.MEDIA_MOUNTED)
        return android.os.StatFs(android.os.Environment.getExternalStorageDirectory().absolutePath).availableBytes
    }
}
