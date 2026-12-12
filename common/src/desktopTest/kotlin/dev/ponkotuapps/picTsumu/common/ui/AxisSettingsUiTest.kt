package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.axis_at_least
import dev.ponkotuapps.picTsumu.common.resources.axis_auto
import dev.ponkotuapps.picTsumu.common.resources.axis_delete_final
import dev.ponkotuapps.picTsumu.common.resources.axis_fixed
import dev.ponkotuapps.picTsumu.common.resources.axis_height
import dev.ponkotuapps.picTsumu.common.resources.axis_pixels
import dev.ponkotuapps.picTsumu.common.resources.axis_weight
import dev.ponkotuapps.picTsumu.common.resources.axis_width
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_below
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_right
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_column
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_row
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.positive_integer_required
import dev.ponkotuapps.picTsumu.common.resources.positive_real_required
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class AxisSettingsUiTest : FreeSpec({
    "両端の行列設定ボタンを共有し、変更バッジと削除エラーを表示する" {
        val state = PicTsumuUiState()
        try {
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent { TestPicTsumuScreen(state) }
                val row = onAllNodes(hasTestTag("axis-row-0"))
                val column = onAllNodes(hasTestTag("axis-column-0"))
                row.assertCountEquals(2)
                column.assertCountEquals(2)
                row[0].performClick()
                val delete = onNodeWithText(getString(Res.string.grid_remove_row))
                onAllNodes(hasTestTag("preference-action-icon"), useUnmergedTree = true).assertCountEquals(1)
                delete.assertIsEnabled().performClick()
                onNodeWithText(getString(Res.string.axis_delete_final)).assertExists()
                onNodeWithText(getString(Res.string.ok)).performClick()
                column[0].performClick()
                onAllNodes(hasTestTag("preference-action-icon"), useUnmergedTree = true).assertCountEquals(1)
                onNodeWithText(getString(Res.string.grid_remove_column)).assertIsEnabled().performClick()
                onNodeWithText(getString(Res.string.axis_delete_final)).assertExists()
                onNodeWithText(getString(Res.string.ok)).performClick()
                row[1].performClick()
                onNodeWithText(getString(Res.string.axis_height)).performClick()
                onNodeWithText(getString(Res.string.axis_fixed)).performClick()
                onNode(hasText(getString(Res.string.axis_pixels)) and hasSetTextAction())
                    .performScrollTo().performTextReplacement("120")
                onNodeWithText(getString(Res.string.ok)).performClick()
                runOnIdle {
                    state.table.rowSizes[0] shouldBe ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 120)
                }
                onAllNodes(hasTestTag("axis-modified"), useUnmergedTree = true).assertCountEquals(2)
                row[0].performClick()
                onNodeWithText(getString(Res.string.axis_fixed)).assertExists()
                onNodeWithText(getString(Res.string.cancel)).performClick()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
    "行列の挿入と削除を設定ダイアログから実行できる" {
        val state = PicTsumuUiState(
            ProjectTable(1, 2, 2, listOf(ProjectTable.Cell(0, 0, "/a"), ProjectTable.Cell(1, 1, "/b")), emptyList())
        )
        try {
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent { TestPicTsumuScreen(state) }
                onAllNodes(hasTestTag("axis-row-0"))[0].performClick()
                onAllNodes(hasTestTag("preference-action-icon"), useUnmergedTree = true).assertCountEquals(2)
                val insert = onNodeWithText(getString(Res.string.grid_insert_below))
                runOnIdle { state.updateBusyReason(BusyReason.EDITING_TABLE) }
                insert.assertIsNotEnabled()
                runOnIdle { state.clearBusyReason(BusyReason.EDITING_TABLE) }
                insert.assertIsEnabled().performScrollTo().performClick()
                runOnIdle { state.table.rows shouldBe 3 }
                onAllNodes(hasTestTag("axis-row-1"))[1].performClick()
                onAllNodes(hasTestTag("preference-action-icon"), useUnmergedTree = true).assertCountEquals(3)
                onNodeWithText(getString(Res.string.grid_remove_row)).performScrollTo().performClick()
                runOnIdle { state.table.rows shouldBe 2 }
                onAllNodes(hasTestTag("axis-column-0"))[0].performClick()
                onAllNodes(hasTestTag("preference-action-icon"), useUnmergedTree = true).assertCountEquals(2)
                onNodeWithText(getString(Res.string.grid_insert_right)).performScrollTo().performClick()
                runOnIdle { state.table.columns shouldBe 3 }
                onAllNodes(hasTestTag("axis-column-1"))[1].performClick()
                onAllNodes(hasTestTag("preference-action-icon"), useUnmergedTree = true).assertCountEquals(3)
                onNodeWithText(getString(Res.string.grid_remove_column)).performScrollTo().performClick()
                runOnIdle { state.table.columns shouldBe 2 }
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
    "余白削減は既定ONで軸設定に保存され固定寸法では無効になる" {
        val state = PicTsumuUiState()
        try {
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent { TestPicTsumuScreen(state) }
                val button = onAllNodes(hasTestTag("axis-column-0"))[0]
                val toggle = onNodeWithTag("axis-reduce-whitespace")
                val spinner = onNodeWithText(getString(Res.string.axis_width))
                val ok = onNodeWithText(getString(Res.string.ok))
                button.performClick()
                toggle.assertIsOn().assertIsEnabled().performClick().assertIsOff()
                spinner.performClick()
                onNodeWithText(getString(Res.string.axis_fixed)).performClick()
                toggle.assertIsOff().assertIsNotEnabled()
                spinner.performClick()
                onNodeWithText(getString(Res.string.axis_weight)).performClick()
                toggle.assertIsOff().assertIsEnabled()
                ok.performClick()
                runOnIdle { state.table.columnSizes[0] shouldBe ProjectTable.AxisSize(reduceWhitespace = false) }
                onAllNodes(hasTestTag("axis-modified"), useUnmergedTree = true).assertCountEquals(2)
                button.performClick()
                toggle.assertIsOff().performClick()
                ok.performClick()
                runOnIdle { state.table.columnSizes shouldBe emptyMap() }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "ウェイト100が既定で正の実数を入力し、自動とピクセル指定も利用できる" {
        val state = PicTsumuUiState()
        try {
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent { TestPicTsumuScreen(state) }
                for (axis in listOf("row", "column")) {
                    val button = onAllNodes(hasTestTag("axis-$axis-0"))[0]
                    button.performClick()
                    val spinner = onNodeWithText(
                        getString(if (axis == "row") Res.string.axis_height else Res.string.axis_width)
                    )
                    val weight = onNode(hasText(getString(Res.string.axis_weight)) and hasSetTextAction())
                    val field = onNodeWithText(getString(Res.string.axis_pixels))
                    val ok = onNodeWithText(getString(Res.string.ok))
                    val error = onNodeWithText(getString(Res.string.positive_integer_required))
                    val weightError = onNodeWithText(getString(Res.string.positive_real_required))
                    weight.assertIsDisplayed().assertIsEnabled().assertTextContains("100")
                    ok.assertIsEnabled()
                    for (invalid in listOf("0", "-1", "NaN", "Infinity")) {
                        weight.performTextReplacement(invalid)
                        ok.assertIsNotEnabled()
                        weightError.assertExists()
                    }
                    weight.performTextReplacement("37.5")
                    ok.assertIsEnabled()
                    spinner.performClick()
                    onNodeWithText(getString(Res.string.axis_fixed)).performClick()
                    field.assertIsEnabled().performTextReplacement("-1")
                    ok.assertIsNotEnabled()
                    error.assertExists()
                    spinner.performClick()
                    onNodeWithText(getString(Res.string.axis_at_least)).performClick()
                    field.assertIsEnabled().assertTextContains("-1")
                    ok.assertIsNotEnabled()
                    spinner.performClick()
                    onNodeWithText(getString(Res.string.axis_auto)).performClick()
                    field.assertIsDisplayed().assertIsNotEnabled().assertTextContains("-1")
                    error.assertDoesNotExist()
                    ok.assertIsEnabled()
                    spinner.performClick()
                    onNodeWithText(getString(Res.string.axis_weight)).performClick()
                    weight.assertIsEnabled().assertTextContains("37.5")
                    ok.performClick()
                    runOnIdle {
                        val sizes = if (axis == "row") state.table.rowSizes else state.table.columnSizes
                        sizes shouldBe mapOf(
                            0 to ProjectTable.AxisSize(weight = 37.5)
                        )
                    }
                    onAllNodes(hasTestTag("axis-modified"), useUnmergedTree = true).assertCountEquals(2)
                    button.performClick()
                    weight.assertIsEnabled().assertTextContains("37.5")
                    spinner.performClick()
                    onNodeWithText(getString(Res.string.axis_auto)).performClick()
                    field.assertIsNotEnabled()
                    ok.performClick()
                    runOnIdle {
                        val sizes = if (axis == "row") state.table.rowSizes else state.table.columnSizes
                        sizes shouldBe mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.AUTO))
                    }
                    onAllNodes(hasTestTag("axis-modified"), useUnmergedTree = true).assertCountEquals(2)
                    button.performClick()
                    spinner.performClick()
                    onNodeWithText(getString(Res.string.axis_weight)).performClick()
                    weight.assertIsEnabled().assertTextContains("100")
                    ok.performClick()
                    runOnIdle {
                        state.table.rowSizes shouldBe emptyMap()
                        state.table.columnSizes shouldBe emptyMap()
                    }
                    onAllNodes(hasTestTag("axis-modified"), useUnmergedTree = true).assertCountEquals(0)
                }
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
})
