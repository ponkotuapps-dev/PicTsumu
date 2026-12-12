@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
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

/** セル移動時の上書き確認、取消と保存結果を確認する。 */
internal class MergedMoveUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "結合セルの画像だけを移動し上書き先の隣を保持する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "move-ui-${System.nanoTime()}").apply { check(mkdir()) }
            val images = File(directory, "images").apply { check(mkdir()) }
            MainActivity.projectDirectoryOverride = directory
            try {
                fun image(index: Int, color: Int): File {
                    val file = File(images, "20260101-000000-$index")
                    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                    try {
                        for (target in listOf(
                            file,
                            File(file.path + ".thum")
                        )) target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    } finally { bitmap.recycle() }
                    return file
                }
                val red = image(1, Color.RED)
                val green = image(2, Color.GREEN)
                val magenta = image(3, Color.MAGENTA)
                val size = ProjectTable.SourceSize(8, 8)
                fun cell(x: Int, y: Int, file: File) = ProjectTable.Cell(x, y, file.absolutePath, sourceSize = size)
                val original = ProjectTable(
                    1,
                    2,
                    2,
                    listOf(cell(0, 0, red), cell(0, 1, green), cell(1, 1, magenta)),
                    listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)))
                )
                AndroidProjectStore(File(directory, "project.json")).save(original)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun click(en: String, ja: String) {
                        compose.onNode(
                            (hasText(en) or hasText(ja) or hasContentDescription(en) or hasContentDescription(ja)) and
                                hasClickAction()
                        ).performClick()
                    }
                    fun dialogClick(en: String, ja: String) {
                        compose.onNode(
                            (hasText(en) or hasText(ja)) and hasAnyAncestor(isDialog()) and hasClickAction()
                        ).performClick()
                    }
                    fun tapCell(row: Int, column: Int) {
                        compose.onNode(hasCellPosition(row, column) and hasClickAction()).performClick()
                    }
                    fun awaitState(predicate: (MainActivity) -> Boolean) {
                        compose.waitUntil(
                            15_000
                        ) {
                            var ready = false
                            scenario.onActivity { ready = predicate(it) }
                            ready
                        }
                    }
                    awaitState { it.loadedUiState?.let { state -> !state.isBusy && state.table == original } == true }
                    click("Select cells", "セルを選択")
                    tapCell(1, 1)
                    awaitState {
                        it.loadedUiState?.selectedCells == setOf(
                            ProjectTable.Point(0, 0),
                            ProjectTable.Point(
                                1,
                                0
                            )
                        )
                    }
                    click("Selection actions", "選択したセルの操作")
                    click("Move", "移動")
                    tapCell(2, 1)
                    compose.onNodeWithTag("confirm-destination").performClick()
                    compose.onNode(isDialog()).assertExists()
                    dialogClick("Cancel", "キャンセル")
                    check(AndroidProjectRepository(directory).load() == original)
                    check(listOf(red, green, magenta).all(File::isFile))
                    tapCell(2, 1)
                    compose.onNodeWithTag("confirm-destination").performClick()
                    dialogClick("Move", "移動")
                    awaitState {
                        it.loadedUiState?.let { state ->
                            state.table.revision > original.revision &&
                                !state.isBusy
                        } == true
                    }
                    val saved = AndroidProjectRepository(directory).load()
                    check(saved.columns == 2 && saved.rows == 2)
                    check(saved.cells.toSet() == setOf(cell(0, 1, red), cell(1, 1, magenta)))
                    check(saved.merges.single() == ProjectTable.Merge(0, 0, 1, 0, null))
                    check(red.isFile && !green.exists() && magenta.isFile)
                    check(!File(green.path + ".thum").exists() && File(magenta.path + ".thum").isFile)
                    scenario.recreate()
                    awaitState { it.loadedUiState?.table == saved }
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
