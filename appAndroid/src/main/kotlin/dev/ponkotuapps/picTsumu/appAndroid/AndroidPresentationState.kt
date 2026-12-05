package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_failed
import dev.ponkotuapps.picTsumu.common.resources.cleanup_failed
import dev.ponkotuapps.picTsumu.common.resources.message_with_detail
import dev.ponkotuapps.picTsumu.common.resources.operation_cancelled
import dev.ponkotuapps.picTsumu.common.resources.save_failed
import dev.ponkotuapps.picTsumu.common.resources.save_succeeded
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_failed
import dev.ponkotuapps.picTsumu.common.ui.AppDialogState
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.ArchiveUiState
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedImagePresentation
import dev.ponkotuapps.picTsumu.common.ui.UiText
import dev.ponkotuapps.picTsumu.common.ui.progress.isWindowProgressActive
import dev.ponkotuapps.picTsumu.common.ui.textId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** State projections are owned by one ViewModel; none require an Activity or Composition. */
internal class AndroidPresentationState(
    scope: CoroutineScope,
    editor: StateFlow<EditorSnapshot>,
    activity: StateFlow<MainActivityState>,
    archive: StateFlow<ArchiveUiState>,
    save: StateFlow<SaveState>,
    imports: StateFlow<AndroidImportJob.Progress?>,
) {
    val loadStatus = editor.project(scope) { it.loadStatus }
    val busyReason = editor.project(scope) { it.busyReason }
    val saving = save.project(scope) { it is SaveState.Running }
    val importing = imports.project(scope) { it != null }
    val pendingSharedImage = activity.project(scope) { it.pendingSharedImage }
    val pendingPickedImage = activity.project(scope) { it.pendingPickedImage }
    val deferredShareError = activity.project(scope) { it.deferredShareError }

    val imageImport = imports.project(scope, ::androidImageImport)
    val savedImagePresentation = save.project(scope, ::androidSavedImagePresentation)

    val interactionState: StateFlow<AppInteractionState> = combine(
        flow = editor,
        flow2 = activity,
    ) { currentEditor, currentActivity ->
        androidInteractionState(
            editor = currentEditor,
            activity = currentActivity,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = androidInteractionState(
            editor = editor.value,
            activity = activity.value,
        ),
    )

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

    val windowProgressActive: StateFlow<Boolean> = combine(
        flow = editor,
        flow2 = save,
        flow3 = imports,
    ) { currentEditor, currentSave, currentImport ->
        isWindowProgressActive(
            saving = currentSave is SaveState.Running,
            importCopiedBytes = currentImport?.bytes,
            busyReason = currentEditor.busyReason,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = isWindowProgressActive(
            saving = save.value is SaveState.Running,
            importCopiedBytes = imports.value?.bytes,
            busyReason = editor.value.busyReason,
        ),
    )
}

private fun <T, R> StateFlow<T>.project(
    scope: CoroutineScope,
    transform: (T) -> R,
): StateFlow<R> = map { transform(it) }.stateIn(
    scope = scope,
    started = SharingStarted.Eagerly,
    initialValue = transform(value),
)

private fun androidInteractionState(
    editor: EditorSnapshot,
    activity: MainActivityState,
) = AppInteractionState(
    canChooseImage = editor.loadStatus == LoadStatus.READY && !editor.isBusy,
    sharedImagePending = activity.pendingSharedImage != null,
    canEditOutputName = true,
    previewEnabled = true,
)

private fun androidImageImport(
    progress: AndroidImportJob.Progress?,
) = ImageImportProgress(
    copiedBytes = progress?.bytes,
    generatingThumbnail = progress?.generatingThumbnail == true,
    thumbnailProgress = progress?.thumbnailProgress,
    cancelEnabled = progress != null && !progress.cancelling,
)

private fun androidDialogState(
    editor: EditorSnapshot,
    activity: MainActivityState,
    archive: ArchiveUiState,
    save: SaveState,
) = AppDialogState(
    permissionDenied = activity.permissionDenied,
    errorMessage = editor.cleanupWarnings.firstOrNull()?.let {
        UiText.Resource(Res.string.cleanup_failed, listOf(it.first, it.second))
    } ?: editor.temporaryWorkError?.let {
        UiText.Resource(Res.string.temporary_work_failed, listOf(it))
    } ?: archive.error?.let {
        UiText.Resource(
            Res.string.message_with_detail,
            listOf(UiText.Resource(Res.string.archive_failed), it),
        )
    } ?: activity.activityError?.let {
        UiText.Literal(it)
    } ?: when (save) {
        is SaveState.Failed -> UiText.Resource(
            Res.string.message_with_detail,
            listOf(UiText.Resource(Res.string.save_failed), save.message),
        )

        SaveState.Cancelled -> UiText.Resource(Res.string.operation_cancelled)
        else -> null
    } ?: editor.operationError?.let { UiText.Resource(it.textId) },
    openFailureHistory = activity.openFailureHistory,
)

private fun androidSavedImagePresentation(
    state: SaveState,
): SavedImagePresentation {
    val output = (state as? SaveState.Succeeded)?.output ?: return SavedImagePresentation()
    return SavedImagePresentation(
        message = UiText.Resource(
            Res.string.save_succeeded,
            listOf("${output.relativePath.trimEnd('/')}/${output.displayName}"),
        ),
        actions = { AndroidSavedImageActions(output) },
    )
}
