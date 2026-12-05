@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.net.Uri
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.ui.Screen
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** Downloads の ZIP を検証し、確認取消と復元を Compose UI で確認する。 */
internal class ArchiveUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "ダウンロード ZIP の確認取消と表の復元" {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val context = instrumentation.targetContext
            val root = File(context.cacheDir, "archive-ui-${System.nanoTime()}").apply { check(mkdir()) }
            val source = File(root, "source.png")
            instrumentation.context.assets.open(
                "input.png"
            ).use { input -> source.outputStream().use { input.copyTo(it) } }
            val sourceTable = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        source.absolutePath,
                        sourceSize = ProjectTable.SourceSize(2, 2)
                    )
                ),
                emptyList()
            )
            val archiveUri = Uri.parse(exportAndroidArchive(context, sourceTable, AppPref(PrefStoreMock())))
            val previousSettings = appPref.archiveSettings()
            MainActivity.projectDirectoryOverride = root
            try {
                val store = AndroidProjectStore(File(root, "project.json"))
                val images = File(root, "images").apply { check(mkdir()) }
                val oldImage = File(images, "20261119-123456-1").apply { source.copyTo(this) }
                val initial = ProjectTable(
                    1,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            oldImage.absolutePath,
                            sourceSize = ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList(),
                    ProjectTable.OutputSettings(nameTemplate = "keep-name")
                )
                store.save(initial)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(15_000) {
                        var ready = false
                        scenario.onActivity { ready = it.loadedUiState?.isBusy == false }
                        ready
                    }
                    scenario.onActivity {
                        it.viewModel.uiState.select(Screen.Advanced)
                        it.viewModel.advancedController.prepareArchive(archiveUri)
                    }
                    val dialog = hasAnyAncestor(isDialog()) and hasClickAction()
                    compose.waitUntil(20_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
                    scenario.recreate()
                    compose.waitUntil(20_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNode((hasText("Cancel") or hasText("キャンセル")) and dialog).performClick()
                    compose.waitUntil(10_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
                    check(store.load() == initial && oldImage.isFile)
                    scenario.onActivity { it.viewModel.advancedController.prepareArchive(archiveUri) }
                    compose.waitUntil(20_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNode(hasText("OK") and dialog).performClick()
                    compose.waitUntil(30_000) {
                        store.load()?.cells?.singleOrNull()?.let {
                            it.imageFile != oldImage.absolutePath && it.sourceSize == ProjectTable.SourceSize(2, 2)
                        } == true
                    }
                    compose.waitUntil(30_000) {
                        var ready = false
                        scenario.onActivity { ready = !it.viewModel.uiState.isBusy }
                        ready
                    }
                    val result = requireNotNull(store.load())
                    check(result.output.nameTemplate == "keep-name")
                    check(result.cells.single().imageFile != oldImage.absolutePath && !oldImage.exists())
                    check(File(result.cells.single().imageFile + ".thum").isFile)
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                appPref.restoreArchiveSettingsDurably(previousSettings)
                context.contentResolver.delete(archiveUri, null, null)
                root.deleteRecursively()
            }
        }
    }
}
