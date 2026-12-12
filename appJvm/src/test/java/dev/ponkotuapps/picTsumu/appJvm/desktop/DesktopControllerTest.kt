@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm.desktop

import dev.ponkotuapps.picTsumu.appJvm.DesktopController
import dev.ponkotuapps.picTsumu.appJvm.DesktopProjectRepository
import dev.ponkotuapps.picTsumu.appJvm.SwingDispatcherProvider
import dev.ponkotuapps.picTsumu.appJvm.saveControllerJvm
import dev.ponkotuapps.picTsumu.appJvm.saveTestOutput
import dev.ponkotuapps.picTsumu.appJvm.tableControllerJvm
import dev.ponkotuapps.picTsumu.appJvm.testDesktopRender
import dev.ponkotuapps.picTsumu.common.model.ImageFileFormat
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

internal class DesktopControllerTest : FreeSpec({
    "未実行の取込み・プレビュー・保存を破棄すると表示状態を解除する" {
        for (operation in listOf("import", "preview", "save")) {
            val root = Files.createTempDirectory("pictsumu-discard-$operation-")
            val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
            val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
            val output = Files.createDirectory(root.resolve("output"))
            val controller = DesktopController(
                root.resolve("project"),
                cli,
            )
            val entered = CountDownLatch(1)
            val release = kotlinx.coroutines.CompletableDeferred<Unit>()
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun until(condition: () -> Boolean) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
                while (true) {
                    var done = false
                    ui { done = condition() }
                    if (done) return
                    check(System.nanoTime() < deadline) { "operation timed out" }
                    Thread.sleep(10)
                }
            }
            try {
                ui { controller.load() }
                until { controller.editor != null }
                if (operation != "import") {
                    ui { controller.tableControllerJvm.importImage(source, 0, 0) }
                    until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.size == 1 }
                }
                controller.uiState.enqueue(
                    dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER
                ) {
                    entered.countDown()
                    release.await()
                }
                check(entered.await(10, TimeUnit.SECONDS))
                ui {
                    when (operation) {
                        "import" -> controller.tableControllerJvm.importImage(source, 0, 0)
                        "preview" -> controller.picTsumuController.saveController.onPreview(40, 40)
                        else -> controller.saveTestOutput(output.toString())
                    }
                    controller.uiState.isBusy shouldBe true
                }
                kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
                ui {
                    controller.uiState.isBusy shouldBe false
                    when (operation) {
                        "import" -> controller.tableControllerJvm.imageImport.value.copiedBytes shouldBe null
                        "preview" -> {
                            controller.saveControllerJvm.previewLoading shouldBe false
                            check(
                                controller.saveControllerJvm.previewError != null
                            )
                        }
                        else -> {
                            controller.saveControllerJvm.saving shouldBe false
                            controller.uiState.saveState.value shouldBe SaveState.Cancelled
                        }
                    }
                }
            } finally {
                release.complete(Unit)
                val closed = CountDownLatch(1)
                ui { controller.close { closed.countDown() } }
                check(closed.await(10, TimeUnit.SECONDS))
                kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
                root.toFile().deleteRecursively()
            }
        }
    }
    "待機中の保存は通常終了時に中止し出力を作らない" {
        val root = Files.createTempDirectory("pictsumu-save-close-pending-")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
        val output = Files.createDirectory(root.resolve("output"))
        val controller = DesktopController(root.resolve("project"), cli)
        val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        var closed = false
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null }
            ui { controller.tableControllerJvm.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.size == 1 }
            controller.uiState.enqueue(
                dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER
            ) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.saveTestOutput(output.toString())
                controller.saveControllerJvm.saving shouldBe true
            }
            val finished = CountDownLatch(1)
            ui { controller.close { finished.countDown() } }
            check(finished.await(10, TimeUnit.SECONDS))
            closed = true
            release.complete(Unit)
            until { !controller.saveControllerJvm.saving && !controller.uiState.isBusy }
            controller.uiState.saveState.value shouldBe SaveState.Cancelled
            controller.uiState.table.cells.size shouldBe 1
            Files.list(output).use { it.count() shouldBe 0L }
        } finally {
            release.complete(Unit)
            if (!closed) {
                val finished = CountDownLatch(1)
                ui { controller.close { finished.countDown() } }
                finished.await(10, TimeUnit.SECONDS)
            }
            kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "保存は先行処理を待ち、待機中の中止で出力を作らない" {
        val root = Files.createTempDirectory("pictsumu-save-queue-")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
        val output = Files.createDirectory(root.resolve("output"))
        val controller = DesktopController(root.resolve("project"), cli)
        val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null }
            ui { controller.tableControllerJvm.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.size == 1 }
            controller.uiState.enqueue(
                dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER
            ) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.saveTestOutput(output.toString())
                controller.uiState.busyReason shouldBe BusyReason.SAVING
                controller.uiState.saveState.value shouldBe SaveState.Running
                controller.picTsumuController.operationController.onCancelSave()
            }
            release.complete(Unit)
            until { !controller.saveControllerJvm.saving && !controller.uiState.isBusy }
            controller.uiState.saveState.value shouldBe SaveState.Cancelled
            controller.uiState.table.cells.size shouldBe 1
            Files.list(output).use { it.count() shouldBe 0L }
        } finally {
            release.complete(Unit)
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "初期読込みは共通キューの先行処理を待ち、その間は編集できない" {
        val root = Files.createTempDirectory("pictsumu-load-queue-")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val controller = DesktopController(root.resolve("project"), cli)
        val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        try {
            controller.uiState.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.load()
                controller.uiState.busyReason shouldBe BusyReason.LOADING
                controller.editor shouldBe null
            }
            Files.exists(root.resolve("project")) shouldBe false
            release.complete(Unit)
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (controller.editor == null && !controller.loadFailed) {
                check(System.nanoTime() < deadline) { "load timed out" }
                delay(10)
            }
            controller.loadFailed shouldBe false
            controller.uiState.busyReason shouldBe BusyReason.IDLE
        } finally {
            release.complete(Unit)
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "待機中の取込みは busy を予約し開始前に中止できる" {
        val root = Files.createTempDirectory("pictsumu-import-queue-")
        val project = root.resolve("project")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
        val controller = DesktopController(project, cli)
        val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null }
            controller.uiState.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.tableControllerJvm.importImage(source, 0, 0)
                controller.uiState.busyReason shouldBe BusyReason.IMPORTING_IMAGE
                controller.tableControllerJvm.imageImport.value.copiedBytes shouldBe 0L
                controller.picTsumuController.operationController.onCancelImport()
                controller.tableControllerJvm.imageImport.value.cancelEnabled shouldBe false
            }
            controller.uiState.table.cells.size shouldBe 0
            release.complete(Unit)
            until {
                controller.uiState.busyReason == BusyReason.IDLE &&
                    controller.tableControllerJvm.imageImport.value.copiedBytes == null
            }
            controller.uiState.table.cells.size shouldBe 0
            testDesktopRender(cli).use { DesktopProjectRepository(project, it).load().cells.size shouldBe 0 }
        } finally {
            release.complete(Unit)
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "画像取込み完了時は新しい表を反映してから busy を解除する" {
        val root = Files.createTempDirectory("pictsumu-import-state-order-")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
        val controller = DesktopController(root.resolve("project"), cli)
        val observerScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + SwingDispatcherProvider().unconfined
        )
        val seenBusy = java.util.concurrent.atomic.AtomicBoolean(false)
        val staleIdle = java.util.concurrent.atomic.AtomicBoolean(false)
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null }
            observerScope.launch {
                controller.uiState.snapshot.collect { snapshot ->
                    if (snapshot.busyReason == BusyReason.IMPORTING_IMAGE) seenBusy.set(true)
                    if (seenBusy.get() && snapshot.busyReason == BusyReason.IDLE && snapshot.table.cells.isEmpty()) {
                        staleIdle.set(true)
                    }
                }
            }
            ui { controller.tableControllerJvm.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.size == 1 }
            seenBusy.get() shouldBe true
            staleIdle.get() shouldBe false
        } finally {
            observerScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            root.toFile().deleteRecursively()
        }
    }
    "表編集は共通キューの先行処理を待ち、受付直後から編集を禁止する" {
        val root = Files.createTempDirectory("pictsumu-edit-queue-")
        val project = root.resolve("project")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
        val controller = DesktopController(project, cli)
        val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null }
            ui { controller.tableControllerJvm.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.size == 1 }
            controller.uiState.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.picTsumuController.tableController.onRemoveImage(0, 0)
                controller.uiState.busyReason shouldBe BusyReason.EDITING_TABLE
                controller.uiState.table.cells.size shouldBe 1
            }
            testDesktopRender(cli).use { DesktopProjectRepository(project, it).load().cells.size shouldBe 1 }
            release.complete(Unit)
            until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.isEmpty() == true }
            testDesktopRender(cli).use { DesktopProjectRepository(project, it).load().cells.size shouldBe 0 }
        } finally {
            release.complete(Unit)
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "終了時に未実行の表編集を破棄して busy を解除する" {
        val root = Files.createTempDirectory("pictsumu-edit-discard-")
        val project = root.resolve("project")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/rgb8-adam7.png")
        val controller = DesktopController(project, cli)
        val entered = CountDownLatch(1)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        var closed = false
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null }
            ui { controller.tableControllerJvm.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.size == 1 }
            controller.uiState.enqueue(dev.ponkotuapps.picTsumu.common.ui.QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.picTsumuController.tableController.onRemoveImage(0, 0)
                controller.uiState.busyReason shouldBe BusyReason.EDITING_TABLE
            }
            val finished = CountDownLatch(1)
            ui { controller.close { finished.countDown() } }
            check(finished.await(10, TimeUnit.SECONDS))
            closed = true
            kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            controller.uiState.busyReason shouldBe BusyReason.IDLE
            controller.uiState.table.cells.size shouldBe 1
            testDesktopRender(cli).use { DesktopProjectRepository(project, it).load().cells.size shouldBe 1 }
        } finally {
            release.complete(Unit)
            if (!closed) {
                val finished = CountDownLatch(1)
                ui { controller.close { finished.countDown() } }
                finished.await(10, TimeUnit.SECONDS)
            }
            kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "保存時の警告ログは後の画像取込み後も保持する" {
        val root = Files.createTempDirectory("pictsumu-save-log-")
        val cli = Paths.get(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Paths.get(System.getProperty("pictsumu.test.root"), "tests/fixtures/icc-nonsrgb.png")
        val output = Files.createDirectory(root.resolve("output"))
        val controller = DesktopController(root.resolve("project"), cli)
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val end = System.nanoTime() + 15_000_000_000L
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < end) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null || controller.loadFailed }
            ui {
                controller.beginImageSelection() shouldBe true
                controller.editor!!.busyReason shouldBe BusyReason.PICKING_IMAGE
                controller.beginImageSelection() shouldBe false
                controller.endImageSelection()
                controller.editor!!.busyReason shouldBe BusyReason.IDLE
            }
            ui { controller.tableControllerJvm.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false }
            ui { controller.saveTestOutput(output.toString()) }
            until { !controller.saveControllerJvm.saving }
            ui {
                check(
                    controller.saveControllerJvm.saveLogSnapshot?.warnings?.any {
                        it.contains("unsupported color profile")
                    } == true,
                )
                check(controller.uiState.saveState.value is SaveState.Succeeded)
                check(controller.uiState.saveProgress.value.log.contains("unsupported color profile"))
                (controller.uiState === controller.editor) shouldBe true
            }
            ui { controller.tableControllerJvm.importImage(source, 1, 0) }
            until { controller.editor?.isBusy == false }
            ui {
                controller.saveControllerJvm.snapshot shouldBe null
                check(
                    controller.saveControllerJvm.saveLogSnapshot?.warnings?.any {
                        it.contains("unsupported color profile")
                    } == true,
                )
                check(controller.uiState.saveProgress.value.log.contains("unsupported color profile"))
            }
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            root.toFile().deleteRecursively()
        }
    }
    "取込み中のサムネイルを中止し表と選択元を保持する" {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            val root = Files.createTempDirectory("pictsumu-import-cancel-controller-")
            val storage = root.resolve("project")
            val source = root.resolve("source.png")
            val bitmap = BufferedImage(320, 320, BufferedImage.TYPE_INT_ARGB)
            val random = java.util.Random(42)
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) bitmap.setRGB(x, y, random.nextInt())
            ImageIO.write(bitmap, "png", source.toFile())
            val original = Files.readAllBytes(source)
            check(original.size > 65536)
            val started = root.resolve("thumbnail-started")
            val cli = root.resolve("slow-renderer")
            Files.writeString(cli, "#!/bin/sh\ntouch '$started'\ntrap 'exit 4' TERM\nwhile :; do sleep 0.1; done\n")
            check(cli.toFile().setExecutable(true))
            val controller = DesktopController(storage, cli)
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun until(condition: () -> Boolean) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
                while (true) {
                    var done = false
                    ui { done = condition() }
                    if (done) return
                    check(System.nanoTime() < deadline) { "operation timed out" }
                    Thread.sleep(10)
                }
            }
            try {
                ui { controller.load() }
                until { controller.editor != null }
                ui { controller.tableControllerJvm.importImage(source, 0, 0) }
                until {
                    Files.exists(started) &&
                        controller.tableControllerJvm.imageImport.value.copiedBytes == original.size.toLong()
                }
                ui { controller.editor!!.busyReason shouldBe BusyReason.IMPORTING_IMAGE }
                ui { controller.picTsumuController.operationController.onCancelImport() }
                until { controller.tableControllerJvm.imageImport.value.copiedBytes == null }
                ui {
                    controller.editor!!.table.cells shouldBe emptyList()
                    controller.editor!!.isBusy shouldBe false
                    controller.error shouldBe null
                }
                Files.readAllBytes(source).toList() shouldBe original.toList()
                Files.list(storage.resolve("images")).use { it.count() shouldBe 0 }
            } finally {
                val closed = CountDownLatch(1)
                ui { controller.close { closed.countDown() } }
                closed.await(10, TimeUnit.SECONDS) shouldBe true
                root.toFile().deleteRecursively()
            }
        }
    }

    "起動時に正常な表を開き中断した描画領域だけを回収する" {
        val root = Files.createTempDirectory("pictsumu-startup-recovery-")
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: Paths.get(System.getProperty("pictsumu.test.root"))
                .resolve("renderer/target/debug/pictsumu-renderer-cli")
        val storage = Files.createDirectory(root.resolve("project"))
        val abandoned = Files.createDirectory(storage.resolve(".pictsumu-render-1-2-3.tmp"))
        Files.writeString(abandoned.resolve("owner.lock"), "PicTsumu render stores v1\n")
        Files.writeString(abandoned.resolve("0.rgba"), "partial")
        val unknown = Files.createDirectory(storage.resolve(".pictsumu-render-1-2-4.tmp"))
        Files.writeString(unknown.resolve("owner.lock"), "foreign")
        val preview = Files.createTempDirectory(storage, ".preview-")
        Files.writeString(preview.resolve("owner.lock"), "PicTsumu Desktop preview v1\n")
        Files.writeString(preview.resolve("preview.webp"), "old preview")
        val controller = DesktopController(storage, cli)
        try {
            SwingUtilities.invokeAndWait { controller.load() }
            val deadline = System.nanoTime() + 15_000_000_000L
            var loaded = false
            while (!loaded && System.nanoTime() < deadline) {
                SwingUtilities.invokeAndWait { loaded = controller.editor != null || controller.loadFailed }
                if (!loaded) delay(10)
            }
            loaded shouldBe true
            SwingUtilities.invokeAndWait {
                controller.loadFailed shouldBe false
                controller.error shouldBe null
            }
            Files.exists(abandoned) shouldBe false
            Files.exists(unknown.resolve("owner.lock")) shouldBe true
            Files.exists(preview) shouldBe false
        } finally {
            val closed = CountDownLatch(1)
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            root.toFile().deleteRecursively()
        }
    }

    "起動時に未回収の出力場所を通知して一時出力を保持する" {
        val root = Files.createTempDirectory("pictsumu-output-record-pending-")
        val work = Files.createDirectory(root.resolve("work"))
        val destination = Files.createDirectory(root.resolve("destination"))
        val staging = Files.createDirectory(destination.resolve(".pictsumu-output-1-2-3.tmp"))
        val temporaryImage = Files.writeString(staging.resolve("output.tmp"), "partial")
        val record = work.resolve(".pictsumu-output-record-1-2-3.json")
        val json = kotlinx.serialization.json.buildJsonObject {
            put("version", kotlinx.serialization.json.JsonPrimitive(1))
            put("staging", kotlinx.serialization.json.JsonPrimitive(staging.toString()))
            put("token", kotlinx.serialization.json.JsonPrimitive("a".repeat(64)))
        }
        Files.writeString(record, json.toString())
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: Paths.get(System.getProperty("pictsumu.test.root"))
                .resolve("renderer/target/debug/pictsumu-renderer-cli")
        val controller = DesktopController(work, cli)
        try {
            SwingUtilities.invokeAndWait { controller.load() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            var notified = false
            while (!notified && System.nanoTime() < deadline) {
                SwingUtilities.invokeAndWait { notified = controller.editor != null && controller.error != null }
                if (!notified) delay(10)
            }
            notified shouldBe true
            SwingUtilities.invokeAndWait {
                controller.loadFailed shouldBe false
                controller.error!!.contains(staging.toString()) shouldBe true
            }
            Files.readString(record) shouldBe json.toString()
            Files.readString(temporaryImage) shouldBe "partial"
        } finally {
            val closed = CountDownLatch(1)
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            root.toFile().deleteRecursively()
        }
    }

    "起動時に不正な出力記録を通知して表と記録を保持する" {
        val root = Files.createTempDirectory("pictsumu-output-record-warning-")
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: Paths.get(System.getProperty("pictsumu.test.root"))
                .resolve("renderer/target/debug/pictsumu-renderer-cli")
        val record = Files.writeString(root.resolve(".pictsumu-output-record-1-2-3.json"), "broken")
        val controller = DesktopController(root, cli)
        try {
            SwingUtilities.invokeAndWait { controller.load() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            var notified = false
            while (!notified && System.nanoTime() < deadline) {
                SwingUtilities.invokeAndWait { notified = controller.editor != null && controller.error != null }
                if (!notified) delay(10)
            }
            notified shouldBe true
            SwingUtilities.invokeAndWait {
                controller.loadFailed shouldBe false
                controller.editor!!.table.cells.isEmpty() shouldBe true
                controller.error!!.contains(record.toString()) shouldBe true
            }
            Files.readString(record) shouldBe "broken"
        } finally {
            val closed = CountDownLatch(1)
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            root.toFile().deleteRecursively()
        }
    }

    "起動時の回収失敗は表を保持して通知する" {
        val root = Files.createTempDirectory("pictsumu-startup-recovery-failure-")
        val work = Files.createDirectory(root.resolve(".pictsumu-render-1-2-3.tmp"))
        Files.writeString(work.resolve("owner.lock"), "PicTsumu render stores v1\n")
        Files.writeString(work.resolve("0.rgba"), "partial")
        val controller = DesktopController(
            root,
            root.resolve("missing-renderer"),
        )
        try {
            SwingUtilities.invokeAndWait { controller.load() }
            val deadline = System.nanoTime() + 15_000_000_000L
            var loaded = false
            while (!loaded && System.nanoTime() < deadline) {
                SwingUtilities.invokeAndWait { loaded = controller.editor != null || controller.loadFailed }
                if (!loaded) delay(10)
            }
            loaded shouldBe true
            SwingUtilities.invokeAndWait {
                controller.loadFailed shouldBe false
                (controller.error != null) shouldBe true
                controller.editor!!.table.cells.isEmpty() shouldBe true
            }
            Files.exists(work.resolve("0.rgba")) shouldBe true
        } finally {
            val closed = CountDownLatch(1)
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            root.toFile().deleteRecursively()
        }
    }

    "取込み、表の復元、保存を Desktop の管理経路で行う" {
        val root = Files.createTempDirectory("pictsumu-controller-")
        val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
            ?: Paths.get(System.getProperty("pictsumu.test.root"))
                .resolve("renderer/target/debug/pictsumu-renderer-cli")
        val source = root.resolve("original.png")
        val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, 0xffff0000u.toInt())
        ImageIO.write(image, "png", source.toFile())
        val storage = root.resolve("project")
        val output = Files.createDirectory(root.resolve("output"))
        val preferences = AppPref(PrefStoreMock()).apply {
            outImageFormat.set(ImageFileFormat.Png)
            emptyColumnWidth.set(10)
            emptyRowHeight.set(8)
            cellAllowUpscale.set(false)
            cellAllowDownscale.set(false)
        }
        val opened = java.util.concurrent.LinkedBlockingQueue<java.nio.file.Path>()
        val copied = java.util.concurrent.LinkedBlockingQueue<java.nio.file.Path>()
        val copiedPath = java.util.concurrent.LinkedBlockingQueue<java.nio.file.Path>()
        val controller = DesktopController(
            storage,
            cli,
            preferences,
            openImage = { path ->
                opened.put(path)
                throw java.io.IOException("viewer unavailable")
            },
            copyImage = { copied.put(it) },
            copyImagePath = { copiedPath.put(it) },
        )
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val end = System.nanoTime() + 15_000_000_000L
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < end) { "operation timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null || controller.loadFailed }
            controller.loadFailed shouldBe false
            ui { controller.tableControllerJvm.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false }
            // 最低寸法は従来の自動モードに適用される。
            val auto = dev.ponkotuapps.picTsumu.common.model.ProjectTable.AxisSize(
                dev.ponkotuapps.picTsumu.common.model.ProjectTable.AxisSizeMode.AUTO,
            )
            for (row in listOf(true, false)) {
                ui { controller.tableControllerJvm.onAxisSize(row, 0, auto, controller.uiState.table) }
                until { controller.editor?.isBusy == false }
            }
            ui {
                controller.error shouldBe null
                controller.editor!!.table.cells.single().sourceSize?.width shouldBe 2
                controller.picTsumuController.saveController.onOutputNameChange("sample")
                controller.saveTestOutput(output.toString())
            }
            until { controller.editor?.isBusy == false }
            ui {
                controller.saveControllerJvm.saveMessage shouldBe null
                controller.saveControllerJvm.savedImageMessage!!.contains(output.toString()) shouldBe true
            }
            val saved = output.resolve("sample.png")
            Files.exists(saved) shouldBe true
            ui {
                controller.saveControllerJvm.savedImage shouldBe saved.toAbsolutePath()
                controller.saveControllerJvm.openSavedImage()
            }
            opened.poll(10, TimeUnit.SECONDS) shouldBe saved.toAbsolutePath()
            until { controller.error != null }
            ui {
                controller.error!!.contains("viewer unavailable") shouldBe true
                controller.saveControllerJvm.savedImageMessage!!.contains(output.toString()) shouldBe true
                controller.picTsumuController.dialogController.onDismissError()
                controller.saveControllerJvm.copySavedImage()
            }
            copied.poll(10, TimeUnit.SECONDS) shouldBe saved.toAbsolutePath()
            until { controller.saveControllerJvm.savedImageActionMessage != null }
            val fileCopyMessage = controller.saveControllerJvm.savedImageActionMessage
            ui { controller.saveControllerJvm.copySavedImagePath() }
            copiedPath.poll(10, TimeUnit.SECONDS) shouldBe saved.toAbsolutePath()
            until {
                controller.saveControllerJvm.savedImageActionMessage != null &&
                    controller.saveControllerJvm.savedImageActionMessage != fileCopyMessage
            }
            ui {
                controller.saveControllerJvm.saveMessage shouldBe null
                controller.saveControllerJvm.dismissSavedImage()
                controller.saveControllerJvm.savedImageMessage shouldBe null
                controller.saveControllerJvm.savedImageActionMessage shouldBe null
                controller.saveControllerJvm.savedImage shouldBe saved.toAbsolutePath()
            }
            val result = ImageIO.read(saved.toFile())
            result.width shouldBe 10
            result.height shouldBe 8
            result.getRGB(4, 3) shouldBe 0xffff0000u.toInt()
            testDesktopRender(cli).use { renderer ->
                DesktopProjectRepository(storage, renderer).load().cells.size shouldBe 1
            }
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            root.toFile().deleteRecursively()
        }
    }
    "実行中に閉じると子プロセス終了後に一時出力を回収する" {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            val root = Files.createTempDirectory("pictsumu-controller-close-")
            val cli = System.getenv("PICTSUMU_ENGINE_CLI")?.let(Paths::get)
                ?: Paths.get(System.getProperty("pictsumu.test.root"))
                    .resolve("renderer/target/debug/pictsumu-renderer-cli")
            val source = root.resolve("original.png")
            ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB), "png", source.toFile())
            val storage = root.resolve("project")
            val output = Files.createDirectory(root.resolve("output"))
            testDesktopRender(cli).use { renderer ->
                val table = dev.ponkotuapps.picTsumu.common.model.ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        dev.ponkotuapps.picTsumu.common.model.ProjectTable.Cell(
                            0,
                            0,
                            source.toString(),
                            sourceSize = dev.ponkotuapps.picTsumu.common.model.ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList(),
                    dev.ponkotuapps.picTsumu.common.model.ProjectTable.OutputSettings(
                        sizeLimit = dev.ponkotuapps.picTsumu.common.model.ProjectTable.SizeLimit(
                            dev.ponkotuapps.picTsumu.common.model.ProjectTable.LimitMode.LONG_FIXED,
                            8192
                        )
                    ),
                )
                DesktopProjectRepository(storage, renderer).save(table)
            }
            val controller = DesktopController(storage, cli)
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun until(condition: () -> Boolean) {
                val end = System.nanoTime() + 15_000_000_000L
                while (true) {
                    var done = false
                    ui { done = condition() }
                    if (done) return
                    check(System.nanoTime() < end) { "operation timed out" }
                    Thread.sleep(10)
                }
            }
            try {
                ui { controller.load() }
                until { controller.editor != null || controller.loadFailed }
                ui { controller.saveTestOutput(output.toString()) }
                until {
                    controller.saveControllerJvm.snapshot?.progress != null || controller.editor?.isBusy == false
                }
                ui { (controller.saveControllerJvm.snapshot?.progress != null) shouldBe true }
                val closed = CountDownLatch(1)
                ui { controller.close { closed.countDown() } }
                closed.await(10, TimeUnit.SECONDS) shouldBe true
                until { !controller.saveControllerJvm.saving && !controller.uiState.isBusy }
                controller.uiState.saveState.value shouldBe SaveState.Cancelled
                controller.uiState.table.cells.size shouldBe 1
                Files.list(output).use { it.count() shouldBe 0 }
                Files.list(
                    storage
                ).use { paths ->
                    paths.noneMatch { it.fileName.toString().startsWith(".pictsumu-render-") } shouldBe
                        true
                }
                Files.isRegularFile(source) shouldBe true
                kotlinx.coroutines.runBlocking { controller.uiState.closeQueue() }
            } finally { root.toFile().deleteRecursively() }
        }
    }
})
