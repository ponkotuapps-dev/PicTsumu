@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 行列設定ボタンでの行・列編集と処理中の編集禁止を確認する。 */
internal class GridEditingUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "行列設定ボタンで行列を挿入し空行列を削除して保存する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "grid-ui-${System.nanoTime()}").apply { check(mkdir()) }
            MainActivity.projectDirectoryOverride = directory
            try {
                fun image(name: String, color: Int): String {
                    val file = File(directory, name)
                    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                    try {
                        for (output in listOf(
                            file,
                            File(file.path + ".thum")
                        )) output.outputStream().use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally { bitmap.recycle() }
                    return file.absolutePath
                }
                val red = image("red.png", Color.RED)
                val blue = image("blue.png", Color.BLUE)
                val size = ProjectTable.SourceSize(8, 8)
                AndroidProjectStore(File(directory, "project.json")).save(
                    ProjectTable(
                        1,
                        2,
                        2,
                        listOf(
                            ProjectTable.Cell(0, 0, red, sourceSize = size),
                            ProjectTable.Cell(1, 1, blue, sourceSize = size)
                        ),
                        emptyList()
                    )
                )
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    fun awaitState(predicate: (MainActivity) -> Boolean) {
                        compose.waitUntil(
                            60_000
                        ) {
                            var ready = false
                            scenario.onActivity { ready = predicate(it) }
                            ready
                        }
                    }
                    fun axis(
                        row: Boolean,
                        index: Int
                    ) = compose.onAllNodes(hasTestTag("axis-${if (row) "row" else "column"}-$index"))[0]
                    fun menu(en: String, ja: String) = compose.onNode(
                        (hasText(en) or hasText(ja)) and hasAnyAncestor(isDialog()) and hasClickAction()
                    )
                    fun expect(rows: Int, columns: Int, blueX: Int, blueY: Int) {
                        awaitState {
                            it.loadedUiState?.table?.let { table ->
                                table.rows == rows && table.columns == columns &&
                                    table.cells.any { c -> c.imageFile == blue && c.x == blueX && c.y == blueY }
                            } == true
                        }
                        val saved = AndroidProjectRepository(directory).load()
                        check(
                            saved.rows == rows && saved.columns == columns && saved.cells.any {
                                it.imageFile == blue && it.x == blueX && it.y == blueY
                            }
                        )
                        check(
                            saved.cells.size == 2 && saved.cells.any { it.imageFile == red && it.x == 0 && it.y == 0 }
                        )
                        check(File(red).isFile && File(blue).isFile)
                    }
                    awaitState {
                        it.loadedUiState?.let { state ->
                            !state.isBusy && state.table.cells.map { c -> c.imageFile }
                                .toSet() == setOf(red, blue)
                        } == true
                    }
                    axis(true, 0).performClick()
                    val insertRow = menu("Insert row below", "下に行を追加")
                    insertRow.assertIsEnabled()
                    scenario.onActivity { it.viewModel.uiState.updateBusyReason(BusyReason.EDITING_TABLE) }
                    insertRow.assertIsNotEnabled()
                    scenario.onActivity { it.viewModel.uiState.clearBusyReason(BusyReason.EDITING_TABLE) }
                    insertRow.assertIsEnabled()
                    insertRow.performScrollTo().performClick()
                    expect(3, 2, 1, 2)
                    axis(true, 1).performClick()
                    menu("Delete row", "行を削除").performScrollTo().performClick()
                    expect(2, 2, 1, 1)
                    axis(false, 0).performClick()
                    menu("Insert column right", "右に列を追加").performScrollTo().performClick()
                    expect(2, 3, 2, 1)
                    axis(false, 1).performClick()
                    menu("Delete column", "列を削除").performScrollTo().performClick()
                    expect(2, 2, 1, 1)
                    scenario.recreate()
                    expect(2, 2, 1, 1)
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
