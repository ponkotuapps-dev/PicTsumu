@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.ui.AppInteractionState
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.LoadStatus
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.SavedOutput
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.nio.file.Path

@OptIn(ExperimentalCoroutinesApi::class)
internal class DesktopPresentationStateTest : FreeSpec({
    "Controller の派生 StateFlow は Composition なしでも最新状態を保持する" {
        runTest {
            val dispatchers = RendererTestDispatcherProvider(testScheduler)
            val pref = AppPref(PrefStoreMock())
            val root = Path.of("unused-state-test")
            val controller = DesktopController(
                root,
                root.resolve("unused-cli"),
                preferences = pref,
                dispatchers = dispatchers,
            )
            val editor = controller.uiState
            try {
                val tableController = controller.picTsumuController.tableController
                (tableController.picTsumuController === controller.picTsumuController) shouldBe true
                val saveCallbacks = controller.picTsumuController.saveController
                (controller.picTsumuController.tableController === tableController) shouldBe true
                (controller.picTsumuController.saveController === saveCallbacks) shouldBe true
                var queueRan = false
                editor.enqueue(QueueItemType.OTHER) { queueRan = true }
                runCurrent()
                queueRan shouldBe true

                val load = controller.loadStatus
                val interaction = controller.picTsumuController.interactionState
                val dialog = controller.picTsumuController.dialogController.dialogState
                val folder = controller.picTsumuController.saveController.outputFolder
                val savedImage = controller.picTsumuController.dialogController.savedImagePresentation
                val emptyActions = savedImage.value.actions
                controller.editorSnapshot shouldBe editor.snapshot
                load.value shouldBe LoadStatus.LOADING
                interaction.value shouldBe AppInteractionState(
                    canChooseImage = false,
                    sharedImagePending = false,
                )

                editor.failLoading()
                runCurrent()
                load.value shouldBe LoadStatus.FAILED
                interaction.value.canChooseImage shouldBe false

                editor.completeLoading(editor.table)
                runCurrent()
                load.value shouldBe LoadStatus.READY
                interaction.value shouldBe AppInteractionState(
                    canChooseImage = true,
                    sharedImagePending = false,
                )

                editor.updateBusyReason(BusyReason.PICKING_IMAGE)
                runCurrent()
                interaction.value.canChooseImage shouldBe false
                editor.clearBusyReason(BusyReason.PICKING_IMAGE)
                runCurrent()
                interaction.value.canChooseImage shouldBe true

                // Six files open the column-count dialog without touching the filesystem.
                controller.desktopTableController.requestDrop(List(6) { root.resolve("image-$it.png") }, 0, 0)
                runCurrent()
                interaction.value.canChooseImage shouldBe false
                controller.desktopTableController.dismissDrop()
                runCurrent()
                interaction.value.canChooseImage shouldBe true

                val output = root.resolve("saved.png")
                editor.setSaveState(SaveState.Succeeded(SavedOutput(output.toUri().toString(), "saved.png", "")))
                runCurrent()
                (savedImage.value.actions != emptyActions) shouldBe true
                editor.setSaveState(SaveState.Idle)
                runCurrent()
                savedImage.value.actions shouldBe emptyActions

                controller.desktopTableController.rejectDrop(DropFailure.COPY_REQUIRED)
                runCurrent()
                (dialog.value.errorMessage != null) shouldBe true
                controller.picTsumuController.dialogController.onDismissError()
                runCurrent()
                dialog.value.errorMessage shouldBe null

                pref.desktopOutputFolder.set(root.toString())
                runCurrent()
                folder.value shouldBe root.toString()
            } finally {
                controller.closeAndJoin()
            }
            controller.closeAndJoin()
            controller.shutdownState.value shouldBe true
            controller.picTsumuController.dialogScope.coroutineContext[Job]?.isCompleted shouldBe true
            shouldThrow<IllegalStateException> {
                editor.enqueue(QueueItemType.OTHER) { error("closed queue must not run") }
            }
        }
    }
})
