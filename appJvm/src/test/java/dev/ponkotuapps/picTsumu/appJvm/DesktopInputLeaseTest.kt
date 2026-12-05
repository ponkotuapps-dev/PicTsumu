@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopInputLeaseTest : FreeSpec({
    "復元済みの参照と未知のファイルを守り管理画像だけを回収する" {
        val root = Files.createTempDirectory("pictsumu-input-recovery-")
        val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val images = Files.createDirectory(root.resolve("images"))
        val kept = Files.writeString(images.resolve("20260101-000000-1"), "retained")
        val thumb = Files.writeString(images.resolve("${kept.fileName}.thum"), "thumbnail")
        val stale = Files.writeString(images.resolve("20260101-000000-2"), "stale")
        val staleThumb = Files.writeString(images.resolve("${stale.fileName}.thum"), "stale thumbnail")
        val partial = Files.writeString(images.resolve(".import-123.tmp"), "partial")
        val unknown = Files.writeString(images.resolve("other"), "unknown")
        val outside = Files.writeString(root.resolve("outside"), "outside")
        val link = images.resolve("20260101-000000-3")
        val linked = runCatching {
            Files.createSymbolicLink(link, outside)
            true
        }.getOrDefault(false)
        try {
            testDesktopRender(cli).use { renderer ->
                val repo = DesktopProjectRepository(root, renderer)
                repo.recoverInterruptedImports(null)
                Files.exists(stale) shouldBe true
                Files.exists(partial) shouldBe false
                val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, kept.toString())), emptyList())
                repo.recoverInterruptedImports(table)
                Files.exists(kept) shouldBe true
                Files.exists(thumb) shouldBe true
                Files.exists(stale) shouldBe false
                Files.exists(staleThumb) shouldBe false
                Files.exists(unknown) shouldBe true
                Files.readString(outside) shouldBe "outside"
                if (linked) Files.isSymbolicLink(link) shouldBe true
            }
        } finally { root.toFile().deleteRecursively() }
    }

    "renderer が入力を保持する間は起動時回収を行わない" {
        val root = Files.createTempDirectory("pictsumu-input-lock-")
        val cli = inputLeaseTestRenderer()
        var child: Process? = null
        try {
            DesktopInputLease.acquire(root) { error("first marker creation must not recover") }.close()
            val marker = root.resolve(DesktopInputLease.MARKER)
            child = ProcessBuilder(
                cli.toString(), "--desktop-parent-pipe", "--desktop-request-stdin",
                "--desktop-input-lock", marker.toString(), "thumbnail", "-"
            ).start()
            val process = child
            awaitInputLock(marker, process)
            var recovered = false
            DesktopInputLease.acquire(root) { recovered = true }.close()
            recovered shouldBe false
            process.outputStream.close()
            check(process.waitFor(5, TimeUnit.SECONDS))
            DesktopInputLease.acquire(root) { recovered = true }.close()
            recovered shouldBe true
        } finally {
            child?.destroyForcibly()
            child?.waitFor(5, TimeUnit.SECONDS)
            root.toFile().deleteRecursively()
        }
    }
    "起動時の復元成功後に回収し、破損した表では何も削除しない" {
        for (valid in listOf(true, false)) {
            val root = Files.createTempDirectory("pictsumu-controller-recovery-")
            val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
            val images = Files.createDirectory(root.resolve("images"))
            val kept = Files.writeString(images.resolve("20260101-000000-1"), "retained")
            val stale = Files.writeString(images.resolve("20260101-000000-2"), "stale")
            DesktopInputLease.acquire(root) {}.close()
            if (valid) {
                testDesktopRender(cli).use { renderer ->
                    DesktopProjectRepository(
                        root,
                        renderer
                    ).save(ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, kept.toString())), emptyList()))
                }
            } else {
                Files.writeString(root.resolve("project.json"), "broken")
            }
            val controller = DesktopController(root, cli)
            try {
                SwingUtilities.invokeAndWait { controller.load() }
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (true) {
                    var finished = false
                    SwingUtilities.invokeAndWait { finished = controller.editor != null || controller.loadFailed }
                    if (finished) break
                    check(System.nanoTime() < deadline) { "load timed out" }
                    delay(10)
                }
                Files.exists(kept) shouldBe true
                Files.exists(stale) shouldBe !valid
                controller.loadFailed shouldBe !valid
            } finally {
                val closed = CountDownLatch(1)
                SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
                check(closed.await(10, TimeUnit.SECONDS))
                root.toFile().deleteRecursively()
            }
        }
    }
    "別 renderer が使用中の画像は削除を延期し終了後に自動回収する" {
        val root = Files.createTempDirectory("pictsumu-deferred-cleanup-")
        val cli = inputLeaseTestRenderer()
        val images = Files.createDirectory(root.resolve("images"))
        val image = Files.writeString(images.resolve("20260101-000000-1"), "image")
        val thumb = Files.writeString(images.resolve("${image.fileName}.thum"), "thumbnail")
        testDesktopRender(cli).use { renderer ->
            DesktopProjectRepository(
                root,
                renderer
            ).save(ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, image.toString())), emptyList()))
        }
        val controller = DesktopController(root, cli)
        var child: Process? = null
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        try {
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun await(test: () -> Boolean) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (!test()) {
                    check(System.nanoTime() < deadline) { "timed out" }
                    Thread.sleep(20)
                }
            }
            DesktopInputLease.acquire(root) { error("first marker creation must not recover") }.close()
            val marker = root.resolve(DesktopInputLease.MARKER)
            child = ProcessBuilder(
                cli.toString(), "--desktop-parent-pipe", "--desktop-request-stdin",
                "--desktop-input-lock", marker.toString(), "thumbnail", "-"
            ).start()
            val process = child
            awaitInputLock(marker, process)
            ui { controller.load() }
            await {
                var ready = false
                ui { ready = controller.editor != null }
                ready
            }
            ui { controller.picTsumuController.tableController.onRemoveImage(0, 0) }
            await {
                var removed = false
                ui { removed = controller.editor?.table?.cells?.isEmpty() == true }
                removed
            }
            Files.exists(image) shouldBe true
            Files.exists(thumb) shouldBe true
            controller.uiState.enqueue(QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(5, TimeUnit.SECONDS))
            process.outputStream.close()
            check(process.waitFor(5, TimeUnit.SECONDS))
            delay(1500)
            Files.exists(image) shouldBe true
            Files.exists(thumb) shouldBe true
            release.complete(Unit)
            await { !Files.exists(image) && !Files.exists(thumb) }
        } finally {
            release.complete(Unit)
            child?.destroyForcibly()
            child?.waitFor(5, TimeUnit.SECONDS)
            val closed = CountDownLatch(1)
            SwingUtilities.invokeAndWait { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "延期中に再参照された画像は再試行時に保持する" {
        val root = Files.createTempDirectory("pictsumu-cleanup-reference-")
        val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val image = Files.writeString(
            Files.createDirectory(root.resolve("images")).resolve("20260101-000000-1"),
            "image"
        )
        var allowed = false
        try {
            testDesktopRender(cli).use { renderer ->
                val repo = DesktopProjectRepository(root, renderer, cleanupGuard = { action ->
                    if (allowed) {
                        action()
                        true
                    } else {
                        false
                    }
                })
                val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, image.toString())), emptyList())
                repo.save(table)
                repo.removeAt(0, 0)
                Files.exists(image) shouldBe true
                repo.save(table)
                allowed = true
                repo.retryPendingCleanup() shouldBe true
                Files.exists(image) shouldBe true
            }
        } finally { root.toFile().deleteRecursively() }
    }
})

private fun inputLeaseTestRenderer(): Path {
    val defaultRenderer = if (System.getProperty("os.name").startsWith("Windows")) {
        "renderer/target/x86_64-pc-windows-gnu/release/pictsumu-renderer-cli.exe"
    } else {
        "renderer/target/debug/pictsumu-renderer-cli"
    }
    return System.getenv("PICTSUMU_ENGINE_CLI")?.let(Path::of)
        ?: Path.of(System.getProperty("pictsumu.test.root"), defaultRenderer)
}

private fun awaitInputLock(marker: Path, process: Process) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    FileChannel.open(marker, StandardOpenOption.READ, StandardOpenOption.WRITE).use { probe ->
        while (true) {
            val lock = probe.tryLock() ?: return
            lock.release()
            check(process.isAlive && System.nanoTime() < deadline) { "renderer did not obtain input lock" }
            Thread.sleep(10)
        }
    }
}
