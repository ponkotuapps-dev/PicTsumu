package dev.ponkotuapps.picTsumu.appAndroid

import androidx.lifecycle.viewModelScope
import dev.ponkotuapps.picTsumu.common.model.OperationController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import kotlinx.coroutines.flow.update

/** Android のプロセス共有ジョブと保留画像の操作を接続する。 */
internal class AndroidOperationController(
    parent: PicTsumuController,
    private val viewModel: MainViewModel,
) : OperationController(parent) {
    val presentation by lazy {
        AndroidPresentationState(
            scope = viewModel.viewModelScope,
            editor = uiState.snapshot,
            activity = viewModel.activityState,
            save = uiState.saveState,
            imports = AndroidImportJob.state,
        )
    }
    override val interactionState get() = presentation.interactionState
    override val imageImport get() = presentation.imageImport

    override fun onCancelSharedImage() {
        viewModel.activityState.update { it.copy(pendingSharedImages = null) }
    }

    override fun onCancelSave() {
        AndroidSaveJob.cancel()
    }

    override fun onCancelImport() {
        AndroidImportJob.cancel()
    }
}
