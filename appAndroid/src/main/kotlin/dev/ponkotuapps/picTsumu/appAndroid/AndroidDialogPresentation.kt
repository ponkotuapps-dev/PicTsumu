package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.operation_cancelled
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_succeeded
import dev.ponkotuapps.picTsumu.common.ui.AppDialogState
import dev.ponkotuapps.picTsumu.common.ui.ArchiveUiState
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedImagePresentation
import dev.ponkotuapps.picTsumu.common.ui.UiText
import dev.ponkotuapps.picTsumu.common.ui.commonDialogError
import dev.ponkotuapps.picTsumu.common.ui.operationErrorText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Android のエラー優先順位と保存完了表示の StateFlow。Activity や Composition に依存しない。 */
internal class AndroidDialogPresentation(
    scope: CoroutineScope,
    editor: StateFlow<EditorSnapshot>,
    activity: StateFlow<MainActivityState>,
    archive: StateFlow<ArchiveUiState>,
    save: StateFlow<SaveState>,
    launch: (PublishedImage, Boolean, String) -> Unit,
) {
    val dialogState: StateFlow<AppDialogState> = combine(
        flow = editor,
        flow2 = activity,
        flow3 = archive,
        flow4 = save,
    ) { currentEditor, currentActivity, currentArchive, currentSave ->
        androidDialogState(
            editor = currentEditor,
            activity = currentActivity,
            archive = currentArchive,
            save = currentSave,
        )
    }.stateIn(
        scope,
        SharingStarted.Eagerly,
        androidDialogState(
            editor = editor.value,
            activity = activity.value,
            archive = archive.value,
            save = save.value,
        ),
    )

    val savedImagePresentation = save.map { androidSavedImagePresentation(it, launch) }
        .stateIn(scope, SharingStarted.Eagerly, androidSavedImagePresentation(save.value, launch))
}

private fun androidDialogState(
    editor: EditorSnapshot,
    activity: MainActivityState,
    archive: ArchiveUiState,
    save: SaveState,
) = AppDialogState(
    permissionDenied = activity.permissionDenied,
    errorMessage = editor.commonDialogError(archive) ?: activity.activityError?.let {
        UiText.Literal(it)
    } ?: when (save) {
        is SaveState.Failed -> UiText.Resource(
            Res.string.message_with_detail,
            listOf(UiText.Resource(Res.string.save_failed), save.message),
        )

        SaveState.Cancelled -> UiText.Resource(Res.string.operation_cancelled)
        else -> null
    } ?: editor.operationErrorText(showDetail = false),
    openFailureHistory = activity.openFailureHistory,
)

private fun androidSavedImagePresentation(
    state: SaveState,
    launch: (PublishedImage, Boolean, String) -> Unit,
): SavedImagePresentation {
    val output = (state as? SaveState.Succeeded)?.output ?: return SavedImagePresentation()
    return SavedImagePresentation(
        message = UiText.Resource(
            Res.string.save_succeeded,
            listOf("${output.relativePath.trimEnd('/')}/${output.displayName}"),
        ),
        actions = { AndroidSavedImageActions(output, launch) },
    )
}
