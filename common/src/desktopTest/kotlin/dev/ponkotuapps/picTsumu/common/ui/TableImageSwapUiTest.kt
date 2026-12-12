@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.model.prepareSwap
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.add_image_above
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_merged_range
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.choose_swap_target
import dev.ponkotuapps.picTsumu.common.resources.execute
import dev.ponkotuapps.picTsumu.common.resources.merge
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.move_here
import dev.ponkotuapps.picTsumu.common.resources.move_overwrite_confirmation
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.swap
import dev.ponkotuapps.picTsumu.common.resources.swap_here
import dev.ponkotuapps.picTsumu.common.resources.swap_image_right
import dev.ponkotuapps.picTsumu.common.resources.table
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class TableImageSwapUiTest : FreeSpec({
    "単一画像の結合セルへの移動は上書き確認を経て実行できる" {
        val table = ProjectTable(
            0,
            3,
            1,
            listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
            listOf(ProjectTable.Merge(1, 0, 2, 0, ProjectTable.Point(1, 0)))
        )
        val state = PicTsumuUiState(table)
        var result: ProjectTable? = null
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        onChooseImage = { _, _ -> },
                        onMoveCells = { points, target, expected ->
                            result = expected.prepareMove(points, target).apply()
                        },
                    )
                }
                val source = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1"))
                val move = getString(Res.string.move)
                source.performClick()
                onNodeWithText(move).performClick()
                // 結合範囲の読み上げ名に絞る
                val merge = onNode(
                    hasContentDescription(
                        getString(Res.string.cell_merged_range, "1", "1", "2", "3"),
                        substring =
                        true
                    ) and
                        hasContentDescription(getString(Res.string.move_here), substring = true)
                )
                merge.performMouseInput { click(Offset(width * .8f, height * .5f)) }
                onNodeWithTag("confirm-destination").performClick()
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertIsDisplayed()
                onNode(hasText(move) and hasAnyAncestor(isDialog())).performClick()
                runOnIdle { result?.merges?.single() shouldBe ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)) }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "結合セルの単一画像を空セルへ移動しても隣の画像の上書き確認は出ない" {
        val a = ProjectTable.Cell(0, 0, "/a")
        val c = ProjectTable.Cell(3, 0, "/c")
        val table = ProjectTable(
            0,
            4,
            1,
            listOf(a, c),
            listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)))
        )
        val state = PicTsumuUiState(table)
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(state = state, onMoveCells = { points, target, expected ->
                        state.replaceTable(expected.prepareMove(points, target).apply())
                    }, onChooseImage = { _, _ -> })
                }
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                onNodeWithContentDescription(
                    getString(Res.string.cell_merged_range, "1", "1", "1", "2"),
                    substring = true
                ).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                val destination = getString(Res.string.cell_position, "1", "3") + ". " + getString(Res.string.move_here)
                onNodeWithContentDescription(destination).performClick()
                onNodeWithTag("confirm-destination").performClick()
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertDoesNotExist()
                runOnIdle {
                    state.table.cells shouldBe listOf(a.copy(x = 2), c)
                    state.table.merges shouldBe listOf(table.merges.single().copy(restore = null))
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "交換先は空セルを含む別の論理セルであり、結合範囲と設定を維持する" {
        val a = ProjectTable.Cell(0, 0, "/a", ProjectTable.ImageSettings(backgroundArgb = 0xff123456))
        val b = ProjectTable.Cell(
            2,
            0,
            "/b",
            ProjectTable.ImageSettings(horizontalAlign = 1, verticalAlign = 2, scaleRatio = 3)
        )
        val table = ProjectTable(
            0,
            4,
            1,
            listOf(a, b),
            listOf(ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(3, 0)))
        )
        val state = PicTsumuUiState(table)
        var swaps = 0
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        onChooseImage = { _, _ -> },
                        onSwapImages = { first, second, expected ->
                            state.replaceTable(expected.prepareSwap(first, second).apply())
                            swaps++
                        },
                    )
                }
                val source = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1"))
                val exchange = getString(Res.string.swap)
                val targetLabel = getString(Res.string.swap_here)
                val mergeRange = getString(Res.string.cell_merged_range, "1", "1", "3", "4")
                source.performClick()
                onNodeWithText(exchange).performClick()
                onAllNodes(hasContentDescription(targetLabel, substring = true)).fetchSemanticsNodes().size shouldBe 2
                onNodeWithContentDescription(getString(Res.string.add_image_above, "1")).assertDoesNotExist()
                onNodeWithContentDescription(getString(Res.string.cancel)).performClick()
                runOnIdle { swaps shouldBe 0 }
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                source.performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(exchange).performClick()
                val merge = onNode(
                    hasContentDescription(mergeRange, substring = true) and hasContentDescription(
                        targetLabel,
                        substring = true
                    )
                )
                merge.performMouseInput { click(Offset(width * .8f, height * .6f)) }
                onNodeWithTag("confirm-destination").performClick()
                runOnIdle {
                    swaps shouldBe 1
                    state.table.cells shouldBe listOf(b.copy(x = a.x, y = a.y), a.copy(x = b.x, y = b.y))
                    state.table.merges shouldBe table.merges
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "複数選択の交換は飛び地を維持し、有効な候補だけを表示して選択時に範囲を示す" {
        val table = ProjectTable(0, 6, 1, List(6) { ProjectTable.Cell(it, 0, "/$it") }, emptyList())
        val state = PicTsumuUiState(table)
        var swaps = 0
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(800.dp, 500.dp)) {
                        TestPicTsumuScreen(
                            state = state,
                            onChooseImage = { _, _ -> },
                            onSwapImages = { selected, target, expected ->
                                state.replaceTable(expected.prepareSwap(selected, target).apply())
                                swaps++
                            },
                        )
                    }
                }
                val positions = (0 until 6).map { getString(Res.string.cell_position, "1", (it + 1).toString()) }
                val swapHere = getString(Res.string.swap_here)
                fun position(x: Int) = positions[x]
                fun candidate(x: Int) = onNodeWithContentDescription(position(x) + ". " + swapHere)
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                onNodeWithContentDescription(position(0)).performClick()
                onNodeWithContentDescription(position(2)).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.swap)).performClick()
                candidate(0).assertDoesNotExist()
                candidate(2).assertDoesNotExist()
                candidate(4).assertIsDisplayed()
                candidate(5).assertIsDisplayed()
                candidate(1).assertIsDisplayed()
                candidate(3).assertIsDisplayed()
                onNodeWithText(getString(Res.string.choose_swap_target)).assertIsDisplayed()
                onNodeWithText(" ↔ ").assertIsDisplayed()
                onNodeWithText(getString(Res.string.execute)).assertIsDisplayed()
                onNodeWithText(" → ").assertDoesNotExist()
                onNodeWithTag("confirm-destination").assertIsNotEnabled()
                candidate(3).performClick()
                onNodeWithTag("destination-preview").assertIsDisplayed()
                runOnIdle { swaps shouldBe 0 }
                onNodeWithTag("confirm-destination").assertIsEnabled().performClick()
                runOnIdle {
                    swaps shouldBe 1
                    state.table.cells.map { it.imageFile } shouldBe listOf("/3", "/1", "/5", "/0", "/4", "/2")
                    state.selecting shouldBe false
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "交換で空セルをクリックすると画像だけが移り表を正規化する" {
        val a = ProjectTable.Cell(0, 0, "/a", ProjectTable.ImageSettings(backgroundArgb = 0xff123456))
        val b = ProjectTable.Cell(2, 0, "/b")
        val table = ProjectTable(0, 3, 1, listOf(a, b), emptyList())
        val state = PicTsumuUiState(table)
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(state = state, onSwapImages = { first, second, expected ->
                        state.replaceTable(expected.prepareSwap(first, second).apply())
                    })
                }
                onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1")).performClick()
                onNodeWithText(getString(Res.string.swap)).performClick()
                val description = getString(Res.string.cell_position, "1", "2") + ". " + getString(Res.string.swap_here)
                onNodeWithContentDescription(description).performClick()
                onNodeWithTag("confirm-destination").performClick()
                runOnIdle {
                    state.table.columns shouldBe 2
                    state.table.cells.toSet() shouldBe setOf(a, b.copy(x = 1))
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "半数を超える範囲を選択して四辺と表内のはみ出す交換先を選べる" {
        val table = ProjectTable(0, 3, 1, List(3) { ProjectTable.Cell(it, 0, "/$it") }, emptyList())
        for (edge in listOf(false, true)) {
            val state = PicTsumuUiState(table)
            try {
                runComposeUiTest {
                    setContent {
                        Box(Modifier.size(600.dp, 500.dp)) {
                            TestPicTsumuScreen(state = state, onSwapImages = { selected, target, expected ->
                                state.replaceTable(expected.prepareSwap(selected, target).apply())
                            })
                        }
                    }
                    onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                    for (x in 1..2) onNodeWithContentDescription(
                        getString(Res.string.cell_position, "1", x.toString())
                    ).performClick()
                    onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                    onNodeWithText(getString(Res.string.swap)).assertIsEnabled().performClick()
                    onNodeWithTag("confirm-destination").assertIsNotEnabled()
                    val target = if (edge) {
                        getString(Res.string.swap_image_right, "1")
                    } else {
                        getString(Res.string.cell_position, "1", "3") + ". " + getString(Res.string.swap_here)
                    }
                    onNodeWithContentDescription(target).assertIsDisplayed().performClick()
                    onNodeWithTag("confirm-destination").performClick()
                    runOnIdle {
                        state.table.references().toSet() shouldBe table.references().toSet()
                        if (edge) {
                            state.table.cells.associate { it.x to it.imageFile } shouldBe mapOf(
                                0 to "/2", 1 to "/0",
                                2 to "/1"
                            )
                        } else {
                            state.table.columns shouldBe 4
                            state.table.cells.associate { it.x to it.imageFile } shouldBe mapOf(
                                0 to "/2", 2 to "/0",
                                3 to "/1"
                            )
                        }
                    }
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
})
