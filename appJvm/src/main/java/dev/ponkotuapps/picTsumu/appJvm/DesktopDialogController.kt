package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.DialogController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.ui.AppDialogState
import dev.ponkotuapps.picTsumu.common.ui.ArchiveUiState
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.SavedImagePresentation
import dev.ponkotuapps.picTsumu.common.ui.UiText
import dev.ponkotuapps.picTsumu.common.ui.commonDialogError
import dev.ponkotuapps.picTsumu.common.ui.operationErrorText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Desktop の保存通知とエラー表示を共通ダイアログへ接続する。 */
internal class DesktopDialogController(
    parent: PicTsumuController,
    private val errorFlow: StateFlow<String?>,
    scope: CoroutineScope,
    private val clearError: () -> Unit,
) : DialogController(parent) {
    private val saveController get() = picTsumuController.saveController as DesktopSaveController

    override val dialogState: StateFlow<AppDialogState> by lazy {
        combine(
            flow = errorFlow,
            flow2 = saveController.saveMessageFlow,
            flow3 = uiState.snapshot,
            flow4 = uiState.archive,
            transform = ::presentation,
        ).stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = presentation(
                error = errorFlow.value,
                message = saveController.saveMessage,
                editor = uiState.snapshot.value,
                archive = uiState.archive.value,
            ),
        )
    }

    override val savedImagePresentation: StateFlow<SavedImagePresentation>
        get() = saveController.savedImagePresentation

    override fun onDismissSaveMessage() {
        saveController.dismissSaveMessage()
    }

    override fun onDismissSavedImage() {
        saveController.dismissSavedImage()
    }

    override fun dismissPrimaryPlatformError(): Boolean {
        if (errorFlow.value == null) return false
        clearError()
        return true
    }

    private fun presentation(
        error: String?,
        message: String?,
        editor: EditorSnapshot,
        archive: ArchiveUiState,
    ) = AppDialogState(
        errorMessage = error?.let { UiText.Literal(it) } ?: editor.commonDialogError(archive)
            ?: editor.operationErrorText(showDetail = true),
        saveMessage = message,
    )
}
