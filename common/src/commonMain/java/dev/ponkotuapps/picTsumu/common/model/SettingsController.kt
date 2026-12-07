package dev.ponkotuapps.picTsumu.common.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.preview_pixel_limit_invalid
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_clear
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_confirm
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.LocalDialogEditingEnabled
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.dialog.editNumber
import dev.ponkotuapps.picTsumu.common.ui.dialog.showFailureHistory
import dev.ponkotuapps.picTsumu.common.ui.dialog.showOssInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

/** 設定タブの共通操作と OS 固有の設定・回収処理を接続する。 */
abstract class SettingsController(
    final override val picTsumuController: PicTsumuController,
    failureDatabase: () -> FailureDatabase,
) : HasPicTsumuController {
    protected val uiState get() = picTsumuController.uiState
    private val database by lazy(failureDatabase)
    private val mutableShowingFailureHistory = MutableStateFlow(false)
    val showingFailureHistory = mutableShowingFailureHistory.asStateFlow()

    /** プラットフォーム固有の外観設定。該当項目のない OS では表示しない。 */
    @Composable
    open fun AppearanceSettings(enabled: Boolean) = Unit

    /** 権限などのプラットフォーム固有のメンテナンス項目。呼出し元の PreferencePanel 内に設定行を配置する。 */
    @Composable
    open fun PlatformSettings(enabled: Boolean) = Unit

    /** OS の設定画面からの復帰時に必要な状態を更新する。 */
    open fun refreshPlatformSettings() = Unit

    /** OSS 情報の表示は親のダイアログレジストリで管理する。 */
    fun onShowOssInfo() {
        picTsumuController.dialogScope.launch {
            picTsumuController.contentRegistry.showOssInfo(::loadOssInfo)
        }
    }

    /** プレビュー画素数上限はダイアログで検証してから確定する。 */
    fun onEditPreviewPixelLimit() {
        if (uiState.isNotLoaded || uiState.isBusy) return
        picTsumuController.dialogScope.launch {
            val item = picTsumuController.preferences.previewMaxPixels
            val value = picTsumuController.contentRegistry.editNumber(
                input = item.value.toString(),
                title = getString(item.titleId),
                description = item.descId?.let { getString(it) }.orEmpty(),
                enabled = { LocalDialogEditingEnabled.current && !uiState.snapshot.collectAsState().value.isBusy },
                errorText = getString(Res.string.preview_pixel_limit_invalid, MAX_PREVIEW_PIXELS.toString()),
                parse = { it.toLongOrNull()?.takeIf { n -> n in 1L..MAX_PREVIEW_PIXELS } },
            )
            if (value != null && uiState.isLoaded && !uiState.isBusy) item.set(value)
        }
    }

    /** 回収は利用者の確認を待ってから開始する。 */
    fun onConfirmClearTemporaryWork() {
        if (uiState.isNotLoaded || uiState.isBusy || (uiState.temporaryWorkBytes ?: 0L) <= 0L) return
        picTsumuController.dialogScope.launch {
            val confirmed = picTsumuController.contentRegistry.dialogConfirm(
                Res.string.temporary_work_confirm,
                confirmId = Res.string.temporary_work_clear,
                confirmEnabled = {
                    LocalDialogEditingEnabled.current && !uiState.snapshot.collectAsState().value.isBusy
                },
            )
            if (confirmed) inspectTemporaryWork(clear = true)
        }
    }

    /** 失敗履歴への複数の導線から同じダイアログを開く。多重表示はしない。 */
    open fun onFailureHistory() {
        if (!mutableShowingFailureHistory.compareAndSet(false, true)) return
        picTsumuController.dialogScope.launch {
            picTsumuController.contentRegistry.showFailureHistory(database)
        }.invokeOnCompletion { mutableShowingFailureHistory.value = false }
    }

    /** 測定・回収の排他予約、IO 実行、結果反映、例外計測を共有する。 */
    open fun inspectTemporaryWork(clear: Boolean) {
        if (uiState.isNotLoaded || !canInspectTemporaryWork()) return
        uiState.enqueueBusy(QueueItemType.CLEANUP, BusyReason.TEMPORARY_WORK) {
            var deferred = false
            try {
                uiState.temporaryWorkBytes = withContext(picTsumuController.dispatchers.io) {
                    inspectWork(clear) { deferred = true }
                }
                if (deferred) onTemporaryWorkDeferred()
            } catch (failure: Throwable) {
                reportFailure(failure)
                onTemporaryWorkFailure(failure, deferred)
            } finally {
                reportCleanupWarnings()
            }
        }
    }

    /** OSS 情報のソースを読み込む。 */
    protected abstract suspend fun loadOssInfo(): List<String>

    /** OS 固有の処理中状態も確認する。 */
    protected open fun canInspectTemporaryWork(): Boolean = true

    /** 実際の回収・測定を同じ OS 固有の排他境界内で実行する。 */
    protected abstract fun inspectWork(clear: Boolean, onDeferred: () -> Unit): Long

    /** 別プロセスとの排他が取れないため回収を延期した場合の通知。 */
    protected open fun onTemporaryWorkDeferred() = Unit

    /** エラーの詳細を画面へ伝える。 */
    protected open fun onTemporaryWorkFailure(failure: Throwable, deferred: Boolean) {
        uiState.temporaryWorkError = failure.message ?: failure.toString()
    }

    /** リポジトリが保持している回収警告を反映する。 */
    protected open fun reportCleanupWarnings() = Unit
}
