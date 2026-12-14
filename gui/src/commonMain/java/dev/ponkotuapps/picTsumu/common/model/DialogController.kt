package dev.ponkotuapps.picTsumu.common.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.ponkotuapps.picTsumu.common.ui.AppDialogState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedImagePresentation
import dev.ponkotuapps.picTsumu.common.ui.dialog.ErrorDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavePermissionDeniedDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.SavedImageDialog
import dev.ponkotuapps.picTsumu.common.ui.resolve
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** アプリ全体の通知・ダイアログの表示状態と操作を管理する。 */
abstract class DialogController(
    final override val picTsumuController: PicTsumuController,
) : HasPicTsumuController {
    protected val uiState get() = picTsumuController.uiState
    abstract val dialogState: StateFlow<AppDialogState>
    abstract val savedImagePresentation: StateFlow<SavedImagePresentation>

    /** ウィンドウの処理中表示がないときに、状態に応じてダイアログを表示する。 */
    @Composable
    fun ComposeDialogs() {
        val dialog by dialogState.collectAsState()
        val savedImage by savedImagePresentation.collectAsState()
        val settingsController = picTsumuController.settingsController
        val showingFailureHistory by settingsController.showingFailureHistory.collectAsState()
        val save by uiState.saveState.collectAsState()
        SavedImageDialog(
            message = savedImage.message?.resolve(),
            hasError = dialog.errorMessage != null,
            actionMessage = savedImage.actionMessage,
            onDismiss = ::onDismissSavedImage,
            actions = savedImage.actions,
        )
        SavePermissionDeniedDialog(
            visible = dialog.permissionDenied,
            onDismiss = ::onDismissPermission,
            onOpenSettings = ::onOpenAppSettings,
        )
        ErrorDialog(
            message = dialog.errorMessage?.resolve(),
            showingFailureHistory = showingFailureHistory,
            onDismiss = ::onDismissError,
            isSaveError = save is SaveState.Failed,
            onOpenFailureHistory = ::onOpenFailureHistory,
        )
    }

    /** 保存権限があるプラットフォームだけで実装する。 */
    open fun onDismissPermission() = Unit

    open fun onOpenAppSettings() = Unit

    /** 保存結果の表示方法は OS ごとに異なる。 */
    open fun onDismissSaveMessage() = Unit

    abstract fun onDismissSavedImage()

    /** 保存失敗の通知から履歴へ移動する。 */
    fun onSaveMessageAction() {
        picTsumuController.settingsController.onFailureHistory()
    }

    /** 通知など外部の導線から来た失敗履歴要求を消費する。 */
    fun onRequestedFailureHistory() {
        onSaveMessageAction()
        onFailureHistoryOpened()
    }

    /** エラーダイアログを閉じて失敗履歴を開く。 */
    fun onOpenFailureHistory() {
        onDismissError()
        onSaveMessageAction()
    }

    /** 表示中のエラーだけを、表示時の優先順位に従って消去する。 */
    open fun onDismissError() {
        if (dismissPrimaryPlatformError()) return
        when {
            uiState.cleanupWarning != null -> uiState.dismissCleanupWarning()
            uiState.temporaryWorkError != null -> uiState.temporaryWorkError = null
            uiState.archive.value.error != null -> uiState.archive.update { it.copy(error = null) }
            dismissPlatformError() -> Unit
            else -> uiState.operationError = null
        }
    }

    protected open fun onFailureHistoryOpened() = Unit
    protected open fun dismissPrimaryPlatformError(): Boolean = false
    protected open fun dismissPlatformError(): Boolean = false
}
