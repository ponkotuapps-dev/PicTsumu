package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import dev.ponkotuapps.picTsumu.common.model.DialogController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

/** UI テストの可変 Compose 状態を本番と同じ StateFlow API に接続する。 */
internal class TestDialogController(
    parent: PicTsumuController,
    dialog: State<AppDialogState>,
    savedImage: State<SavedImagePresentation>,
    private val dismissSavedImage: () -> Unit,
) : DialogController(parent) {
    override val dialogState = snapshotFlow { dialog.value }
        .stateIn(parent.dialogScope, SharingStarted.Eagerly, dialog.value)
    override val savedImagePresentation = snapshotFlow { savedImage.value }
        .stateIn(parent.dialogScope, SharingStarted.Eagerly, savedImage.value)

    override fun onDismissSavedImage() = dismissSavedImage()
}
