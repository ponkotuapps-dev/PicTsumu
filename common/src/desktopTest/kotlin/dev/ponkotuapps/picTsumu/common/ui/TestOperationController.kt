package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.model.OperationController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 試験では実際の進捗判定を利用し、中止操作だけを置き換える。 */
internal class TestOperationController(
    parent: PicTsumuController,
    override val interactionState: StateFlow<AppInteractionState> = MutableStateFlow(AppInteractionState()),
    override val imageImport: StateFlow<ImageImportProgress> = MutableStateFlow(ImageImportProgress()),
    private val cancelSave: () -> Unit = {},
    private val cancelImport: () -> Unit = {},
) : OperationController(parent) {
    override fun onCancelSave() = cancelSave()
    override fun onCancelImport() = cancelImport()
}
