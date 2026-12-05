@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopSaveCancelTest : FreeSpec({
    "immediate cancellation never records a failure or publishes an output" {
        val root = Files.createTempDirectory("pictsumu-save-cancel-")
        val app = koinApplication { modules(desktopPrefModule(root.resolve("prefs"), JvmLogPrinter())) }
        val db = app.koin.get<FailureDatabase>()
        val cli = root.resolve("unused-cli")
        val project = root.resolve("project")
        val output = Files.createDirectory(root.resolve("output"))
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
                        ),
                    ),
                    emptyList()
                )
            )
        }
        val controller = DesktopController(project, cli, failures = db)
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val deadline = System.nanoTime() + 10_000_000_000L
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
            until { controller.editor != null || controller.loadFailed }
            ui {
                controller.saveTestOutput(output.toString())
                controller.picTsumuController.operationController.onCancelSave()
            }
            until { !controller.desktopSaveController.saving }
            ui {
                controller.desktopSaveController.saveFailed shouldBe false
                controller.uiState.saveState.value shouldBe SaveState.Cancelled
            }
            Files.list(output).use { it.count() shouldBe 0 }
            runBlocking { db.failures().list() } shouldBe emptyList()
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            closed.await(10, TimeUnit.SECONDS) shouldBe true
            db.close()
            app.close()
            root.toFile().deleteRecursively()
        }
    }
})
