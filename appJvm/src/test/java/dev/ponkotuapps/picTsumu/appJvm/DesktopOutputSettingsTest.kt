@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopOutputSettingsTest : FreeSpec({
    "保存先選択中は別の操作を受け付けず終了後に予約を解除する" {
        val root = Files.createTempDirectory("pictsumu-destination-picker-")
        val controller = DesktopController(
            root,
            root.resolve("unused-cli"),
        )
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        try {
            ui { controller.load() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (controller.editor == null) {
                check(System.nanoTime() < deadline) { "load timed out" }
                delay(10)
            }
            ui {
                controller.beginDestinationSelection() shouldBe true
                controller.uiState.busyReason shouldBe BusyReason.PICKING_DESTINATION
                controller.pickerFailed(java.io.IOException("folder failure"), destination = true)
                controller.error!!.contains("folder failure") shouldBe true
                controller.picTsumuController.dialogController.onDismissError()
                controller.beginImageSelection() shouldBe false
                controller.uiState.enqueueBusy(
                    QueueItemType.PREVIEW, BusyReason.PREVIEW
                ) { error("must not run") } shouldBe
                    false
                controller.endDestinationSelection()
                controller.uiState.busyReason shouldBe BusyReason.IDLE
                controller.beginImageSelection() shouldBe true
                controller.pickerFailed(java.io.IOException("image failure"), destination = false)
                controller.error!!.contains("image failure") shouldBe true
                controller.endDestinationSelection()
                controller.uiState.busyReason shouldBe BusyReason.PICKING_IMAGE
                controller.endImageSelection()
                controller.picTsumuController.dialogController.onDismissError()
                controller.chooseDestination { throw java.io.IOException("injected chooser failure") }
                controller.error!!.contains("injected chooser failure") shouldBe true
                controller.uiState.busyReason shouldBe BusyReason.IDLE
                var retried = false
                controller.chooseDestination { retried = true }
                retried shouldBe true
                controller.uiState.busyReason shouldBe BusyReason.IDLE
                controller.uiState.updateBusyReason(BusyReason.PREVIEW)
                var pickedDuringPreview = false
                controller.chooseDestination { pickedDuringPreview = true }
                pickedDuringPreview shouldBe true
                controller.uiState.busyReason shouldBe BusyReason.PREVIEW
                controller.uiState.clearBusyReason(BusyReason.PREVIEW)
            }
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "設定保存が未実行のままキューを閉じても終了待ちが残らない" {
        val root = Files.createTempDirectory("pictsumu-settings-discard-")
        val controller = DesktopController(
            root,
            root.resolve("unused-cli"),
        )
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        var closed = false
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        try {
            ui { controller.load() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (controller.editor == null) {
                check(System.nanoTime() < deadline) { "load timed out" }
                delay(10)
            }
            controller.uiState.enqueue(QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui { controller.picTsumuController.saveController.onOutputNameChange("discarded") }
            runBlocking { controller.uiState.closeQueue() }
            val done = CountDownLatch(1)
            ui { controller.close { done.countDown() } }
            check(done.await(10, TimeUnit.SECONDS))
            closed = true
        } finally {
            release.complete(Unit)
            if (!closed) {
                val done = CountDownLatch(1)
                ui { controller.close { done.countDown() } }
                done.await(10, TimeUnit.SECONDS)
            }
            root.toFile().deleteRecursively()
        }
    }
    "終了時は実行中キューの回収を待ってから入力リースを解放する" {
        val root = Files.createTempDirectory("pictsumu-close-queue-")
        val controller = DesktopController(
            root,
            root.resolve("unused-cli"),
        )
        val dispatchers = SwingDispatcherProvider()
        val entered = CompletableDeferred<Unit>()
        val cleaning = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        try {
            withContext(dispatchers.main) { controller.load() }
            withTimeout(10_000) {
                while (controller.editor == null) delay(10)
            }
            controller.uiState.enqueue(QueueItemType.OTHER) {
                try {
                    entered.complete(Unit)
                    kotlinx.coroutines.awaitCancellation()
                } finally {
                    withContext(NonCancellable + dispatchers.io) {
                        cleaning.complete(Unit)
                        release.await()
                    }
                }
            }
            withTimeout(10_000) { entered.await() }
            withContext(dispatchers.main) { controller.close { closed.complete(Unit) } }
            withTimeout(10_000) { cleaning.await() }
            closed.isCompleted shouldBe false
            // A second lease cannot be acquired while the controller still owns the shared lock.
            withContext(dispatchers.io) {
                io.kotest.assertions.throwables.shouldThrow<java.io.IOException> {
                    DesktopInputLease.acquire(root) {}.close()
                }
            }
            release.complete(Unit)
            withTimeout(10_000) { closed.await() }
            withContext(dispatchers.io) { DesktopInputLease.acquire(root) {}.close() }
        } finally {
            release.complete(Unit)
            withContext(NonCancellable + dispatchers.main) {
                if (!controller.shutdownInProgress) controller.close { closed.complete(Unit) }
            }
            withContext(NonCancellable) { withTimeout(10_000) { closed.await() } }
            root.toFile().deleteRecursively()
        }
    }

    "output format and quality survive controller shutdown" {
        val root = Files.createTempDirectory("pictsumu-output-settings-")
        val cli = root.resolve("unused-cli")
        val controller = DesktopController(root, cli)
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        try {
            ui { controller.load() }
            val deadline = System.nanoTime() + 10_000_000_000L
            while (true) {
                var ready = false
                ui { ready = controller.editor != null }
                if (ready) break
                check(System.nanoTime() < deadline)
                delay(10)
            }
            controller.uiState.enqueue(QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.picTsumuController.saveController.onOutputNameChange("queued-name")
                val output = controller.editor!!.table.output.copy(
                    format = ProjectTable.OutputFormat.WEBP,
                    webpQuality = 73,
                    outer = ProjectTable.Padding(1, 2, 3, 4),
                    innerFrame = ProjectTable.Padding(5, 6, 7, 8),
                    backgroundArgb = 0xff123456,
                    horizontalGap = 9,
                    verticalGap = 10,
                    sizeLimit = ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 100)
                )
                controller.picTsumuController.saveController.onOutputSettingsChange(output)
            }
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            ui { controller.shutdownInProgress shouldBe true }
            closed.await(200, TimeUnit.MILLISECONDS) shouldBe false
            release.complete(Unit)
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            testDesktopRender(cli).use { renderer ->
                val output = DesktopProjectRepository(root, renderer).load().output
                output.nameTemplate shouldBe "queued-name"
                output.format shouldBe ProjectTable.OutputFormat.WEBP
                output.webpQuality shouldBe 73
                output.outer shouldBe ProjectTable.Padding(1, 2, 3, 4)
                output.innerFrame shouldBe ProjectTable.Padding(5, 6, 7, 8)
                output.backgroundArgb shouldBe 0xff123456L
                output.horizontalGap shouldBe 9L
                output.verticalGap shouldBe 10L
                output.sizeLimit shouldBe ProjectTable.SizeLimit(ProjectTable.LimitMode.LONG_WITHIN, 100)
            }
        } finally {
            release.complete(Unit)
            runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
})
