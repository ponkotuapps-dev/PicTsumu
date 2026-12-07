package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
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
import dev.ponkotuapps.picTsumu.common.resources.axis_pixels
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_below
import dev.ponkotuapps.picTsumu.common.resources.grid_insert_right
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_column
import dev.ponkotuapps.picTsumu.common.resources.grid_remove_row
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.positive_integer_required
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
                onNodeWithText(getString(Res.string.axis_auto)).performClick()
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
    "指定値は常に表示し、自動モードは入力値に関係なく確定できる" {
        val state = PicTsumuUiState()
        try {
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent { TestPicTsumuScreen(state) }
                for (axis in listOf("row", "column")) {
                    onAllNodes(hasTestTag("axis-$axis-0"))[0].performClick()
                    val field = onNodeWithText(getString(Res.string.axis_pixels))
                    val ok = onNodeWithText(getString(Res.string.ok))
                    val error = onNodeWithText(getString(Res.string.positive_integer_required))
                    field.assertIsDisplayed().assertIsNotEnabled()
                    ok.assertIsEnabled()
                    error.assertDoesNotExist()
                    onNodeWithText(getString(Res.string.axis_auto)).performClick()
                    onNodeWithText(getString(Res.string.axis_fixed)).performClick()
                    field.assertIsEnabled().performTextReplacement("-1")
                    ok.assertIsNotEnabled()
                    error.assertExists()
                    onNodeWithText(getString(Res.string.axis_fixed)).performClick()
                    onNodeWithText(getString(Res.string.axis_at_least)).performClick()
                    field.assertIsEnabled().assertTextContains("-1")
                    ok.assertIsNotEnabled()
                    onNodeWithText(getString(Res.string.axis_at_least)).performClick()
                    onNodeWithText(getString(Res.string.axis_auto)).performClick()
                    field.assertIsDisplayed().assertIsNotEnabled().assertTextContains("-1")
                    error.assertDoesNotExist()
                    ok.assertIsEnabled().performClick()
                    runOnIdle {
                        state.table.rowSizes shouldBe emptyMap()
                        state.table.columnSizes shouldBe emptyMap()
                    }
                }
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
})
