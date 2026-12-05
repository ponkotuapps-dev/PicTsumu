@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_in_use
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.util.runCleanupActions
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopTemporaryWorkTest : FreeSpec({
    "新しいデータ領域は非公開にし既存の権限は変更しない" {
        if ("posix" in java.nio.file.FileSystems.getDefault().supportedFileAttributeViews()) {
            val parent = Files.createTempDirectory("pictsumu-data-root-")
            try {
                val root = parent.resolve("new")
                ensureDesktopDataRoot(root)
                Files.getPosixFilePermissions(root) shouldBe
                    java.nio.file.attribute.PosixFilePermissions.fromString("rwx------")
                Files.setPosixFilePermissions(
                    root,
                    java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x")
                )
                ensureDesktopDataRoot(root)
                Files.getPosixFilePermissions(root) shouldBe
                    java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x")
            } finally { parent.toFile().deleteRecursively() }
        }
    }
    "出力記録は Windows で回収し他の OS では検査する" {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            val root = Files.createTempDirectory("pictsumu-output-command-")
            try {
                val fake = root.resolve("fake-renderer")
                Files.writeString(fake, "#!/bin/sh\nprintf '%s\\n' \"\$@\"\n")
                check(fake.toFile().setExecutable(true))
                testDesktopRender(fake, windows = true).use { renderer ->
                    val result = renderer.recoverOutputRecords(root).await()
                    result.exitCode shouldBe 0
                    result.log.contains("__recover-output-records") shouldBe true
                }
                testDesktopRender(fake, windows = false).use { renderer ->
                    val result = renderer.recoverOutputRecords(root).await()
                    result.exitCode shouldBe 0
                    result.log.contains("__inspect-output-records") shouldBe true
                }
            } finally {
                root.toFile().deleteRecursively()
            }
        }
    }
    "出力記録の検査失敗を通知しつつプレビューの回収を続ける" {
        val root = Files.createTempDirectory("pictsumu-output-inspect-")
        try {
            Files.writeString(root.resolve(".pictsumu-output-record-1-2-3.json"), "record")
            val preview = Files.createDirectory(root.resolve(".preview-1"))
            val attempted = mutableListOf<Path>()
            val failure = shouldThrow<java.io.IOException> {
                recoverDesktopTemporaryWork(root, {}, { attempted.add(it) }, {
                    throw java.io.IOException("unrecovered output")
                })
            }
            attempted shouldBe listOf(preview)
            failure.message!!.contains("unrecovered output") shouldBe true
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "取込み途中ファイルの一部が削除失敗しても他を回収する" {
        val root = Files.createTempDirectory("pictsumu-import-cleanup-")
        try {
            val images = Files.createDirectory(root.resolve("images"))
            val failed = Files.writeString(images.resolve(".import-fail.tmp"), "keep")
            val removed = Files.writeString(images.resolve(".import-ok.tmp"), "remove")
            val source = Files.writeString(images.resolve("source"), "original")
            val failure = shouldThrow<java.io.IOException> {
                deleteDesktopImportTemporaryFiles(root) { path ->
                    if (path == failed) throw java.io.IOException("injected failure")
                    Files.deleteIfExists(path)
                }
            }
            Files.readString(failed) shouldBe "keep"
            Files.exists(removed) shouldBe false
            Files.readString(source) shouldBe "original"
            failure.message!!.contains(failed.toString()) shouldBe true
            failure.message!!.contains("injected failure") shouldBe true
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "描画領域の回収が失敗しても取込み途中ファイルを回収する" {
        val root = Files.createTempDirectory("pictsumu-cleanup-actions-")
        try {
            val file = Files.writeString(root.resolve(".import-test.tmp"), "partial")
            val failure = shouldThrow<java.io.IOException> {
                runCleanupActions(
                    listOf(
                        { throw java.io.IOException("render cleanup failed") },
                        { Files.delete(file) },
                        { throw java.io.IOException("another cleanup failed") },
                    ),
                )
            }
            Files.exists(file) shouldBe false
            failure.message!!.contains("render cleanup failed") shouldBe true
            failure.message!!.contains("another cleanup failed") shouldBe true
            failure.suppressed.size shouldBe 2
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "一部の回収が失敗しても独立した領域を処理して失敗をまとめる" {
        val root = Files.createTempDirectory("pictsumu-recovery-errors-")
        try {
            Files.createDirectory(root.resolve(".pictsumu-render-test.tmp"))
            val first = Files.createDirectory(root.resolve(".preview-1"))
            val second = Files.createDirectory(root.resolve(".preview-2"))
            val attempted = mutableSetOf<Path>()
            val failure = shouldThrow<java.io.IOException> {
                recoverDesktopTemporaryWork(root, { throw java.io.IOException("render failure") }, {
                    attempted.add(it)
                    if (it == first) throw java.io.IOException("preview failure")
                })
            }
            attempted shouldBe setOf(first, second)
            failure.message!!.contains("render failure") shouldBe true
            failure.message!!.contains("preview failure") shouldBe true
            failure.suppressed.size shouldBe 2
        } finally {
            root.toFile().deleteRecursively()
        }
    }
    "作業領域の確認は共通キューの先行処理を待ち受付時に busy になる" {
        val root = Files.createTempDirectory("pictsumu-temp-queue-")
        val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val controller = DesktopController(root, cli)
        val entered = CountDownLatch(1)
        val release = CompletableDeferred<Unit>()
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun await(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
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
            await { controller.editor != null }
            controller.uiState.enqueue(QueueItemType.OTHER) {
                entered.countDown()
                release.await()
            }
            check(entered.await(10, TimeUnit.SECONDS))
            ui {
                controller.picTsumuController.settingsController.inspectTemporaryWork(false)
                controller.uiState.busyReason shouldBe BusyReason.TEMPORARY_WORK
                controller.uiState.temporaryWorkBytes shouldBe null
            }
            release.complete(Unit)
            await { controller.uiState.temporaryWorkBytes != null && !controller.uiState.isBusy }
            controller.uiState.temporaryWorkBytes shouldBe 0L
        } finally {
            release.complete(Unit)
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
    "作業領域の容量と安全な回収を確認する" {
        val root = Files.createTempDirectory("pictsumu-temp-work-")
        val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val controller = DesktopController(root, cli)
        var active: DesktopPreviewWork? = null
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun await(condition: () -> Boolean) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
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
            await { controller.editor != null }
            val stale = Files.createDirectory(root.resolve(".preview-123"))
            Files.writeString(stale.resolve("owner.lock"), "PicTsumu Desktop preview v1\n")
            Files.writeString(stale.resolve("preview.webp"), "stale")
            val unknown = Files.createDirectory(root.resolve(".preview-456"))
            Files.writeString(unknown.resolve("unknown"), "unknown")
            val external = Files.writeString(root.resolve("outside"), "outside")
            runCatching { Files.createSymbolicLink(unknown.resolve("link"), external) }
            val managed = Files.createDirectory(root.resolve("images"))
            Files.writeString(managed.resolve("source"), "managed source")
            val importTemp = Files.writeString(managed.resolve(".import-123.tmp"), "partial")
            active = DesktopPreviewWork.create(root)
            Files.writeString(active.directory.resolve("preview.webp"), "active")
            val expected = desktopTemporaryWorkBytes(root)
            expected shouldBe 81L
            ui { controller.picTsumuController.settingsController.inspectTemporaryWork(false) }
            await { controller.uiState.temporaryWorkBytes != null && controller.editor?.isBusy == false }
            ui {
                controller.uiState.temporaryWorkBytes shouldBe expected
                controller.picTsumuController.settingsController.inspectTemporaryWork(true)
            }
            await { controller.editor?.isBusy == false }
            Files.exists(stale) shouldBe false
            Files.exists(unknown.resolve("unknown")) shouldBe true
            Files.readString(external) shouldBe "outside"
            Files.exists(managed.resolve("source")) shouldBe true
            Files.exists(importTemp) shouldBe false
            Files.exists(active.directory.resolve("preview.webp")) shouldBe true
            ui { controller.uiState.temporaryWorkBytes shouldBe 41L }
        } finally {
            active?.close()
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            root.toFile().deleteRecursively()
        }
    }
    "別 renderer が入力を保持中は取込み途中ファイルを削除しない" {
        if (System.getProperty("os.name").startsWith("Linux")) {
            val root = Files.createTempDirectory("pictsumu-temp-busy-")
            val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
            val controller = DesktopController(root, cli)
            var child: Process? = null
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun await(condition: () -> Boolean) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (true) {
                    var done = false
                    ui { done = condition() }
                    if (done) return
                    check(System.nanoTime() < deadline)
                    Thread.sleep(10)
                }
            }
            try {
                ui { controller.load() }
                await { controller.editor != null }
                val temp = Files.writeString(
                    Files.createDirectory(root.resolve("images")).resolve(".import-test.tmp"),
                    "busy"
                )
                val marker = root.resolve(DesktopInputLease.MARKER)
                child = ProcessBuilder(
                    cli.toString(), "--desktop-parent-pipe", "--desktop-request-stdin",
                    "--desktop-input-lock", marker.toString(), "thumbnail", "-"
                ).start()
                val process = child
                val inode = Files.getAttribute(marker, "unix:ino").toString()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (Files.readAllLines(Path.of("/proc/locks")).none { line ->
                        val parts = line.trim().split(Regex("\\s+"))
                        parts.size >= 6 && parts[1] == "POSIX" && parts[4] == process.pid().toString() && parts[5]
                            .substringAfterLast(':') == inode
                    }
                ) {
                    check(process.isAlive && System.nanoTime() < deadline)
                    delay(10)
                }
                ui { controller.picTsumuController.settingsController.inspectTemporaryWork(true) }
                await { controller.editor?.isBusy == false && controller.error != null }
                Files.exists(temp) shouldBe true
                process.outputStream.close()
                check(process.waitFor(5, TimeUnit.SECONDS))
                ui {
                    controller.picTsumuController.dialogController.onDismissError()
                    controller.picTsumuController.settingsController.inspectTemporaryWork(true)
                }
                await { controller.editor?.isBusy == false }
                Files.exists(temp) shouldBe false
            } finally {
                child?.destroyForcibly()
                child?.waitFor(5, TimeUnit.SECONDS)
                val closed = CountDownLatch(1)
                ui { controller.close { closed.countDown() } }
                check(closed.await(10, TimeUnit.SECONDS))
                root.toFile().deleteRecursively()
            }
        }
    }
    "回収失敗と他プロセスによる延期の両方を通知する" {
        if (System.getProperty("os.name").startsWith("Linux")) {
            val root = Files.createTempDirectory("pictsumu-recovery-conflict-")
            val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
            val fake = Files.writeString(
                root.resolve("fake-renderer"),
                "#!/bin/sh\necho injected-preview-failure >&2\nexit 1\n"
            )
            check(fake.toFile().setExecutable(true))
            val controller = DesktopController(root, fake)
            var child: Process? = null
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun await(condition: () -> Boolean) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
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
                await { controller.editor != null }
                Files.createDirectory(root.resolve(".preview-1"))
                val images = Files.createDirectories(root.resolve("images"))
                val temp = Files.writeString(images.resolve(".import-test.tmp"), "partial")
                val marker = root.resolve(DesktopInputLease.MARKER)
                child = ProcessBuilder(
                    cli.toString(), "--desktop-parent-pipe", "--desktop-request-stdin",
                    "--desktop-input-lock", marker.toString(), "thumbnail", "-"
                ).start()
                val process = child
                val inode = Files.getAttribute(marker, "unix:ino").toString()
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (Files.readAllLines(Path.of("/proc/locks")).none { line ->
                        val parts = line.trim().split(Regex("\\s+"))
                        parts.size >= 6 && parts[1] == "POSIX" && parts[4] == process.pid().toString() && parts[5]
                            .substringAfterLast(':') == inode
                    }
                ) {
                    check(process.isAlive && System.nanoTime() < deadline)
                    delay(10)
                }
                ui { controller.picTsumuController.settingsController.inspectTemporaryWork(true) }
                await { controller.editor?.isBusy == false && controller.error != null }
                ui {
                    controller.error!!.contains("injected-preview-failure") shouldBe true
                    controller.error!!.contains(runBlocking { getString(Res.string.temporary_work_in_use) }) shouldBe
                        true
                }
                Files.readString(temp) shouldBe "partial"
                process.outputStream.close()
                check(process.waitFor(5, TimeUnit.SECONDS))
                ui {
                    controller.picTsumuController.dialogController.onDismissError()
                    controller.picTsumuController.settingsController.inspectTemporaryWork(true)
                }
                await { controller.editor?.isBusy == false && controller.error != null }
                Files.exists(temp) shouldBe false
                ui { controller.error!!.contains("injected-preview-failure") shouldBe true }
            } finally {
                child?.destroyForcibly()
                child?.waitFor(5, TimeUnit.SECONDS)
                val closed = CountDownLatch(1)
                ui { controller.close { closed.countDown() } }
                check(closed.await(10, TimeUnit.SECONDS))
                root.toFile().deleteRecursively()
            }
        }
    }
})
