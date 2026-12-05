@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.down
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.DragControl
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.drag_control_pan
import dev.ponkotuapps.picTsumu.common.resources.drag_control_rect
import dev.ponkotuapps.picTsumu.common.resources.merged
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selected_count
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.ui.table.DragControlBar
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class TableRectangleSelectionUiTest : FreeSpec({
    for (touch in listOf(false, true)) {
        "矩形ドラッグで選択開始・反転し、一部にかかった結合セル全体を選択する（${if (touch) "タッチ" else "マウス"}）" {
            val table = ProjectTable(
                0,
                4,
                2,
                listOf(
                    ProjectTable.Cell(0, 0, "/a"),
                    ProjectTable.Cell(3, 1, "/b"),
                ),
                listOf(ProjectTable.Merge(1, 0, 2, 1, null))
            )
            val state = PicTsumuUiState(table)
            var pickerCalls = 0
            try {
                runComposeUiTest {
                    setContent {
                        Box(Modifier.size(720.dp, 540.dp)) {
                            TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> pickerCalls++ })
                        }
                    }
                    val pan = onNodeWithContentDescription(getString(Res.string.drag_control_pan))
                    val rect = onNodeWithContentDescription(getString(Res.string.drag_control_rect))
                    val viewport = onNodeWithTag("table-viewport")
                    val viewportBounds = viewport.fetchSemanticsNode().boundsInRoot
                    val first = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1"))
                    val start = first.fetchSemanticsNode().boundsInRoot.center - viewportBounds.topLeft
                    val size = first.fetchSemanticsNode().boundsInRoot.width
                    pan.assertIsSelected()
                    rect.assertIsNotSelected()
                    rect.performClick()
                    rect.assertIsSelected()
                    if (touch) {
                        viewport.performTouchInput { longClick(start) }
                        runOnIdle {
                            state.selecting shouldBe false
                            pickerCalls shouldBe 0
                        }
                        onAllNodes(isDialog()).fetchSemanticsNodes().size shouldBe 0
                    }
                    fun drag(from: Offset, to: Offset) {
                        if (touch) {
                            viewport.performTouchInput {
                                down(from)
                                moveTo(to, delayMillis = 200)
                                up()
                            }
                        } else {
                            viewport.performMouseInput {
                                moveTo(
                                    from
                                )
                                press()
                                moveTo(to, delayMillis = 200)
                                release()
                            }
                        }
                    }
                    val merged = setOf(
                        ProjectTable.Point(1, 0),
                        ProjectTable.Point(2, 0),
                        ProjectTable.Point(1, 1),
                        ProjectTable.Point(2, 1)
                    )
                    val ordinary = setOf(ProjectTable.Point(0, 0), ProjectTable.Point(0, 1))
                    // 1列目の2セルと結合セルの左半分。結合セル全体を1件として選択する。
                    drag(start, start + Offset(size, size))
                    runOnIdle {
                        state.selecting shouldBe true
                        state.selectedCells shouldBe ordinary + merged
                        pickerCalls shouldBe 0
                    }
                    onNodeWithText(getString(Res.string.selected_count, "3")).assertIsDisplayed()
                    // 代表セルを含まない、結合の右半分だけを逆方向からドラッグして解除。
                    drag(start + Offset(size * 2, size), start + Offset(size * 2, 0f))
                    runOnIdle { state.selectedCells shouldBe ordinary }
                    onNodeWithText(getString(Res.string.selected_count, "2")).assertIsDisplayed()
                    // 1列目と結合全体を反転。
                    drag(start, start + Offset(size * 2, size))
                    runOnIdle { state.selectedCells shouldBe merged }
                    onNodeWithText(getString(Res.string.selected_count, "1")).assertIsDisplayed()
                    // 完全な結合範囲を逆方向からドラッグして解除。
                    drag(start + Offset(size * 2, size), start + Offset(size, 0f))
                    runOnIdle {
                        state.selectedCells shouldBe emptySet()
                        state.selecting shouldBe true
                    }
                    pan.performClick()
                    pan.assertIsSelected()
                    rect.assertIsNotSelected()
                }
            } finally { runBlocking { state.closeQueue() } }
        }
    }
    "選択したドラッグ操作をタブ切替・再起動相当の再読込で保持し、対象選択の一時Panを書き込まない" {
        val store = PrefStoreMock()
        val table = ProjectTable(
            0,
            2,
            1,
            listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 0, "/b")),
            emptyList()
        )
        val pref = AppPref(store)
        val state = PicTsumuUiState(table, preferences = pref)
        try {
            runComposeUiTest {
                setContent { TestPicTsumuScreen(state = state, preferences = pref) }
                val pan = onNodeWithContentDescription(getString(Res.string.drag_control_pan))
                val rect = onNodeWithContentDescription(getString(Res.string.drag_control_rect))
                pan.assertIsSelected()
                rect.performClick().assertIsSelected()
                runOnIdle {
                    state.dragControl.value shouldBe DragControl.Rect
                    AppPref(store).dragControl.value shouldBe DragControl.Rect
                }
                onNodeWithContentDescription(getString(Res.string.settings)).performClick()
                onNodeWithContentDescription(getString(Res.string.table)).performClick()
                rect.assertIsSelected()
                onNodeWithContentDescription(getString(Res.string.select_cells)).performClick()
                onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1")).performClick()
                onNodeWithContentDescription(getString(Res.string.selection_actions)).performClick()
                onNodeWithText(getString(Res.string.move)).performClick()
                pan.assertIsSelected().assertIsNotEnabled()
                rect.assertIsNotEnabled()
                runOnIdle {
                    state.dragControl.value shouldBe DragControl.Rect
                    AppPref(store).dragControl.value shouldBe DragControl.Rect
                }
                onNodeWithContentDescription(getString(Res.string.cancel)).performClick()
                rect.assertIsSelected()
            }
        } finally { runBlocking { state.closeQueue() } }
        val reopenedPref = AppPref(store)
        val reopenedState = PicTsumuUiState(table, preferences = reopenedPref)
        try {
            runComposeUiTest {
                setContent { TestPicTsumuScreen(state = reopenedState, preferences = reopenedPref) }
                onNodeWithContentDescription(getString(Res.string.drag_control_rect)).assertIsSelected()
                onNodeWithContentDescription(getString(Res.string.drag_control_pan)).performClick().assertIsSelected()
                runOnIdle {
                    reopenedState.dragControl.value shouldBe DragControl.Pan
                    AppPref(store).dragControl.value shouldBe DragControl.Pan
                }
            }
        } finally { runBlocking { reopenedState.closeQueue() } }
    }
    "ドラッグ操作バーの背景は背後の画像に影響されず、図柄と選択枠を識別できる" {
        for (colors in listOf(
            AppColorsLightHighContrast,
            AppColorsDarkHighContrast,
            AppColorsDarkChic,
            AppColorsLightChic
        )) {
            val mode = mutableStateOf(DragControl.Pan)
            val behind = mutableStateOf(Color.Black)
            runSkikoComposeUiTest(size = Size(48f, 96f)) {
                setContent {
                    AppTheme(colors) {
                        Box(Modifier.fillMaxSize().background(behind.value)) {
                            DragControlBar(mode.value, true, onChange = { mode.value = it })
                        }
                    }
                }
                for (background in listOf(Color.Black, Color.White, Color.Red, Color.Cyan)) {
                    runOnIdle { behind.value = background }
                    for ((selected, label) in listOf(
                        DragControl.Pan to Res.string.drag_control_pan,
                        DragControl.Rect to Res.string.drag_control_rect
                    )) {
                        runOnIdle { mode.value = selected }
                        onNodeWithContentDescription(getString(label)).assertIsSelected()
                        val pixels = onRoot().captureToImage().toPixelMap()
                        val panBg = if (selected == DragControl.Pan) colors.bgSelection else colors.bgToolbarNormal
                        val rectBg = if (selected == DragControl.Rect) colors.bgSelection else colors.bgToolbarNormal
                        pixels[6, 24] shouldBe panBg
                        pixels[6, 72] shouldBe rectBg
                        pixels[1, if (selected == DragControl.Pan) 24 else 72] shouldBe colors.fgSelection
                        // 図柄は選択色ではなくコントラストの高い通常前景色。
                        for (cy in listOf(24, 72)) {
                            (
                                (cy - 12 until cy + 12).any { y ->
                                    (12 until 36).any { x ->
                                        val c = pixels[x, y]
                                        kotlin.math.abs(c.red - colors.fgMain.red) < .10f &&
                                            kotlin.math.abs(c.green - colors.fgMain.green) < .10f &&
                                            kotlin.math.abs(c.blue - colors.fgMain.blue) < .10f
                                    }
                                }
                                ) shouldBe true
                        }
                    }
                }
            }
        }
    }
})
