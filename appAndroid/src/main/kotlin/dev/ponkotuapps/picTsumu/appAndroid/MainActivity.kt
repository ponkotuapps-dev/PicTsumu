package dev.ponkotuapps.picTsumu.appAndroid

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.image_access_request_failed
import dev.ponkotuapps.picTsumu.common.resources.image_access_settings_failed
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.AppDialogCallbacks
import dev.ponkotuapps.picTsumu.common.ui.AppOperationCallbacks
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.save.SaveScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.settings.SettingsScreenCallbacks
import dev.ponkotuapps.picTsumu.common.ui.table.TableScreenCallbacks
import dev.ponkotuapps.picTsumu.common.util.koin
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

    /** 初期ロードが失敗したかどうか。 */
    internal val loadFailed: Boolean get() = uiState.loadStatus == LoadStatus.FAILED

    /** 保存に必要な実行時権限の要求とその結果を受け取る。 */
    private val savePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.outputController.receiveSavePermissions(this, ::missingSavePermissions)
    }

    /** ZIP ピッカーの結果を受け取る。 */
    private val archivePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.archiveController.prepareArchive(uri, fromPicker = true)
        } else {
            uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
        }
    }

    /** OS の写真ピッカーで選択した画像を受け取る。 */
    private val picker = registerForActivityResult(ActivityResultContracts.PickVisualMedia(), ::pickedImage)

    /** 画像アプリから選択された画像を受け取る。 */
    private val galleryPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        pickedImage(if (result.resultCode == RESULT_OK) result.data?.data else null)
    }

    /** 画像の閲覧権限。権限要求結果と onResume で更新し、Compose から直接購読する。 */
    private var fullImageAccess by mutableStateOf(false)

    /** Android の画像閲覧権限を要求する。 */
    private val imagePermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        fullImageAccess = hasFullImageAccess()
    }

    /** 設定タブのプラットフォーム固有操作。 Activity の寿命の間だけ保持する。 */
    private val settingsCallbacks by lazy {
        SettingsScreenCallbacks(
            loadOssInfo = {
                listOf(
                    R.raw.gradle_dependencies,
                    R.raw.rust_dependencies,
                    R.raw.native_dependencies,
                ).map { id ->
                    resources.openRawResource(id).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
            },
            onRefreshTemporaryWork = { viewModel.projectController.inspectTemporaryWork(false) },
            onClearTemporaryWork = { viewModel.projectController.inspectTemporaryWork(true) },
            platformSettings = { enabled ->
                val requestFailure = stringResource(Res.string.image_access_request_failed)
                val settingsFailure = stringResource(Res.string.image_access_settings_failed)
                AndroidImageAccessSettings(
                    full = fullImageAccess,
                    enabled = enabled && !uiState.isBusy,
                    request = {
                        try {
                            imagePermissions.launch(imageReadPermissions(Build.VERSION.SDK_INT))
                        } catch (@Suppress("TooGenericExceptionCaught") failure: RuntimeException) {
                            // Platform/lifecycle callbacks may fail during external activity launch.
                            recordFailure(failure)
                            viewModel.activityState.update {
                                it.copy(
                                    activityError = "$requestFailure: ${failure.message ?: failure}",
                                )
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
                        } catch (@Suppress("TooGenericExceptionCaught") failure: RuntimeException) {
                            // Platform/lifecycle callbacks may fail during external activity launch.
                            recordFailure(failure)
                            viewModel.activityState.update {
                                it.copy(
                                    activityError = "$settingsFailure: ${failure.message ?: failure}",
                                )
                            }
                        }
                    },
                )
            },
        )
    }

    /** アーカイブの入出力操作。 Activity の寿命の間だけ保持する。 */
    private val advancedCallbacks by lazy {
        AdvancedScreenCallbacks(
            onExport = { viewModel.archiveController.exportArchive() },
            onImport = {
                viewModel.archiveController.chooseArchive {
                    archivePicker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
                }
            },
        )
    }

    /** アプリ全体のダイアログ操作。 Activity の寿命の間だけ保持する。 */
    private val dialogCallbacks by lazy {
        AppDialogCallbacks(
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
            onDismissSavedImage = AndroidSaveJob::dismiss,
            onFailureHistoryOpened = {
                viewModel.activityState.update { it.copy(openFailureHistory = false) }
                intent?.removeExtra(AndroidSaveService.EXTRA_FAILURE_HISTORY)
                AndroidSaveJob.dismiss()
            },
            onDismissError = {
                when {
                    uiState.cleanupWarning != null -> uiState.dismissCleanupWarning()
                    uiState.temporaryWorkError != null -> uiState.temporaryWorkError = null
                    uiState.archive.value.error != null ->
                        uiState.archive.update { it.copy(error = null) }

                    viewModel.activityState.value.activityError != null ->
                        viewModel.activityState.update { it.copy(activityError = null) }

                    AndroidSaveJob.state.value is SaveState.Failed ||
                        AndroidSaveJob.state.value is SaveState.Cancelled -> AndroidSaveJob.dismiss()

                    else -> uiState.operationError = null
                }
            },
            onConfirmArchive = viewModel.archiveController::confirmArchive,
            onDismissArchive = viewModel.archiveController::dismissArchive,
            onDismissArchiveMessage = { uiState.archive.update { it.copy(message = null) } },
        )
    }

    /** 表編集・画像選択操作。 Activity の寿命の間だけ保持する。 */
    private val tableCallbacks by lazy {
        TableScreenCallbacks(
            onChooseImage = { x, y ->
                viewModel.imageImportController.chooseImage(x, y) {
                    if (hasFullImageAccess()) {
                        galleryPicker.launch(imageAppChooser())
                    } else {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
            },
            onRemoveImage = { x, y ->
                // 指定セルの画像を表から外し、参照されない管理ファイルの回収を試みる
                viewModel.projectController.editTable(OperationError.REMOVE, cleanup = true) {
                    removeAt(x, y)
                }
            },
            onRemoveSelectedImages = { points: Set<ProjectTable.Point>, expected: ProjectTable ->
                // 選択した複数セルの画像を削除する
                viewModel.projectController.editTable(OperationError.REMOVE, cleanup = true) {
                    removeSelectedImages(points, expected)
                }
            },
            onResetTable = { expected ->
                // 期待した表を空表に戻し、不要になった管理ファイルを回収する
                viewModel.projectController.editTable(OperationError.RESET, cleanup = true) {
                    resetTable(expected)
                }
            },
            onCellSettings = { x, y, settings, expected ->
                // 指定セルの画像設定を期待した表に適用する
                viewModel.projectController.editTable(OperationError.CELL_SETTINGS) {
                    updateCellSettings(x, y, settings, expected)
                }
            },
            onResetCellSettings = { points, defaults, expected ->
                // 選択した画像の設定を指定された既定値へ戻す
                viewModel.projectController.editTable(OperationError.CELL_SETTINGS) {
                    resetCellSettings(points, defaults, expected)
                }
            },
            onUpdateCellDefaults = { new, old, apply, expected ->
                // 新しい画像設定の既定値を保存し、指定時は既存画像にも適用する
                viewModel.projectController.editTable(OperationError.CELL_SETTINGS) {
                    updateCellDefaults(
                        newDefaults = new,
                        expectedDefaults = old,
                        applyToCells = apply,
                        expected = expected,
                    )
                }
            },
            onPatchCellSettings = { points, patch, expected ->
                // 選択した画像設定の指定項目だけを変更する
                viewModel.projectController.editTable(OperationError.CELL_SETTINGS) {
                    patchCellSettings(points, patch, expected)
                }
            },
            onEditGrid = { operation, index, expected ->
                // 期待した表を前提に行または列の挿入・削除を行う
                viewModel.projectController.editTable(OperationError.GRID_EDIT) {
                    editGrid(operation, index, expected)
                }
            },
            onMoveCells = { selected, target, expected ->
                // 選択セルを指定位置へ移動し、上書きされた画像の回収を試みる
                viewModel.projectController.editTable(OperationError.MOVE, cleanup = true) {
                    moveCells(selected, target, expected)
                }
            },
            onSwapImages = { selected, target, expected ->
                viewModel.projectController.editTable(OperationError.SWAP) {
                    swapImages(selected, target, expected)
                }
            },
            onMergeCells = { selected, expected ->
                // 選択範囲を結合セルにする
                viewModel.projectController.editTable(OperationError.MERGE, cleanup = true) {
                    mergeCells(selected, expected)
                }
            },
            onUnmergeCell = { x, y, expected ->
                // 指定セルを含む結合を解除する
                viewModel.projectController.editTable(OperationError.MERGE, cleanup = true) {
                    unmergeCell(x, y, expected)
                }
            },
            onLoadThumbnail = ::loadThumbnail,
        )
    }

    /** 保存タブの設定編集と描画・保存操作。 Activity の寿命の間だけ保持する。 */
    private val saveCallbacks by lazy {
        SaveScreenCallbacks(
            onOutputNameChange = viewModel.outputController::editOutputName,
            onOutputFolderChange = viewModel.outputController::editOutputFolder,
            onOutputSettingsChange = { viewModel.outputController.editOutputSettings(it) },
            onSave = ::requestSave,
            onPreview = { width, height ->
                viewModel.outputController.preview(width, height)
            },
            onCheckSource = { File(it).let { source -> source.isFile && source.canRead() } },
            onWorkSpaceBytes = ::availableWorkBytes,
            onDestinationSpaceBytes = ::availableDestinationBytes,
        )
    }

    /** 実行中の操作を中断するコールバック。 Activity の寿命の間だけ保持する。 */
    private val operationCallbacks by lazy {
        AppOperationCallbacks(
            onCancelSharedImage = {
                viewModel.activityState.update { it.copy(pendingSharedImage = null) }
            },
            onCancelSave = AndroidSaveJob::cancel,
            onCancelImport = AndroidImportJob::cancel,
        )
    }

    /** ピッカー結果を ViewModel に引き渡す。 */
    private fun pickedImage(uri: Uri?) {
        viewModel.imageImportController.receivePickedImage(uri)
    }

    /** Android の状態復元に必要な画面情報を保存する。 */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewModel.saveState(outState)
    }

    /** 表のロードまたは状態復元を開始し、初回 Intent と Compose 画面を接続する。 */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fullImageAccess = hasFullImageAccess()
        viewModel.loadOrRestore(savedInstanceState)
        if (savedInstanceState == null) {
            handleIntent(intent)
        }
        setContent {
            MainActivityContent(
                viewModel = viewModel,
                lifecycle = lifecycle,
                window = window,
                windowManager = windowManager,
                settingsCallbacks = settingsCallbacks,
                advancedCallbacks = advancedCallbacks,
                dialogCallbacks = dialogCallbacks,
                tableCallbacks = tableCallbacks,
                saveCallbacks = saveCallbacks,
                operationCallbacks = operationCallbacks,
                onLaunchPublishedImage = ::launchPublishedImage,
            )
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
        ) {
            viewModel.activityState.update {
                it.copy(openFailureHistory = true)
            }
        }
        viewModel.imageImportController.receiveSharedImage(intent)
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
        } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
            // Platform/lifecycle callbacks may fail during external activity launch.
            recordFailure(ex)
            viewModel.activityState.update {
                it.copy(activityError = failurePrefix + (ex.message ?: ex.toString()))
            }
        }
    }

    /** 設定画面から戻った場合を含め、現在の閲覧権限を反映する。 */
    override fun onResume() {
        super.onResume()
        fullImageAccess = hasFullImageAccess()
    }

    /** 画面が非表示になる前に、失敗した出力設定の保存を再試行する。 */
    override fun onPause() {
        viewModel.outputController.savePendingOutputSettings()
        super.onPause()
    }

    /** Activity 終了時、未完了の保存権限要求を回収する。 */
    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations && AndroidSaveJob.takePermissionRequest() != null) {
            uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
        super.onDestroy()
    }

    /** 現在の Activity から権限要求と Foreground Service 起動を行う。 */
    internal fun requestSave() {
        viewModel.outputController.requestSave(this, ::missingSavePermissions) { permissions ->
            savePermissions.launch(permissions)
        }
    }

    /**
     * 不足している実行時権限を列挙する
     */
    private fun missingSavePermissions() = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** 捕捉した操作エラーをログと例外計測に渡す。 */
    private fun recordFailure(failure: Throwable) {
        log.e(failure)
        runCatching { telemetry.e(failure) }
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
