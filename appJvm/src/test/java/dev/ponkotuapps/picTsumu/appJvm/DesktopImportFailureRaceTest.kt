@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopImportFailureRaceTest : FreeSpec({
    "取込み失敗後の中止要求でもエラーを表示し表を保つ" {
        val root = Files.createTempDirectory("pictsumu-import-race-")
        val controller = DesktopController(
            root,
            root.resolve("unused-cli"),
        )
        val requested = CountDownLatch(1)
        startKoin {
            modules(
                module {
                    single<LogTag.Printer> {
                        object : LogTag.Printer {
                            override fun log(
                                tag: String,
                                category: String,
                                lv: LogTag.LogLv,
                                ex: Throwable?,
                                message: String?
                            ) {
                                if (category == "OperationFailure" && ex is NoSuchFileException) {
                                    controller.picTsumuController.operationController.onCancelImport()
                                    requested.countDown()
                                }
                            }
                        }
                    }
                }
            )
        }
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        try {
            ui { controller.load() }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
            while (controller.editor == null) {
                check(System.nanoTime() < deadline) { "load timed out" }
                delay(10)
            }
            ui { controller.desktopTableController.importImage(root.resolve("missing.png"), 0, 0) }
            check(requested.await(10, TimeUnit.SECONDS)) { "failure was not logged" }
            while (controller.uiState.isBusy) {
                check(System.nanoTime() < deadline) { "import timed out" }
                delay(10)
            }
            ui {
                (controller.error != null) shouldBe true
                controller.uiState.table.cells.isEmpty() shouldBe true
            }
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            stopKoin()
            root.toFile().deleteRecursively()
        }
    }
    "renderer が中止要求後に失敗コードを返した場合は失敗を表示する" {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            val root = Files.createTempDirectory("pictsumu-thumbnail-failure-race-")
            val started = root.resolve("started")
            val cli = root.resolve("renderer")
            val source = root.resolve("image.png")
            Files.write(source, byteArrayOf(1, 2, 3))
            Files.writeString(cli, "#!/bin/sh\ntrap 'exit 1' TERM\ntouch '$started'\nwhile :; do sleep 0.1; done\n")
            check(cli.toFile().setExecutable(true))
            val controller = DesktopController(
                root.resolve("project"),
                cli,
            )
            fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
            fun await(predicate: () -> Boolean) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (!predicate()) {
                    check(System.nanoTime() < deadline) { "operation timed out" }
                    Thread.sleep(10)
                }
            }
            try {
                ui { controller.load() }
                await { controller.editor != null }
                ui { controller.desktopTableController.importImage(source, 0, 0) }
                await { Files.exists(started) }
                ui { controller.picTsumuController.operationController.onCancelImport() }
                await { !controller.uiState.isBusy }
                ui {
                    (controller.error != null) shouldBe true
                    controller.uiState.table.cells.isEmpty() shouldBe true
                }
                Files.readAllBytes(source).toList() shouldBe listOf<Byte>(1, 2, 3)
            } finally {
                val closed = CountDownLatch(1)
                ui { controller.close { closed.countDown() } }
                check(closed.await(10, TimeUnit.SECONDS))
                root.toFile().deleteRecursively()
            }
        }
    }
})
