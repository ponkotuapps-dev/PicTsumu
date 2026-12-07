@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.add_image_above
import dev.ponkotuapps.picTsumu.common.resources.add_image_below
import dev.ponkotuapps.picTsumu.common.resources.add_image_left
import dev.ponkotuapps.picTsumu.common.resources.add_image_right
import dev.ponkotuapps.picTsumu.common.resources.cell_merged_range
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.empty
import dev.ponkotuapps.picTsumu.common.resources.merged
import dev.ponkotuapps.picTsumu.common.resources.table
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class TableCenteringUiTest : FreeSpec({
    "小さい表はスクロール領域全体の中央に配置する" {
        val state = PicTsumuUiState()
        val cellDescription = getString(Res.string.cell_position, "1", "1") + ". " + getString(Res.string.choose_image)
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(400.dp, 500.dp).testTag("table-root")) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val root = onNodeWithTag("table-root").fetchSemanticsNode().boundsInRoot
                val viewport = onNodeWithTag("table-viewport").fetchSemanticsNode().boundsInRoot
                val cell = onNodeWithContentDescription(cellDescription).fetchSemanticsNode().boundsInRoot
                (abs(viewport.left - root.left) <= 1f && abs(viewport.right - root.right) <= 1f) shouldBe true
                (abs(cell.center.x - viewport.center.x) <= 1f) shouldBe true
                (abs(cell.center.y - viewport.center.y) <= 1f) shouldBe true
                runOnIdle { state.startSelection() }
                val emptyLabel = getString(Res.string.empty)
                onNodeWithText(emptyLabel).assertDoesNotExist()
                onNodeWithContentDescription(emptyLabel).assertIsDisplayed()
                val selectedCell = onNodeWithContentDescription(
                    getString(Res.string.cell_position, "1", "1")
                ).fetchSemanticsNode().boundsInRoot
                val selectionViewport = onNodeWithTag("table-viewport").fetchSemanticsNode().boundsInRoot
                (abs(selectedCell.center.x - selectionViewport.center.x) <= 1f) shouldBe true
                (abs(selectedCell.center.y - selectionViewport.center.y) <= 1f) shouldBe true
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }

    "横長の表は縦方向を中央に保ち、左右の余白もスクロールする" {
        val table = ProjectTable(
            0,
            12,
            1,
            listOf(
                ProjectTable.Cell(0, 0, "/test/first.png"),
                ProjectTable.Cell(11, 0, "/test/last.png"),
            ),
            emptyList()
        )
        val state = PicTsumuUiState(table)
        val leftDescription = getString(Res.string.add_image_left, "1")
        val rightDescription = getString(Res.string.add_image_right, "1")
        val firstDescription = getString(Res.string.cell_position, "1", "1")
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(400.dp, 500.dp)) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val list = onNodeWithTag("table-viewport")
                val viewport = list.fetchSemanticsNode().boundsInRoot
                val left = onNodeWithContentDescription(leftDescription).fetchSemanticsNode().boundsInRoot
                val cell = onNodeWithContentDescription(firstDescription).fetchSemanticsNode().boundsInRoot
                val padding = cell.width * .16f
                (abs(left.left - viewport.left - padding) <= 1f) shouldBe true
                (abs(left.center.y + left.height / 2 - viewport.center.y) <= 1f) shouldBe true
                repeat(8) {
                    list.performMouseInput {
                        moveTo(Offset(width * .9f, center.y))
                        press()
                        moveTo(Offset(width * .1f, center.y), delayMillis = 200)
                        release()
                    }
                }
                val right = onNodeWithContentDescription(rightDescription).fetchSemanticsNode().boundsInRoot
                (abs(viewport.right - right.right - padding) <= 1f) shouldBe true
                (abs(right.center.y + right.height / 2 - viewport.center.y) <= 1f) shouldBe true
                val lastCell = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "12"))
                val before = lastCell.fetchSemanticsNode().boundsInRoot
                runOnIdle { state.startSelection() }
                onNodeWithContentDescription(rightDescription).assertDoesNotExist()
                lastCell.fetchSemanticsNode().boundsInRoot shouldBe before
                runOnIdle { state.endSelection() }
                lastCell.fetchSemanticsNode().boundsInRoot shouldBe before
                onNodeWithContentDescription(rightDescription).assertIsDisplayed()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }

    "縦長の表は横方向を中央に保ち、上下の余白もスクロールする" {
        val table = ProjectTable(
            0,
            1,
            12,
            listOf(
                ProjectTable.Cell(0, 0, "/test/first.png"),
                ProjectTable.Cell(0, 11, "/test/last.png"),
            ),
            emptyList()
        )
        val state = PicTsumuUiState(table)
        val aboveDescription = getString(Res.string.add_image_above, "1")
        val belowDescription = getString(Res.string.add_image_below, "1")
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(400.dp, 500.dp)) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val list = onNodeWithTag("table-viewport")
                val viewport = list.fetchSemanticsNode().boundsInRoot
                val above = onNodeWithContentDescription(aboveDescription).fetchSemanticsNode().boundsInRoot
                val padding = above.width / 3f
                (abs(above.top - viewport.top - padding) <= 1f) shouldBe true
                (abs(above.center.x + above.width / 2 - viewport.center.x) <= 1f) shouldBe true
                list.performScrollToIndex(13)
                val below = onNodeWithContentDescription(belowDescription).fetchSemanticsNode().boundsInRoot
                (abs(viewport.bottom - below.bottom - padding) <= 1f) shouldBe true
                (abs(below.center.x + below.width / 2 - viewport.center.x) <= 1f) shouldBe true
                val lastCell = onNodeWithContentDescription(getString(Res.string.cell_position, "12", "1"))
                val before = lastCell.fetchSemanticsNode().boundsInRoot
                runOnIdle { state.startSelection() }
                onNodeWithContentDescription(belowDescription).assertDoesNotExist()
                lastCell.fetchSemanticsNode().boundsInRoot shouldBe before
                runOnIdle { state.endSelection() }
                lastCell.fetchSemanticsNode().boundsInRoot shouldBe before
                onNodeWithContentDescription(belowDescription).assertIsDisplayed()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
    "複数選択中の空の結合セルはアイコンで表示し、内部すべてを選択する" {
        val table = ProjectTable(
            0,
            4,
            1,
            listOf(
                ProjectTable.Cell(0, 0, "/test/first.png"),
                ProjectTable.Cell(3, 0, "/test/last.png"),
            ),
            listOf(ProjectTable.Merge(1, 0, 2, 0, null))
        )
        val state = PicTsumuUiState(table)
        try {
            state.startSelection()
            runComposeUiTest {
                setContent { TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> }) }
                val merged = getString(Res.string.merged)
                onNodeWithText(merged).assertDoesNotExist()
                onNodeWithContentDescription(
                    getString(Res.string.cell_merged_range, "1", "1", "2", "3"),
                    substring = true
                ).assertIsDisplayed().performClick()
                runOnIdle {
                    state.snapshot.value.selectedCells shouldBe setOf(
                        ProjectTable.Point(1, 0),
                        ProjectTable.Point(
                            2,
                            0
                        )
                    )
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
