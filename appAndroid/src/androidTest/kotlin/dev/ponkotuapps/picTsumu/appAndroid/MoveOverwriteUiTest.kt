@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 単一セル移動の上書き確認と保存・復元を検証する。 */
internal class MoveOverwriteUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "画像の移動先が埋まっている場合は確認する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "move-overwrite-${System.nanoTime()}").apply { check(mkdir()) }
            val images = File(directory, "images").apply { check(mkdir()) }
            MainActivity.projectDirectoryOverride = directory
            try {
                fun image(name: String, color: Int): File {
                    val file = File(images, name)
                    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                    try {
                        for (output in listOf(file, File(file.path + ".thum"))) output.outputStream().use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally { bitmap.recycle() }
                    return file
                }
                val red = image("20260101-000000-1", Color.RED)
                val blue = image("20260101-000000-2", Color.BLUE)
                val size = ProjectTable.SourceSize(8, 8)
                val table = ProjectTable(
                    1,
                    2,
                    1,
                    listOf(
                        ProjectTable.Cell(0, 0, red.absolutePath, sourceSize = size),
                        ProjectTable.Cell(1, 0, blue.absolutePath, sourceSize = size)
                    ),
                    emptyList()
                )
                AndroidProjectStore(File(directory, "project.json")).save(table)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun awaitState(predicate: (MainActivity) -> Boolean) {
                        compose.waitUntil(15_000) {
                            var ready = false
                            scenario.onActivity { ready = predicate(it) }
                            ready
                        }
                    }
                    fun cell(row: Int, column: Int) = compose.onNode(hasCellPosition(row, column) and hasClickAction())
                    fun dialogClick(en: String, ja: String) {
                        compose.onNode(
                            (hasText(en) or hasText(ja)) and hasAnyAncestor(isDialog()) and hasClickAction()
                        ).performClick()
                    }
                    awaitState { it.loadedUiState?.let { state -> !state.isBusy && state.table == table } == true }
                    cell(1, 1).performClick()
                    dialogClick("Move", "移動")
                    cell(1, 2).performClick()
                    compose.onNodeWithTag("confirm-destination").performClick()
                    compose.onNode(isDialog()).assertExists()
                    dialogClick("Cancel", "キャンセル")
                    check(AndroidProjectRepository(directory).load() == table)
                    check(red.exists() && blue.exists() && File(blue.path + ".thum").exists())
                    cell(1, 2).performClick()
                    compose.onNodeWithTag("confirm-destination").performClick()
                    dialogClick("Move", "移動")
                    awaitState {
                        it.loadedUiState?.let { state ->
                            state.table.cells.singleOrNull()?.imageFile ==
                                red.absolutePath && !state.isBusy
                        } == true
                    }
                    val saved = AndroidProjectRepository(directory).load()
                    check(
                        saved.columns == 1 && saved.rows == 1 && saved.cells.single().let {
                            it.imageFile == red.absolutePath && it.x == 0 && it.y == 0
                        }
                    )
                    check(
                        red.isFile && File(red.path + ".thum").isFile && !blue.exists() && !File(blue.path + ".thum")
                            .exists()
                    )
                    scenario.recreate()
                    awaitState { it.loadedUiState?.table?.cells?.singleOrNull()?.imageFile == red.absolutePath }
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
