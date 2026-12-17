package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.ponkotuapps.picTsumu.appAndroid.inAppBrowser.InAppBrowserActivity.Companion.openInAppBrowserActivity
import dev.ponkotuapps.picTsumu.appAndroid.util.openExternalBrowser
import dev.ponkotuapps.picTsumu.appAndroid.util.toUriOrNull
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.HasPicTsumuController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.koin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.lang.ref.WeakReference

/**
 * Android の画面操作とプロセス共通の編集状態を接続する。
 *
 * @param uiState Activity 再生成後も保持される編集・処理状態。
 * @param application 画像 URI の解決とキャッシュ領域に使う Application。
 * @param projectRoot 表と管理画像を保存するアプリ内ディレクトリ。
 * @param appPref レイアウトと画像取込みの設定。
 */
internal class MainViewModel(
    uiState: PicTsumuUiState,
    application: Application,
    projectRoot: File,
    appPref: AppPref,
) : ViewModel(), HasPicTsumuController {

    companion object {
        // 状態の保存と復元に使う
        private const val PICK_X = "pick_x"
        private const val PICK_Y = "pick_y"
        private const val PICKED_URIS = "picked_uris"
        private const val PICKED_X = "picked_x"
        private const val PICKED_Y = "picked_y"
        private const val IMPORT_ERROR = "import_error"
        private const val SHARED_URIS = "shared_uris"
        private const val DEFERRED_SHARE_ERROR = "deferred_share_error"
        private const val OPEN_FAILURE_HISTORY = "open_failure_history"
    }

    override val picTsumuController: PicTsumuController = PicTsumuController(
        uiState = uiState,
        preferences = appPref,
        dispatchers = dispatcherProvider,
        dialogContext = viewModelScope.coroutineContext,
        createTableController = { AndroidTableController(it, this, repository) },
        createSaveController = { AndroidSaveController(it, this, repository, application) },
        createSettingsController = {
            AndroidSettingsController(it, this, repository, application, projectRoot) {
                koin.get<FailureDatabase>()
            }
        },
        createAdvancedController = { AndroidAdvancedController(it, this, repository, application) },
        createDialogController = { AndroidDialogController(it, this, application) },
        createOperationController = { AndroidOperationController(it, this) },
        launchBrowser = { uriString ->
            val context = activity.value?.get()
            if (context != null) {
                uriString.toUriOrNull()?.let { uri ->
                    when {
                        uri.scheme == "file" -> uri.openInAppBrowserActivity(context)
                        else -> uri.openExternalBrowser(context)
                    }
                }
            }
        },
    ) {
        uiState.operationError = OperationError.DIALOG
    }
    val uiState: PicTsumuUiState get() = picTsumuController.uiState

    /** アプリ内の表・管理画像・サムネイルを読み書きする */
    private val repository = AndroidProjectRepository(projectRoot, appPref)

    /** 現在の Activity。再生成時に更新し、Activity の寿命を延ばさない。 */
    val activity = MutableStateFlow<WeakReference<MainActivity>?>(null)

    /** Android Activity 固有の状態 */
    internal val activityState = MutableStateFlow(MainActivityState())

    val imageImportController = AndroidImageImportController(
        uiState,
        repository,
        application,
        activityState,
        picTsumuController.dialogScope,
        picTsumuController.contentRegistry,
    )
    val advancedController get() = picTsumuController.advancedController as AndroidAdvancedController
    val outputController = AndroidOutputController(uiState, application, activityState)
    val projectController = AndroidProjectController(uiState, repository, application, projectRoot)

//    internal val presentation
//        get() = (picTsumuController.operationController as AndroidOperationController)
//            .presentation

    /** 同じ ViewModel の画面再生成で古い保留状態を再復元しない。 */
    private var savedStateRestored = false

    /** 保存に失敗した出力設定があれば最後に再試行する。 */
    override fun onCleared() {
        // ON_DESTROY の通知で Activity.onDestroy より先に参照が消える場合も保存要求を回収する。
        activity.value?.get()?.let(::onActivityDestroyed)
        activity.value = null
        picTsumuController.contentRegistry.cancelAll()
        picTsumuController.saveController.savePendingOutputSettings()
        super.onCleared()
    }

    /**
     * ActivityのonSaveStateから呼ばれる
     */
    fun saveState(outState: Bundle) {
        // activityState
        outState.putBoolean(OPEN_FAILURE_HISTORY, activityState.value.openFailureHistory)
        activityState.value.deferredShareError?.let { outState.putString(DEFERRED_SHARE_ERROR, it.name) }
        activityState.value.pendingSharedImages?.let { uris ->
            outState.putStringArrayList(SHARED_URIS, ArrayList(uris.map { it.toString() }))
        }

        // uiState
        outState.putString(IMPORT_ERROR, uiState.operationError?.name)
        // viewModel props
        imageImportController.pendingPlacement?.let { (x, y) ->
            outState.putInt(PICK_X, x)
            outState.putInt(PICK_Y, y)
        }
        imageImportController.pendingImport?.let { (uris, x, y) ->
            outState.putStringArrayList(PICKED_URIS, ArrayList(uris.map { it.toString() }))
            outState.putInt(PICKED_X, x)
            outState.putInt(PICKED_Y, y)
        }
    }

    /** 破棄された Activity が、後から登録された Activity を解除しないようにする。 */
    fun detachActivity(activity: MainActivity) {
        this.activity.update { reference ->
            if (reference?.get() === activity) null else reference
        }
    }

    /**
     * ActivityのonCreateから呼ばれる
     */
    fun loadOrRestore(activity: MainActivity, savedInstanceState: Bundle?) {
        this.activity.value = WeakReference(activity)
        if (savedInstanceState != null && !savedStateRestored) {
            if (uiState.operationError == null) {
                uiState.operationError = savedInstanceState.getString(IMPORT_ERROR)
                    ?.let { value -> OperationError.entries.firstOrNull { it.name == value } }
            }
            activityState.update { old ->
                old.copy(
                    deferredShareError = savedInstanceState.getString(DEFERRED_SHARE_ERROR)
                        ?.let { value -> OperationError.entries.firstOrNull { it.name == value } },
                    pendingSharedImages = savedInstanceState.getStringArrayList(SHARED_URIS)
                        ?.mapNotNull { it.toUriOrNull() }?.takeIf { it.isNotEmpty() },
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
                savedInstanceState.getStringArrayList(PICKED_URIS)?.mapNotNull { it.toUriOrNull() }
                    ?.takeIf { it.isNotEmpty() }?.let { uris ->
                        imageImportController.pendingImport = Triple(
                            uris,
                            savedInstanceState.getInt(PICKED_X),
                            savedInstanceState.getInt(PICKED_Y),
                        )
                    }
            }
        }
        savedStateRestored = true
        // ロードを試みる
        projectController.load()
        picTsumuController.settingsController.refreshPlatformSettings()
        if (savedInstanceState == null) handleIntent(activity.intent)
    }

    /** ActivityResultLauncher の結果を保存処理へ渡す。 */
    fun receiveSavePermissions(current: MainActivity) {
        (picTsumuController.saveController as AndroidSaveController).receiveSavePermissions(current)
    }

    /** ZIP ピッカーの結果を処理する。 */
    fun receiveArchivePickerResult(uri: Uri?) {
        advancedController.receiveArchivePickerResult(uri)
    }

    /** 失敗履歴の表示要求と画像共有 Intent を処理する。 */
    fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(AndroidSaveService.EXTRA_FAILURE_HISTORY, false)) {
            activityState.update { it.copy(openFailureHistory = true) }
        }
        imageImportController.receiveSharedImage(intent)
    }

    /** 最終終了時は保存権限要求を回収し、古い Activity の参照を解除する。 */
    fun onActivityDestroyed(current: MainActivity) {
        if (activity.value?.get() === current && current.isFinishing && !current.isChangingConfigurations &&
            AndroidSaveJob.takePermissionRequest() != null
        ) {
            uiState.clearBusyReason(BusyReason.SAVE_PERMISSION)
        }
        detachActivity(current)
    }
}
