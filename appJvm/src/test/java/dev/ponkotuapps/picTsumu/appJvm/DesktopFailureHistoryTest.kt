@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

internal class DesktopFailureHistoryTest : FreeSpec({
    "save failure is recorded in the database" {
        val root = Files.createTempDirectory("pictsumu-failure-")
        val app = koinApplication { modules(desktopPrefModule(root.resolve("prefs"), JvmLogPrinter())) }
        val db = app.koin.get<FailureDatabase>()
        val cli = root.resolve("unused-cli")
        val project = root.resolve("project")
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
            ui { controller.outputController.save(root.resolve("missing-output-directory").toString()) }
            until { controller.editor?.isBusy == false }
            val failures = runBlocking { db.failures().list() }
            failures.size shouldBe 1
            (failures.single().timestampMillis > 0) shouldBe true
            failures.single().errorDetail.contains("IllegalArgumentException") shouldBe true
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
