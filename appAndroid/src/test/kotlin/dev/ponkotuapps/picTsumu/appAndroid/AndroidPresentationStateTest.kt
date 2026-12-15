@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.net.Uri
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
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
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.EditorSnapshot
import dev.ponkotuapps.picTsumu.common.ui.ImageImportProgress
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import dev.ponkotuapps.picTsumu.common.ui.UiText
import dev.ponkotuapps.picTsumu.common.ui.textId
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
internal class AndroidPresentationStateTest : FreeSpec({
    "Compositionなしで操作可否・保留画像・取込み進捗を更新する" {
        runTest {
            val editor = MutableStateFlow(
                EditorSnapshot(ProjectTable(0, 1, 1, emptyList(), emptyList())).copy(
                    loadStatus = LoadStatus.LOADING,
                    busyReason = BusyReason.LOADING,
                ),
            )
            val activity = MutableStateFlow(MainActivityState())
            val save = MutableStateFlow<SaveState>(SaveState.Idle)
            val imports = MutableStateFlow<ImageImportProgress?>(null)
            val presentation = AndroidPresentationState(backgroundScope, editor, activity, save, imports)

            presentation.loadStatus.value shouldBe LoadStatus.LOADING
            presentation.interactionState.value.canChooseImage shouldBe false
            presentation.imageImport.value shouldBe ImageImportProgress()

            editor.update { it.copy(loadStatus = LoadStatus.READY, busyReason = BusyReason.IDLE) }
            runCurrent()
            presentation.loadStatus.value shouldBe LoadStatus.READY
            presentation.interactionState.value shouldBe AppInteractionState()

            val uri = mockk<Uri>()
            activity.update {
                it.copy(
                    pendingSharedImages = listOf(uri),
                    pendingImport = Triple(listOf(uri), 1, 2),
                    deferredShareError = OperationError.SHARE_BUSY,
                )
            }
            runCurrent()
            presentation.interactionState.value.sharedImagePending shouldBe true
            presentation.interactionState.value.canChooseImage shouldBe false
            presentation.pendingSharedImages.value shouldBe listOf(uri)
            presentation.pendingImport.value shouldBe Triple(listOf(uri), 1, 2)
            presentation.deferredShareError.value shouldBe OperationError.SHARE_BUSY

            editor.update { it.copy(busyReason = BusyReason.PICKING_IMAGE) }
            runCurrent()
            presentation.interactionState.value.canChooseImage shouldBe false
            presentation.busyReason.value shouldBe BusyReason.PICKING_IMAGE

            val batchProgress = ImageImportProgress(
                copiedBytes = 123,
                generatingThumbnail = true,
                thumbnailProgress = 3L to 8L,
                cancelEnabled = true,
                completedImages = 1,
                totalImages = 3,
            )
            imports.value = batchProgress
            runCurrent()
            presentation.importing.value shouldBe true
            presentation.imageImport.value shouldBe batchProgress
            imports.update { it?.copy(cancelEnabled = false) }
            runCurrent()
            presentation.imageImport.value.cancelEnabled shouldBe false
            imports.value = null
            editor.update { it.copy(busyReason = BusyReason.IDLE) }
            activity.value = MainActivityState()
            runCurrent()
            presentation.importing.value shouldBe false
            presentation.imageImport.value shouldBe ImageImportProgress()

            save.value = SaveState.Running
            runCurrent()
            presentation.saving.value shouldBe true
        }
    }

    "通知の優先順位と保存完了文言をCompositionなしで更新する" {
        runTest {
            val editor = MutableStateFlow(EditorSnapshot(ProjectTable(0, 1, 1, emptyList(), emptyList())))
            val activity = MutableStateFlow(MainActivityState())
            val archive = MutableStateFlow(ArchiveUiState())
            val save = MutableStateFlow<SaveState>(SaveState.Idle)
            val presentation = AndroidDialogPresentation(
                backgroundScope,
                editor,
                activity,
                archive,
                save
            ) { _, _, _ -> }
            val dialog = presentation.dialogState
            dialog.value shouldBe AppDialogState()

            editor.update {
                it.copy(
                    operationError = OperationError.LOAD,
                    cleanupWarnings = listOf("old" to "cleanup"),
                    temporaryWorkError = "temp",
                )
            }
            archive.value = ArchiveUiState(error = "archive")
            activity.value = MainActivityState(
                permissionDenied = true,
                activityError = "activity",
                openFailureHistory = true,
            )
            save.value = SaveState.Failed("save")
            runCurrent()
            dialog.value shouldBe AppDialogState(
                permissionDenied = true,
                errorMessage = UiText.Resource(Res.string.cleanup_failed, listOf("old", "cleanup")),
                openFailureHistory = true,
            )

            editor.update { it.copy(cleanupWarnings = emptyList()) }
            runCurrent()
            dialog.value.errorMessage shouldBe UiText.Resource(Res.string.temporary_work_failed, listOf("temp"))
            editor.update { it.copy(temporaryWorkError = null) }
            runCurrent()
            dialog.value.errorMessage shouldBe UiText.Resource(
                Res.string.message_with_detail,
                listOf(UiText.Resource(Res.string.archive_failed), "archive"),
            )
            archive.value = ArchiveUiState()
            runCurrent()
            dialog.value.errorMessage shouldBe UiText.Literal("activity")
            activity.value = MainActivityState()
            runCurrent()
            dialog.value.errorMessage shouldBe UiText.Resource(
                Res.string.message_with_detail,
                listOf(UiText.Resource(Res.string.save_failed), "save"),
            )
            save.value = SaveState.Cancelled
            runCurrent()
            dialog.value.errorMessage shouldBe UiText.Resource(Res.string.operation_cancelled)
            save.value = SaveState.Idle
            runCurrent()
            dialog.value.errorMessage shouldBe UiText.Resource(OperationError.LOAD.textId)

            save.value = SaveState.Succeeded(SavedOutput("content://saved/image", "image.png", "Downloads/"))
            editor.update { it.copy(operationError = null) }
            runCurrent()
            dialog.value shouldBe AppDialogState()
            presentation.savedImagePresentation.value.message shouldBe UiText.Resource(
                Res.string.save_succeeded,
                listOf("Downloads/image.png"),
            )
            save.value = SaveState.Idle
            runCurrent()
            presentation.savedImagePresentation.value.message shouldBe null
        }
    }
})
