@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.choose_move_target
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.move_here
import dev.ponkotuapps.picTsumu.common.resources.move_image_above
import dev.ponkotuapps.picTsumu.common.resources.move_image_below
import dev.ponkotuapps.picTsumu.common.resources.move_image_left
import dev.ponkotuapps.picTsumu.common.resources.move_image_right
import dev.ponkotuapps.picTsumu.common.resources.move_overwrite_confirmation
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.table
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class TableMoveDestinationUiTest : FreeSpec({
    "移動先の四辺とセルはアイコン操作で選択できる" {
        val destinations = listOf(
            Res.string.move_image_above to ProjectTable.Point(0, -1),
            Res.string.move_image_below to ProjectTable.Point(0, 2),
            Res.string.move_image_left to ProjectTable.Point(-1, 0),
            Res.string.move_image_right to ProjectTable.Point(2, 0),
        )
        val select = getString(Res.string.select_cells)
        val menu = getString(Res.string.selection_actions)
        val move = getString(Res.string.move)
        val here = getString(Res.string.move_here)
        val cell = getString(Res.string.cell_position, "1", "1")
        for ((resource, target) in destinations) {
            val table = ProjectTable(
                0,
                2,
                2,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")),
                emptyList()
            )
            val state = PicTsumuUiState(table)
            var received: ProjectTable.Point? = null
            try {
                runComposeUiTest {
                    setContent {
                        TestPicTsumuScreen(
                            state = state,
                            onChooseImage = { _, _ -> },
                            onMoveCells = { points, destination, snapshot ->
                                snapshot.prepareMove(points, destination).apply()
                                received = destination
                            }
                        )
                    }
                    onNodeWithContentDescription(select).performClick()
                    onNodeWithContentDescription(cell).performClick()
                    onNodeWithContentDescription(menu).performClick()
                    onNodeWithText(move).performClick()
                    onNodeWithText(here).assertDoesNotExist()
                    onNodeWithContentDescription(cell + ". " + here).assertIsDisplayed()
                    for ((edge, _) in destinations) {
                        onNodeWithContentDescription(getString(edge, "1")).assertIsDisplayed()
                    }
                    onNodeWithContentDescription(getString(resource, "1")).performClick()
                    runOnIdle { received shouldBe target }
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
    "画像のある移動先を半透明表示し、上書き確認を維持する" {
        val table = ProjectTable(
            0,
            2,
            1,
            listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
            emptyList()
        )
        val state = PicTsumuUiState(table)
        val bitmap = ImageBitmap(20, 20)
        Canvas(bitmap).drawRect(Rect(0f, 0f, 20f, 20f), Paint().apply { color = Color.Red })
        val first = getString(Res.string.cell_position, "1", "1")
        val second = getString(Res.string.cell_position, "1", "2")
        val here = getString(Res.string.move_here)
        var moved = false
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        preferences = AppPref(PrefStoreMock()).also { it.theme.set(AppTheme.Light) },
                        onChooseImage = { _, _ -> },
                        onLoadThumbnail = { bitmap },
                        onMoveCells = { _, _, _ -> moved = true },
                    )
                }
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                onNodeWithContentDescription(first).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                val target = onNodeWithContentDescription(second + ". " + here)
                waitUntil(timeoutMillis = 10_000) {
                    val viewport = onNodeWithTag("table-viewport")
                    val bounds = target.fetchSemanticsNode().boundsInRoot
                    val area = viewport.fetchSemanticsNode().boundsInRoot
                    val x = (bounds.left - area.left + 12).toInt()
                    val y = (bounds.top - area.top + 12).toInt()
                    val pixel = viewport.captureToImage().toPixelMap()[x, y]
                    pixel.red > pixel.green + 0.35f && pixel.green in 0.15f..0.65f
                }
                target.performClick()
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertIsDisplayed()
                onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
                runOnIdle { moved shouldBe false }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "表内の右端を目的地にすると複数セルを拡張して移動し、上書き確認を維持する" {
        val table = ProjectTable(0, 4, 1, List(4) { ProjectTable.Cell(it, 0, "/$it") }, emptyList())
        val state = PicTsumuUiState(table)
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(state = state, onMoveCells = { points, target, expected ->
                        state.replaceTable(expected.prepareMove(points, target).apply())
                    })
                }
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                for (x in 1..2) onNodeWithContentDescription(
                    getString(Res.string.cell_position, "1", x.toString())
                ).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                onNodeWithText(getString(Res.string.choose_move_target)).assertIsDisplayed()
                val target = onNodeWithContentDescription(
                    getString(Res.string.cell_position, "1", "4") + ". " + getString(Res.string.move_here)
                )
                target.performClick()
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertIsDisplayed()
                runOnIdle { state.table shouldBe table }
                onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
                runOnIdle { state.table shouldBe table }
                target.performClick()
                onNode(hasText(getString(Res.string.move)) and hasAnyAncestor(isDialog())).performClick()
                runOnIdle {
                    state.table.columns shouldBe 3
                    state.table.cells.associate { it.x to it.imageFile } shouldBe mapOf(0 to "/2", 1 to "/0", 2 to "/1")
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
