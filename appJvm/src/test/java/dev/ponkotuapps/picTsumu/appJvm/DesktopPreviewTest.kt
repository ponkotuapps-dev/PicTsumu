@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.ui.graphics.toPixelMap
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.awt.image.BufferedImage
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

internal class DesktopPreviewTest : FreeSpec({
    "JPEG 選択時もプレビューでは透明を維持する" {
        val root = Files.createTempDirectory("pictsumu-preview-alpha-")
        val cli = Paths.get(System.getProperty("pictsumu.test.renderer"))
        val source = root.resolve("source.png")
        val sourceImage = BufferedImage(11, 11, BufferedImage.TYPE_INT_ARGB)
        sourceImage.setRGB(5, 5, 0xff000000.toInt())
        ImageIO.write(sourceImage, "png", source.toFile())
        val project = root.resolve("project")
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(0, 0, source.toString(), sourceSize = ProjectTable.SourceSize(11, 11)),
            ),
            emptyList()
        )
        testDesktopRender(cli).use { renderer ->
            DesktopProjectRepository(
                project,
                renderer
            ).save(table.copy(output = table.output.copy(format = ProjectTable.OutputFormat.JPEG)))
        }
        val controller = DesktopController(project, cli)
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "preview timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null || controller.loadFailed }
            ui { controller.picTsumuController.saveController.onPreview(11, 11) }
            until { !controller.desktopSaveController.previewLoading }
            ui {
                controller.desktopSaveController.previewError shouldBe null
                val cachedImage = checkNotNull(controller.desktopSaveController.previewImage)
                val pixels = cachedImage.toPixelMap()
                pixels[0, 0].alpha shouldBe 0f
                pixels[5, 5].alpha shouldBe 1f
                // 同じ入力・表示サイズの再要求はレンダラーを起動せず、画像も破棄しない。
                controller.picTsumuController.saveController.onPreview(11, 11)
                controller.uiState.isBusy shouldBe false
                controller.desktopSaveController.previewLoading shouldBe false
                (controller.desktopSaveController.previewImage === cachedImage) shouldBe true
                controller.picTsumuController.saveController.onOutputSettingsChange(
                    controller.uiState.table.output.copy(backgroundArgb = 0xff2080e0),
                )
                controller.picTsumuController.saveController.onPreview(11, 11)
            }
            until { !controller.desktopSaveController.previewLoading }
            ui {
                controller.desktopSaveController.previewError shouldBe null
                val background = checkNotNull(controller.desktopSaveController.previewImage).toPixelMap()[0, 0]
                background.alpha shouldBe 1f
                check(kotlin.math.abs(background.red - 32f / 255f) < 0.1f)
                check(kotlin.math.abs(background.green - 128f / 255f) < 0.1f)
                check(kotlin.math.abs(background.blue - 224f / 255f) < 0.1f)
            }
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "preview recovery respects parent and live renderer locks" {
        val project = Paths.get(System.getProperty("pictsumu.test.root"))
        val parent = Files.createDirectories(project.resolve("test-reports"))
        val root = Files.createTempDirectory(parent, "preview-lock-test-")
        val cli = Paths.get(System.getProperty("pictsumu.test.renderer"))
        val directory = Files.createTempDirectory(root, ".preview-")
        val marker = directory.resolve("owner.lock")
        Files.writeString(marker, "PicTsumu Desktop preview v1\n")
        val channel = FileChannel.open(marker, StandardOpenOption.READ, StandardOpenOption.WRITE)
        var parentLock: java.nio.channels.FileLock? = channel.lock(0, Long.MAX_VALUE, true)
        val output = directory.resolve("preview.webp")
        val request = buildJsonObject {
            put("version", 1)
            put(
                "output",
                buildJsonObject {
                    put("filePath", output.toString())
                    put("format", "png")
                }
            )
            put("workDir", directory.toString())
            put(
                "drawCommands",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("type", "rectFill")
                            put("left", 0)
                            put("top", 0)
                            put("right", 2048)
                            put("bottom", 8192)
                            put("color", "#FF008800")
                        }
                    )
                }
            )
        }.toString()
        try {
            testDesktopRender(cli).use { recovery ->
                recovery.recoverPreview(directory).await().log.contains("PREVIEW SKIP") shouldBe true
                testDesktopRender(cli).use { rendering ->
                    val job = rendering.startJson(request, marker)
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
                    while (job.snapshot().progress == null && job.snapshot().exitCode == null &&
                        System.nanoTime() < deadline
                        ) delay(
                            5
                        )
                    (job.snapshot().progress != null) shouldBe true
                    parentLock!!.release()
                    parentLock = null
                    recovery.recoverPreview(directory).await().log.contains("PREVIEW SKIP") shouldBe true
                    Files.exists(marker) shouldBe true
                    job.cancel()
                    job.await().cancelled shouldBe true
                }
                recovery.recoverPreview(directory).await().log.contains("PREVIEW CLEAN") shouldBe true
                Files.exists(directory) shouldBe false
            }
        } finally {
            parentLock?.release()
            channel.close()
            root.toFile().deleteRecursively()
        }
    }

    "CLI preview uses the bounded viewport and removes temporary files" {
        val root = Files.createTempDirectory("pictsumu-preview-")
        val cli = Paths.get(System.getProperty("pictsumu.test.renderer"))
        val imageFile = root.resolve("source.png")
        ImageIO.write(BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB), "png", imageFile.toFile())
        val project = root.resolve("project")
        testDesktopRender(cli).use { renderer ->
            DesktopProjectRepository(project, renderer).save(
                ProjectTable(
                    0,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(0, 0, imageFile.toString(), sourceSize = ProjectTable.SourceSize(200, 100)),
                    ),
                    emptyList()
                )
            )
        }
        val controller = DesktopController(project, cli)
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + 15_000_000_000L
            while (true) {
                var done = false
                ui { done = condition() }
                if (done) return
                check(System.nanoTime() < deadline) { "preview timed out" }
                Thread.sleep(10)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null || controller.loadFailed }
            controller.uiState.enqueue(QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.picTsumuController.saveController.onPreview(40, 40)
                controller.uiState.busyReason shouldBe BusyReason.PREVIEW
                controller.desktopSaveController.previewLoading shouldBe true
                controller.desktopSaveController.previewImage shouldBe null
                controller.picTsumuController.saveController.onOutputNameChange("while-preview")
                controller.picTsumuController.saveController.onOutputSettingsChange(
                    controller.uiState.table.output.copy(format = ProjectTable.OutputFormat.JPEG)
                )
                controller.uiState.outputName shouldBe "while-preview"
                controller.uiState.table.output.format shouldBe ProjectTable.OutputFormat.JPEG
                controller.uiState.busyReason shouldBe BusyReason.PREVIEW
            }
            Files.list(
                project
            ).use { paths -> paths.anyMatch { it.fileName.toString().startsWith(".preview-") } shouldBe false }
            release.complete(Unit)
            until { !controller.desktopSaveController.previewLoading }
            ui {
                controller.desktopSaveController.previewError shouldBe null
                controller.desktopSaveController.previewImage?.width shouldBe 40
                controller.desktopSaveController.previewImage?.height shouldBe 20
                controller.editor?.isBusy shouldBe false
                val cached = controller.desktopSaveController.previewImage
                controller.picTsumuController.saveController.onPreview(40, 40)
                (controller.desktopSaveController.previewImage === cached) shouldBe true
                controller.uiState.isBusy shouldBe false
            }
            Files.list(
                project
            ).use { paths -> paths.anyMatch { it.fileName.toString().startsWith(".preview-") } shouldBe false }
        } finally {
            release.complete(Unit)
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
})
