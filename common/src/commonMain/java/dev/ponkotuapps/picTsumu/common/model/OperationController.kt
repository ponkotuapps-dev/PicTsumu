package dev.ponkotuapps.picTsumu.common.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.progress.ArchiveProgressOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.ImageImportOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.SaveProgressOverlay
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import dev.ponkotuapps.picTsumu.common.ui.progress.windowProgressKind
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** タブをまたぐ処理の進捗・操作可否と中止操作を管理する。 */
abstract class OperationController(
    final override val picTsumuController: PicTsumuController,
) : HasPicTsumuController {
    protected val uiState get() = picTsumuController.uiState

    abstract val interactionState: StateFlow<AppInteractionState>
    abstract val imageImport: StateFlow<ImageImportProgress>

    /** 進捗の種類と優先順位は全画面・全プラットフォームで共有する。 */
    internal val progressKind: StateFlow<WindowProgressKind?> by lazy {
        combine(uiState.snapshot, uiState.saveState, imageImport) { editor, save, currentImport ->
            windowProgressKind(save is SaveState.Running, currentImport.copiedBytes, editor.busyReason)
        }.stateIn(
            picTsumuController.dialogScope,
            SharingStarted.Eagerly,
            windowProgressKind(
                uiState.saveState.value is SaveState.Running,
                imageImport.value.copiedBytes,
                uiState.snapshot.value.busyReason,
            ),
        )
    }

    /** Android の戻る操作なども共通の進捗判定に従う。 */
    val windowProgressActive: StateFlow<Boolean> by lazy {
        progressKind.map { it != null }.stateIn(
            picTsumuController.dialogScope,
            SharingStarted.Eagerly,
            progressKind.value != null,
        )
    }

    /** 受付直後から最優先の進捗レイヤーを表示する。 */
    @Composable
    internal fun ComposeProgressOverlays(kind: WindowProgressKind?) {
        val save by uiState.saveState.collectAsState()
        val saveProgress by uiState.saveProgress.collectAsState()
        val importing by imageImport.collectAsState()
        val saving = save is SaveState.Running
        SaveProgressOverlay(
            visible = kind == WindowProgressKind.SAVE,
            progress = if (saving) saveProgress.row to saveProgress.total else null,
            processLog = saveProgress.log,
            onCancel = ::onCancelSave,
            showCancel = saving,
            cancelEnabled = saving,
        )
        ImageImportOverlay(
            visible = kind == WindowProgressKind.IMAGE_IMPORT,
            bytes = importing.copiedBytes,
            onCancel = ::onCancelImport,
            generatingThumbnail = importing.generatingThumbnail,
            thumbnailProgress = importing.thumbnailProgress,
            cancelEnabled = importing.cancelEnabled,
        )
        ArchiveProgressOverlay(kind = kind)
    }

    /** Android の共有画像の配置待ちを取り消す。 */
    open fun onCancelSharedImage() = Unit

    abstract fun onCancelSave()
    abstract fun onCancelImport()
}
