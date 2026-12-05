@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities

/** Desktop のキュー経由で ZIP の検証・取消・復元・出力を確認する。 */
internal class DesktopArchiveControllerTest : FreeSpec({
    "確認取消では元の表を保持し、確定後に復元とエクスポートを行う" {
        val root = Files.createTempDirectory("pictsumu-archive-controller-")
        val cli = Path.of(System.getProperty("pictsumu.test.root"), "renderer/target/debug/pictsumu-renderer-cli")
        val source = Path.of(System.getProperty("pictsumu.test.root"), "appAndroid/src/androidTest/assets/input.png")
        val pref = AppPref(PrefStoreMock())
        val controller = DesktopController(
            root.resolve("project"),
            cli,
            pref,
        )
        val advanced = controller.picTsumuController.advancedController as DesktopAdvancedController
        val archive = root.resolve("input.zip")
        val sourceTable = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    source.toString(),
                    sourceSize = ProjectTable.SourceSize(2, 2)
                )
            ),
            emptyList()
        )
        Files.newOutputStream(archive).use { ArchiveIO.export(it, sourceTable, pref.archiveSettings()) }
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun until(condition: () -> Boolean) {
            val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(25)
            while (!condition()) {
                check(System.nanoTime() < end) { "archive operation timed out: ${controller.error}" }
                Thread.sleep(20)
            }
        }
        try {
            ui { controller.load() }
            until { controller.editor != null }
            ui { controller.desktopTableController.importImage(source, 0, 0) }
            until { controller.editor?.isBusy == false && controller.editor?.table?.cells?.size == 1 }
            val original = controller.uiState.table.detached()
            ui { advanced.prepareArchive(archive) }
            until { controller.uiState.archive.value.pending != null && !controller.uiState.isBusy }
            ui { advanced.dismissArchive() }
            until { controller.uiState.archive.value.pending == null }
            controller.uiState.table shouldBe original
            ui { advanced.prepareArchive(archive) }
            until { controller.uiState.archive.value.pending != null && !controller.uiState.isBusy }
            ui { advanced.confirmArchive() }
            until {
                !controller.uiState.isBusy && controller.uiState.table.cells.singleOrNull()?.imageFile !=
                    original.cells.single().imageFile
            }
            controller.uiState.table.cells.single().sourceSize shouldBe ProjectTable.SourceSize(2, 2)
            val downloads = root.resolve("downloads").also(Files::createDirectory)
            ui { advanced.exportArchive { downloads } }
            until { controller.uiState.archive.value.message != null && !controller.uiState.isBusy }
            val exported = Path.of(requireNotNull(controller.uiState.archive.value.message))
            check(exported.parent == downloads && exported.fileName.toString().endsWith(".zip"))
            val extracted = root.resolve("extract").also(Files::createDirectory)
            ArchiveIO.extract(exported.toFile(), extracted.toFile()).cells.size shouldBe 1
        } finally {
            val closed = CountDownLatch(1)
            ui { controller.close { closed.countDown() } }
            check(closed.await(10, TimeUnit.SECONDS))
            runBlocking { controller.uiState.closeQueue() }
            root.toFile().deleteRecursively()
        }
    }
})
