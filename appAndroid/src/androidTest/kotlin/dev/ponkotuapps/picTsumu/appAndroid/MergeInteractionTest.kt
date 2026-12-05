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
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 結合・解除・複数削除・表初期化の確認と取消を検証する。 */
internal class MergeInteractionTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "選択した画像の連結・削除と表の初期化を確認する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "merge-ui-${System.nanoTime()}").apply { check(mkdir()) }
            MainActivity.projectDirectoryOverride = directory
            try {
                fun image(name: String, color: Int): String {
                    val file = File(directory, name)
                    val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                    try {
                        for (output in listOf(file, File(file.path + ".thum"))) output.outputStream().use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally { bitmap.recycle() }
                    return file.absolutePath
                }
                val red = image("red.png", Color.RED)
                val blue = image("blue.png", Color.BLUE)
                val green = image("green.png", Color.GREEN)
                val size = ProjectTable.SourceSize(8, 8)
                AndroidProjectStore(File(directory, "project.json")).save(
                    ProjectTable(
                        1,
                        2,
                        2,
                        listOf(
                            ProjectTable.Cell(0, 0, red, sourceSize = size),
                            ProjectTable.Cell(1, 0, blue, sourceSize = size),
                            ProjectTable.Cell(0, 1, green, sourceSize = size)
                        ),
                        emptyList(),
                        output = ProjectTable.OutputSettings(nameTemplate = "reset-check")
                    )
                )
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
                    fun cell(row: Int, column: Int) {
                        compose.onNode(hasCellPosition(row, column) and hasClickAction()).performClick()
                    }
                    fun awaitState(predicate: (MainActivity) -> Boolean) {
                        compose.waitUntil(15_000) {
                            var ready = false
                            scenario.onActivity { ready = predicate(it) }
                            ready
                        }
                    }
                    awaitState { activity ->
                        activity.loadedUiState?.let {
                            !it.isBusy && it.table.cells.map { cell -> cell.imageFile }.toSet() == setOf(
                                red, blue,
                                green
                            )
                        } == true
                    }
                    click("Select cells", "セルを選択")
                    cell(1, 1)
                    cell(1, 2)
                    cell(2, 1)
                    awaitState { it.loadedUiState?.selectedCells?.size == 3 }
                    click("Selection actions", "選択したセルの操作")
                    click("Merge", "連結")
                    compose.onNode(isDialog()).assertExists()
                    dialogClick("Close", "閉じる")
                    scenario.onActivity {
                        check(
                            it.loadedUiState?.table?.merges?.isEmpty() == true &&
                                it.loadedUiState?.table?.cells?.size ==
                                3
                        )
                    }
                    cell(2, 1)
                    awaitState { it.loadedUiState?.selectedCells?.size == 2 }
                    click("Selection actions", "選択したセルの操作")
                    click("Merge", "連結")
                    dialogClick("Cancel", "キャンセル")
                    scenario.onActivity {
                        check(
                            it.loadedUiState?.table?.merges?.isEmpty() == true &&
                                it.loadedUiState?.table?.cells?.size ==
                                3
                        )
                    }
                    click("Selection actions", "選択したセルの操作")
                    click("Merge", "連結")
                    dialogClick("Merge", "連結")
                    awaitState {
                        it.loadedUiState?.table?.let { table ->
                            table.merges.size == 1 && table.cells.size ==
                                2
                        } == true
                    }
                    val saved = AndroidProjectRepository(directory).load()
                    check(saved.merges.size == 1 && saved.cells.map { it.imageFile }.toSet() == setOf(red, green))
                    cell(1, 1)
                    dialogClick("Unmerge", "連結解除")
                    awaitState {
                        it.loadedUiState?.table?.let { table ->
                            table.merges.isEmpty() && table.cells.size ==
                                2
                        } == true
                    }
                    check(AndroidProjectRepository(directory).load().merges.isEmpty())
                    click("Select cells", "セルを選択")
                    cell(2, 1)
                    awaitState { it.loadedUiState?.selectedCells?.size == 1 }
                    click("Selection actions", "選択したセルの操作")
                    click("Remove", "削除")
                    dialogClick("Cancel", "キャンセル")
                    scenario.onActivity { check(it.loadedUiState?.table?.cells?.size == 2) }
                    click("Selection actions", "選択したセルの操作")
                    click("Remove", "削除")
                    dialogClick("Remove", "削除")
                    awaitState { it.loadedUiState?.table?.cells?.size == 1 }
                    check(AndroidProjectRepository(directory).load().cells.single().imageFile == red)
                    click("Reset table", "表を初期化")
                    dialogClick("Cancel", "キャンセル")
                    scenario.onActivity { check(it.loadedUiState?.table?.cells?.size == 1) }
                    click("Reset table", "表を初期化")
                    dialogClick("Reset table", "表を初期化")
                    awaitState { it.loadedUiState?.table?.cells?.isEmpty() == true }
                    val empty = AndroidProjectRepository(directory).load()
                    check(
                        empty.cells.isEmpty() && empty.rows == 1 && empty.columns == 1 && empty.output.nameTemplate ==
                            "reset-check"
                    )
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
