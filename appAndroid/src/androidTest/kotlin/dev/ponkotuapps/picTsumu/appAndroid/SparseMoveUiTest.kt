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
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.util.koin
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** セル移動時の上書き確認、取消と保存結果を確認する。 */
internal class SparseMoveUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "飛び地選択を移動し隙間の画像を保持して上書きを確認する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "move-ui-${System.nanoTime()}").apply { check(mkdir()) }
            val images = File(directory, "images").apply { check(mkdir()) }
            MainActivity.projectDirectoryOverride = directory
            try {
                fun image(index: Int, color: Int): File {
                    val file = File(images, "20260101-000000-$index")
                    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                    try {
                        for (target in listOf(file, File(file.path + ".thum"))) target.outputStream().use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally { bitmap.recycle() }
                    return file
                }
                val red = image(1, Color.RED)
                val blue = image(2, Color.BLUE)
                val green = image(3, Color.GREEN)
                val magenta = image(4, Color.MAGENTA)
                val yellow = image(5, Color.YELLOW)
                val size = ProjectTable.SourceSize(8, 8)
                fun cell(x: Int, y: Int, file: File) = ProjectTable.Cell(x, y, file.absolutePath, sourceSize = size)
                val original =
                    ProjectTable(
                        1,
                        3,
                        2,
                        listOf(
                            cell(0, 0, red),
                            cell(2, 0, blue),
                            cell(0, 1, green),
                            cell(1, 1, magenta),
                            cell(2, 1, yellow)
                        ),
                        emptyList()
                    )
                AndroidProjectStore(File(directory, "project.json")).save(original)
                // This suite switches between isolated test projects within one
                // process. Wait for the previous project's queued work to release
                // its reservation before MainActivity attempts the next load.
                val shared = koin.get<PicTsumuUiState>()
                try { compose.waitUntil(15_000) { !shared.isBusy } } catch (failure: Exception) {
                    throw IllegalStateException("Previous test project is still busy: ${shared.busyReason}", failure)
                }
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
                        compose.waitUntil(15_000) {
                            var ready = false
                            scenario.onActivity { ready = predicate(it) }
                            ready
                        }
                    }
                    try {
                        awaitState {
                            it.loadedUiState?.let { state -> !state.isBusy && state.table == original } ==
                                true
                        }
                    } catch (
                        failure: Exception
                    ) {
                        throw IllegalStateException(
                            "Initial project not loaded: status=${shared.loadStatus}, busy=${shared.busyReason}," +
                                " table=${shared.table}, expected=$original",
                            failure
                        )
                    }
                    click("Select cells", "セルを選択")
                    tapCell(1, 1)
                    tapCell(1, 3)
                    awaitState {
                        it.loadedUiState?.selectedCells == setOf(
                            ProjectTable.Point(0, 0),
                            ProjectTable.Point(
                                2,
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
                    check(listOf(red, blue, green, magenta, yellow).all(File::isFile))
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
                    check(saved.columns == 3 && saved.rows == 1)
                    check(
                        saved.cells.associate {
                            it.imageFile to (it.x to it.y)
                        } == mapOf(
                            red.absolutePath to (0 to 0), magenta.absolutePath to (1 to 0),
                            blue.absolutePath to (2 to 0)
                        )
                    )
                    check(listOf(red, blue, magenta).all(File::isFile) && !green.exists() && !yellow.exists())
                    check(!File(green.path + ".thum").exists() && !File(yellow.path + ".thum").exists())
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
