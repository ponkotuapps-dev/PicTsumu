package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.OperationController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Desktop のレンダラー・画像取込みの進捗と中止を接続する。 */
internal class DesktopOperationController(
    parent: PicTsumuController,
    scope: CoroutineScope,
) : OperationController(parent) {
    private val tableController get() = picTsumuController.tableController as DesktopTableController
    private val saveController get() = picTsumuController.saveController as DesktopSaveController

    override val interactionState: StateFlow<AppInteractionState> by lazy {
        combine(uiState.snapshot, tableController.pendingDropFlow, ::desktopInteractionState)
            .stateIn(
                scope,
                SharingStarted.Eagerly,
                desktopInteractionState(uiState.snapshot.value, tableController.pendingDrop),
            )
    }

    override val imageImport get() = tableController.imageImport

    override fun onCancelSave() {
        saveController.cancel()
    }

    override fun onCancelImport() {
        tableController.cancel()
    }
}

private fun desktopInteractionState(editor: EditorSnapshot, pendingDrop: PendingDesktopDrop?) =
    AppInteractionState(
        canChooseImage = editor.loadStatus == LoadStatus.READY && !editor.isBusy && pendingDrop == null,
        sharedImagePending = false,
    )
