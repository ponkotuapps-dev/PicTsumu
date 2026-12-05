@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopSaveFailureRaceTest : FreeSpec({
    "中止要求後に renderer が失敗した場合はログを失敗理由に残す" {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            val root = Files.createTempDirectory("pictsumu-save-render-failure-")
            val app = koinApplication { modules(desktopPrefModule(root.resolve("prefs"), JvmLogPrinter())) }
            val db = app.koin.get<FailureDatabase>()
            val project = root.resolve("project")
            val cli = root.resolve("renderer")
            val started = root.resolve("started")
            Files.writeString(
                cli,
                "#!/bin/sh\ntrap 'echo injected-render-failure >&2; exit 1' TERM\ntouch '$started'\nwhile :; do " +
                    "sleep 0.1; done\n"
            )
            check(cli.toFile().setExecutable(true))
            testDesktopRender(cli).use { renderer ->
                DesktopProjectRepository(project, renderer).save(
                    ProjectTable(
                        0,
                        1,
                        1,
                        listOf(
                            ProjectTable.Cell(
                                0,
                                0,
                                root.resolve("input.png").toString(),
                                sourceSize = ProjectTable.SourceSize(2, 2)
                            )
                        ),
                        emptyList()
                    )
                )
            }
            val controller = DesktopController(
                project,
                cli,
                failures = db,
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
                ui { controller.saveTestOutput(root.toString()) }
                await { Files.exists(started) }
                ui { controller.picTsumuController.operationController.onCancelSave() }
                await { !controller.uiState.isBusy }
                val result = controller.uiState.saveState.value as SaveState.Failed
                result.message.contains("injected-render-failure") shouldBe true
                val failures = runBlocking { db.failures().list() }
                failures.size shouldBe 1
                failures.single().errorDetail.contains("injected-render-failure") shouldBe true
            } finally {
                val closed = CountDownLatch(1)
                ui { controller.close { closed.countDown() } }
                check(closed.await(10, TimeUnit.SECONDS))
                db.close()
                app.close()
                root.toFile().deleteRecursively()
            }
        }
    }
    "保存失敗の後に中止を要求しても失敗と履歴を保持する" {
        val root = Files.createTempDirectory("pictsumu-save-failure-race-")
        val app = koinApplication { modules(desktopPrefModule(root.resolve("prefs"), JvmLogPrinter())) }
        val db = app.koin.get<FailureDatabase>()
        val project = root.resolve("project")
        val cli = root.resolve("unused-cli")
        testDesktopRender(cli).use { renderer ->
            DesktopProjectRepository(project, renderer).save(
                ProjectTable(
                    0,
                    1,
                    1,
                    listOf(ProjectTable.Cell(0, 0, root.resolve("input.png").toString())),
                    emptyList()
                )
            )
        }
        val controller = DesktopController(project, cli, failures = db)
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
                                if (category == "OperationFailure" && ex is IllegalArgumentException) {
                                    controller.picTsumuController.operationController.onCancelSave()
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
            ui { controller.saveTestOutput(root.resolve("missing-output-directory").toString()) }
            check(requested.await(10, TimeUnit.SECONDS)) { "failure was not logged" }
            while (controller.uiState.isBusy) {
                check(System.nanoTime() < deadline) { "save timed out" }
                delay(10)
            }
            (controller.uiState.saveState.value is SaveState.Failed) shouldBe true
            val failures = runBlocking { db.failures().list() }
            failures.size shouldBe 1
            failures.single().errorDetail.contains("IllegalArgumentException") shouldBe true
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            db.close()
            app.close()
            stopKoin()
            root.toFile().deleteRecursively()
        }
    }
})
