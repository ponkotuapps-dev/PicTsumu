@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.prepareMove
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_position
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
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class TableMoveDestinationUiTest : FreeSpec({
    "移動元と移動先が重なる通常セル・結合セルは緑と紫の二重枠になる" {
        for (merged in listOf(false, true)) {
            val extent = if (merged) 2 else 1
            val table = ProjectTable(
                0,
                extent * 2,
                1,
                listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(extent, 0, "/b")),
                if (merged) {
                    listOf(
                        ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0)),
                        ProjectTable.Merge(2, 0, 3, 0, ProjectTable.Point(2, 0)),
                    )
                } else {
                    emptyList()
                },
            )
            val state = PicTsumuUiState(table)
            try {
                runComposeUiTest {
                    setContent {
                        TestPicTsumuScreen(
                            state = state,
                            preferences = AppPref(PrefStoreMock()).also { it.theme.set(AppTheme.Light) },
                        )
                    }
                    val first = getString(Res.string.cell_position, "1", "1")
                    val second = getString(Res.string.cell_position, "1", (extent + 1).toString())
                    onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                    onNodeWithContentDescription(first, substring = merged).performClick()
                    onNodeWithContentDescription(second, substring = merged).performClick()
                    onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                    onNodeWithText(getString(Res.string.move)).performClick()
                    val target = onNode(
                        hasContentDescription(second, substring = true) and
                            hasContentDescription(getString(Res.string.move_here), substring = true),
                    )
                    target.performClick()
                    onNodeWithTag("table-toolbar").performMouseInput { moveTo(center) }
                    mainClock.advanceTimeBy(1_000)
                    val viewport = onNodeWithTag("destination-preview")
                    val area = viewport.fetchSemanticsNode().boundsInRoot
                    val cell = target.fetchSemanticsNode().boundsInRoot
                    val x = (cell.center.x - area.left).toInt()
                    val y = (cell.top - area.top).toInt()
                    val pixels = viewport.captureToImage().toPixelMap()
                    pixels[x, y + 1] shouldBe AppColorsLightHighContrast.fgSelection
                    pixels[x, y + 4] shouldBe AppColorsLightHighContrast.fgDestination
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
    "範囲移動では結合を一部だけ上書きする通常セル・結合セルの候補を表示しない" {
        val table = ProjectTable(
            0,
            6,
            2,
            listOf(
                ProjectTable.Cell(0, 0, "/a"),
                ProjectTable.Cell(1, 0, "/b"),
                ProjectTable.Cell(3, 0, "/c"),
                ProjectTable.Cell(5, 0, "/d"),
            ),
            listOf(
                ProjectTable.Merge(3, 0, 4, 0, ProjectTable.Point(3, 0)),
                ProjectTable.Merge(5, 0, 5, 1, ProjectTable.Point(5, 0)),
            ),
        )
        val state = PicTsumuUiState(table)
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(800.dp, 600.dp)) {
                        TestPicTsumuScreen(state = state)
                    }
                }
                val positions = (0 until table.columns).map {
                    getString(Res.string.cell_position, "1", (it + 1).toString())
                }
                fun position(x: Int) = positions[x]
                val here = getString(Res.string.move_here)
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                onNodeWithContentDescription(position(0)).performClick()
                onNodeWithContentDescription(position(1)).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                onNodeWithContentDescription(position(1) + ". " + here).assertIsDisplayed()
                onNodeWithContentDescription(position(2) + ". " + here).assertDoesNotExist()
                val completeMerge = onNode(
                    hasContentDescription(position(3), substring = true) and
                        hasContentDescription(here, substring = true),
                )
                completeMerge.assertIsDisplayed()
                onNode(
                    hasContentDescription(position(5), substring = true) and
                        hasContentDescription(here, substring = true),
                ).assertDoesNotExist()
                onNodeWithContentDescription(getString(Res.string.move_image_left, "1")).assertIsDisplayed()
                onNodeWithTag("confirm-destination").assertIsNotEnabled()
                completeMerge.performClick()
                onNodeWithTag("confirm-destination").assertIsEnabled()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "表の旧寸法上限を超える外周の移動候補を表示する" {
        val table = ProjectTable(
            0,
            1,
            1024,
            listOf(
                ProjectTable.Cell(0, 0, "/a"),
                ProjectTable.Cell(0, 1, "/b"),
                ProjectTable.Cell(0, 1024 - 1, "/keep"),
            ),
            emptyList(),
        )
        val state = PicTsumuUiState(table)
        try {
            runComposeUiTest {
                setContent { TestPicTsumuScreen(state = state) }
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1")).performClick()
                onNodeWithContentDescription(getString(Res.string.cell_position, "2", "1")).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                onNodeWithTag("table-viewport").performScrollToIndex(0)
                onNodeWithContentDescription(getString(Res.string.move_image_above, "1")).assertIsDisplayed()
                onNodeWithContentDescription(getString(Res.string.move_image_left, "1")).assertIsDisplayed()
                onNodeWithContentDescription(getString(Res.string.move_image_right, "1")).assertIsDisplayed()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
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
                    onNodeWithTag("confirm-destination").assertIsNotEnabled()
                    onNodeWithContentDescription(getString(resource, "1")).performClick()
                    runOnIdle { received shouldBe null }
                    onNodeWithTag("destination-preview").assertIsDisplayed()
                    onNodeWithTag("confirm-destination").assertIsEnabled().performClick()
                    runOnIdle { received shouldBe target }
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
    "左外側と上外側を選び直すと実際の表外の範囲を描画し、取消では移動しない" {
        val table = ProjectTable(
            0,
            2,
            2,
            listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")),
            emptyList(),
        )
        val state = PicTsumuUiState(table)
        var moved = false
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(800.dp, 700.dp)) {
                        TestPicTsumuScreen(
                            state = state,
                            preferences = AppPref(PrefStoreMock()).also { it.theme.set(AppTheme.Light) },
                            onMoveCells = { _, _, _ -> moved = true },
                        )
                    }
                }
                val first = getString(Res.string.cell_position, "1", "1")
                val last = getString(Res.string.cell_position, "2", "2")
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                onNodeWithContentDescription(first).performClick()
                onNodeWithContentDescription(last).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                val anchor = onNodeWithContentDescription(first + ". " + getString(Res.string.move_here))
                fun outlineAt(x: Int, y: Int): Boolean {
                    val viewport = onNodeWithTag("destination-preview")
                    val area = viewport.fetchSemanticsNode().boundsInRoot
                    val cell = anchor.fetchSemanticsNode().boundsInRoot
                    val px = (cell.left - area.left + x * cell.width + cell.width / 2).toInt()
                    val py = (cell.top - area.top + y * cell.height + 4).toInt()
                    val map = viewport.captureToImage().toPixelMap()
                    return px in 0 until map.width && py in 0 until map.height &&
                        map[px, py] == AppColorsLightHighContrast.fgDestination
                }
                onNodeWithContentDescription(getString(Res.string.move_image_left, "1")).performClick()
                outlineAt(-2, 0) shouldBe true
                outlineAt(-1, 1) shouldBe true
                outlineAt(-1, 0) shouldBe false
                onNodeWithContentDescription(getString(Res.string.move_image_above, "1")).performClick()
                // フロートボタンの位置を固定したまま表外までスクロールできる。
                val confirm = onNodeWithTag("confirm-destination")
                val confirmBounds = confirm.fetchSemanticsNode().boundsInRoot
                onNodeWithTag("table-viewport").performScrollToIndex(0)
                confirm.fetchSemanticsNode().boundsInRoot shouldBe confirmBounds
                outlineAt(0, -2) shouldBe true
                outlineAt(1, -1) shouldBe true
                outlineAt(-2, 0) shouldBe false
                runOnIdle { moved shouldBe false }
                onNodeWithContentDescription(getString(Res.string.cancel)).performClick()
                onNodeWithTag("destination-preview").assertDoesNotExist()
                runOnIdle { moved shouldBe false }
            }
        } finally { runBlocking { state.closeQueue() } }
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
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertDoesNotExist()
                onNodeWithTag("confirm-destination").performClick()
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
                onNodeWithTag("confirm-destination").assertIsNotEnabled()
                val target = onNodeWithContentDescription(
                    getString(Res.string.cell_position, "1", "4") + ". " + getString(Res.string.move_here)
                )
                target.performClick()
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertDoesNotExist()
                onNodeWithTag("confirm-destination").performClick()
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertIsDisplayed()
                runOnIdle { state.table shouldBe table }
                onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
                runOnIdle { state.table shouldBe table }
                target.performClick()
                onNodeWithText(getString(Res.string.move_overwrite_confirmation)).assertDoesNotExist()
                onNodeWithTag("confirm-destination").performClick()
                onNode(hasText(getString(Res.string.move)) and hasAnyAncestor(isDialog())).performClick()
                runOnIdle {
                    state.table.columns shouldBe 3
                    state.table.cells.associate { it.x to it.imageFile } shouldBe mapOf(0 to "/2", 1 to "/0", 2 to "/1")
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
