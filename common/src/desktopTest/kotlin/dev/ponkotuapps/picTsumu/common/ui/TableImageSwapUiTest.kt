package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.swapImages
import dev.ponkotuapps.picTsumu.common.resources.*
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class TableImageSwapUiTest : FreeSpec({
    "単一画像の結合セルへの移動は上書き確認を経て実行できる" {
        val table = ProjectTable(0, 3, 1, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
            listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(1, 0))))
        val state = PicTsumuUiState(table)
        var result: ProjectTable? = null
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuApp(state = state, onChooseImage = { _, _ -> }, onMoveCells = { points, target, expected ->
                        result = expected.prepareMove(points, target).apply()
                    })
                }
                val source = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1"))
                val move = getString(Res.string.move)
                source.performClick()
                onNodeWithText(move).performClick()
                // 結合範囲の読み上げ名に絞る
                val merge = onNode(hasContentDescription(getString(Res.string.cell_merged_range, "1", "1", "2", "3"), substring = true) and
                    hasContentDescription(getString(Res.string.move_here), substring = true))
                merge.performMouseInput { click(Offset(width * .8f, height * .5f)) }
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertIsDisplayed()
                onNode(hasText(move) and hasAnyAncestor(isDialog())).performClick()
                runOnIdle { result?.merges?.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)) }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "交換先は別の画像入り論理セルだけであり、結合範囲と設定を維持する" {
        val a = ProjectTable.Cell(0, 0, "/a", ProjectTable.ImageSettings(backgroundArgb = 0xff123456))
        val b = ProjectTable.Cell(2, 0, "/b", ProjectTable.ImageSettings(padding = ProjectTable.Padding(1, 2, 3, 4)))
        val table = ProjectTable(0, 4, 1, listOf(a, b), listOf(ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0))))
        val state = PicTsumuUiState(table)
        var swaps = 0
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuApp(state = state, onChooseImage = { _, _ -> }, onSwapImages = { first, second, expected ->
                        state.replaceTable(expected.swapImages(first, second)); swaps++
                    })
                }
                val source = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1"))
                val exchange = getString(Res.string.swap)
                val targetLabel = getString(Res.string.swap_here)
                val mergeRange = getString(Res.string.cell_merged_range, "1", "1", "3", "4")
                source.performClick()
                onNodeWithText(exchange).performClick()
                onAllNodes(hasContentDescription(targetLabel, substring = true)).fetchSemanticsNodes().size shouldBe 1
                onNodeWithContentDescription(getString(Res.string.add_image_above, "1")).assertDoesNotExist()
                onNodeWithContentDescription(getString(Res.string.cancel)).performClick()
                runOnIdle { swaps shouldBe 0 }
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                source.performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(exchange).performClick()
                val merge = onNode(hasContentDescription(mergeRange, substring = true) and hasContentDescription(targetLabel, substring = true))
                merge.performMouseInput { click(Offset(width * .8f, height * .6f)) }
                runOnIdle {
                    swaps shouldBe 1
                    state.table.cells shouldBe listOf(a.copy(imageFile = b.imageFile), b.copy(imageFile = a.imageFile))
                    state.table.merges shouldBe table.merges
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
