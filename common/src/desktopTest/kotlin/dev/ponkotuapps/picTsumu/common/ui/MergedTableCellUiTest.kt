@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_merged_range
import dev.ponkotuapps.picTsumu.common.resources.merged
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selected_count
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.table
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class MergedTableCellUiTest : FreeSpec({
    "2×2の結合セルは1つの操作対象であり、全座標をトグルする" {
        val table = ProjectTable(
            0,
            4,
            2,
            listOf(ProjectTable.Cell(0, 0, "/test/a.png")),
            listOf(
                ProjectTable.Merge(0, 0, 1, 1, ProjectTable.Point(0, 0)),
                ProjectTable.Merge(2, 0, 3, 1, null)
            )
        )
        val state = PicTsumuUiState(table)
        val bitmap = ImageBitmap(40, 40)
        val canvas = Canvas(bitmap)
        val colors = listOf(Color.Red, Color.Green, Color.Blue, Color.Yellow)
        colors.forEachIndexed { index, color ->
            val left = (index % 2 * 20).toFloat()
            val top = (index / 2 * 20).toFloat()
            canvas.drawRect(Rect(left, top, left + 20, top + 20), Paint().apply { this.color = color })
        }
        val source = getString(Res.string.cell_merged_range, "1", "2", "1", "2")
        val target = getString(Res.string.cell_merged_range, "1", "2", "3", "4")
        val allPoints = setOf(
            ProjectTable.Point(0, 0),
            ProjectTable.Point(1, 0),
            ProjectTable.Point(0, 1),
            ProjectTable.Point(1, 1)
        )
        var picked: ProjectTable.Point? = null
        var moved: Pair<Set<ProjectTable.Point>, ProjectTable.Point>? = null
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(600.dp, 500.dp)) {
                        TestPicTsumuScreen(
                            state = state,
                            onChooseImage = { x, y -> picked = ProjectTable.Point(x, y) },
                            onLoadThumbnail = { bitmap },
                            onMoveCells = { points, destination, _ -> moved = points to destination }
                        )
                    }
                }
                val sourceNode = onNodeWithContentDescription(source, substring = true)
                val targetNode = onNodeWithContentDescription(target, substring = true)
                onAllNodes(hasContentDescription(source, substring = true)).fetchSemanticsNodes().size shouldBe 1
                onAllNodes(hasContentDescription(target, substring = true)).fetchSemanticsNodes().size shouldBe 1
                val sourceBounds = sourceNode.fetchSemanticsNode().boundsInRoot
                sourceBounds.width shouldBe sourceBounds.height
                waitUntil(timeoutMillis = 10_000) {
                    val pixels = sourceNode.captureToImage().toPixelMap()
                    colors.indices.all { index ->
                        pixels[pixels.width * (index % 2 * 2 + 1) / 4, pixels.height * (index / 2 * 2 + 1) / 4] ==
                            colors[index]
                    }
                }
                targetNode.performMouseInput { click(Offset(width * .8f, height * .8f)) }
                runOnIdle { picked shouldBe ProjectTable.Point(2, 0) }
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                sourceNode.performMouseInput { click(Offset(width * .8f, height * .8f)) }
                runOnIdle { state.selectedCells shouldBe allPoints }
                sourceNode.assertIsSelected()
                onNodeWithText(getString(Res.string.selected_count, "1")).assertIsDisplayed()
                sourceNode.performTouchInput { click(Offset(width * .2f, height * .2f)) }
                runOnIdle { state.selectedCells shouldBe emptySet() }
                sourceNode.performMouseInput { click(center) }
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                onAllNodes(hasContentDescription(target, substring = true)).fetchSemanticsNodes().size shouldBe 1
                targetNode.performMouseInput { click(Offset(width * .8f, height * .8f)) }
                onNodeWithTag("confirm-destination").performClick()
                runOnIdle { moved shouldBe (allPoints to ProjectTable.Point(2, 0)) }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "代表行が画面外でも結合セルは可視部分を一つの対象として操作できる" {
        val table = ProjectTable(
            0,
            8,
            8,
            listOf(ProjectTable.Cell(0, 0, "/test/a.png")),
            listOf(ProjectTable.Merge(0, 0, 7, 7, ProjectTable.Point(0, 0)))
        )
        val state = PicTsumuUiState(table)
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(320.dp, 420.dp)) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val range = getString(Res.string.cell_merged_range, "1", "8", "1", "8")
                val merged = onNodeWithContentDescription(range, substring = true)
                val viewport = onNodeWithTag("table-viewport")
                fun verticalPosition() = viewport.fetchSemanticsNode()
                    .config[SemanticsProperties.VerticalScrollAxisRange].value()
                viewport.performScrollToIndex(6)
                merged.assertIsDisplayed()
                onAllNodes(hasContentDescription(range, substring = true)).fetchSemanticsNodes().size shouldBe 1
                val bounds = merged.fetchSemanticsNode().boundsInRoot
                val area = viewport.fetchSemanticsNode().boundsInRoot
                (bounds.width <= area.width && bounds.height <= area.height) shouldBe true
                val beforeWheel = verticalPosition()
                merged.performMouseInput {
                    moveTo(center)
                    scroll(-1f)
                }
                waitUntil(timeoutMillis = 5_000) { verticalPosition() < beforeWheel }
                val beforeDrag = verticalPosition()
                merged.performMouseInput {
                    moveTo(Offset(center.x, height * .25f))
                    press()
                    moveTo(Offset(center.x, height * .75f), delayMillis = 200)
                    release()
                }
                (verticalPosition() < beforeDrag) shouldBe true
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                merged.performMouseInput { click(center) }
                runOnIdle { state.selectedCells.size shouldBe 64 }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
