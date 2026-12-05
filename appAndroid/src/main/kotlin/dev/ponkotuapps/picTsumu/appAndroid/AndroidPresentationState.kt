package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** AndroidOperationController が所有する派生状態。Activity や Composition には依存しない。 */
internal class AndroidPresentationState(
    scope: CoroutineScope,
    editor: StateFlow<EditorSnapshot>,
    activity: StateFlow<MainActivityState>,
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
)

private fun androidImageImport(
    progress: AndroidImportJob.Progress?,
) = ImageImportProgress(
    copiedBytes = progress?.bytes,
    generatingThumbnail = progress?.generatingThumbnail == true,
    thumbnailProgress = progress?.thumbnailProgress,
    cancelEnabled = progress != null && !progress.cancelling,
)
