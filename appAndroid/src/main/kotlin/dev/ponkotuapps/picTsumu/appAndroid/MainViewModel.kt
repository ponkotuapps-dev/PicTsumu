package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.ponkotuapps.picTsumu.appAndroid.util.toUriOrNull
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.createDialogScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Android の画面操作とプロセス共通の編集状態を接続する。
 *
 * @property uiState Activity 再生成後も保持される編集・処理状態。
 * @param application 画像 URI の解決とキャッシュ領域に使う Application。
 * @param projectRoot 表と管理画像を保存するアプリ内ディレクトリ。
 * @param appPref レイアウトと画像取込みの設定。
 */
internal class MainViewModel(
    val uiState: PicTsumuUiState,
    application: Application,
    projectRoot: File,
    appPref: AppPref,
) : ViewModel() {

    companion object {
        // 状態の保存と復元に使う
        private const val PICK_X = "pick_x"
        private const val PICK_Y = "pick_y"
        private const val PICKED_URI = "picked_uri"
        private const val PICKED_X = "picked_x"
        private const val PICKED_Y = "picked_y"
        private const val IMPORT_ERROR = "import_error"
        private const val SHARED_IMAGE = "shared_image"
        private const val DEFERRED_SHARE_ERROR = "deferred_share_error"
        private const val OPEN_FAILURE_HISTORY = "open_failure_history"
    }

    val contentRegistry = dev.ponkotuapps.picTsumu.common.ui.ContentRegistry()
    val dialogScope = createDialogScope(viewModelScope.coroutineContext) {
        uiState.operationError = OperationError.DIALOG
    }

    /** アプリ内の表・管理画像・サムネイルを読み書きする */
    private val repository = AndroidProjectRepository(projectRoot, appPref)

    /** Android Activity 固有の状態 */
    internal val activityState = MutableStateFlow(MainActivityState())

    val imageImportController = AndroidImageImportController(uiState, repository, application, activityState)
    val archiveController = AndroidArchiveController(uiState, repository, application, appPref, activityState)
    val outputController = AndroidOutputController(uiState, repository, application, appPref, activityState)
    val projectController = AndroidProjectController(uiState, repository, application, projectRoot)

    internal val presentation = AndroidPresentationState(
        scope = viewModelScope,
        editor = uiState.snapshot,
        activity = activityState,
        archive = uiState.archive,
        save = uiState.saveState,
        imports = AndroidImportJob.state,
    )

    val loadStatus = presentation.loadStatus
    val busyReason = presentation.busyReason
    val saving = presentation.saving
    val importing = presentation.importing
    val pendingSharedImage = presentation.pendingSharedImage
    val pendingPickedImageState = presentation.pendingPickedImage
    val deferredShareError = presentation.deferredShareError
    val imageImport = presentation.imageImport
    val windowProgressActive = presentation.windowProgressActive
    val permissionRequest = AndroidSaveJob.permissionRequest
    val importFailed = AndroidImportJob.failure

    /** 同じ ViewModel の画面再生成で古い保留状態を再復元しない。 */
    private var savedStateRestored = false

    /** 保存に失敗した出力設定があれば最後に再試行する。 */
    override fun onCleared() {
        contentRegistry.cancelAll()
        outputController.savePendingOutputSettings()
        super.onCleared()
    }

    /**
     * ActivityのonSaveStateから呼ばれる
     */
    fun saveState(outState: Bundle) {
        // activityState
        outState.putBoolean(OPEN_FAILURE_HISTORY, activityState.value.openFailureHistory)
        activityState.value.deferredShareError?.let { outState.putString(DEFERRED_SHARE_ERROR, it.name) }
        activityState.value.pendingSharedImage?.let { outState.putString(SHARED_IMAGE, it.toString()) }

        // uiState
        outState.putString(IMPORT_ERROR, uiState.operationError?.name)
        // viewModel props
        imageImportController.pendingPlacement?.let { (x, y) ->
            outState.putInt(PICK_X, x)
            outState.putInt(PICK_Y, y)
        }
        imageImportController.pendingPickedImage?.let { (uri, x, y) ->
            outState.putString(PICKED_URI, uri.toString())
            outState.putInt(PICKED_X, x)
            outState.putInt(PICKED_Y, y)
        }
    }

    /**
     * ActivityのonCreateから呼ばれる
     */
    fun loadOrRestore(savedInstanceState: Bundle?) {
        if (savedInstanceState != null && !savedStateRestored) {
            if (uiState.operationError == null) {
                uiState.operationError = savedInstanceState.getString(IMPORT_ERROR)
                    ?.let { value -> OperationError.entries.firstOrNull { it.name == value } }
            }
            activityState.update { old ->
                old.copy(
                    deferredShareError = savedInstanceState.getString(DEFERRED_SHARE_ERROR)
                        ?.let { value -> OperationError.entries.firstOrNull { it.name == value } },
                    pendingSharedImage = savedInstanceState.getString(SHARED_IMAGE)?.toUriOrNull(),
                    openFailureHistory = savedInstanceState.getBoolean(
                        OPEN_FAILURE_HISTORY,
                        old.openFailureHistory,
                    ),
                )
            }
            if (savedInstanceState.containsKey(PICK_X) && savedInstanceState.containsKey(PICK_Y)) {
                imageImportController.pendingPlacement =
                    savedInstanceState.getInt(PICK_X) to savedInstanceState.getInt(PICK_Y)
            }
            if (savedInstanceState.containsKey(PICKED_X) && savedInstanceState.containsKey(PICKED_Y)) {
                savedInstanceState.getString(PICKED_URI)?.toUriOrNull()?.let { uri ->
                    imageImportController.pendingPickedImage = Triple(
                        uri, savedInstanceState.getInt(PICKED_X),
                        savedInstanceState.getInt(PICKED_Y)
                    )
                }
            }
        }
        savedStateRestored = true
        // ロードを試みる
        projectController.load()
    }
}
