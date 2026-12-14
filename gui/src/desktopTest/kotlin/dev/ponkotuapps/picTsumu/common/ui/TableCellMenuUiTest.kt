@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.moveTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.choose_image
import dev.ponkotuapps.picTsumu.common.resources.remove
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class TableCellMenuUiTest : FreeSpec({
    "空セルの右クリックは画像選択を直接起動せず、長押しと同じメニューを表示する" {
        val state = PicTsumuUiState()
        var picked = 0
        try {
            runComposeUiTest {
                setContent { TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> picked++ }) }
                val choose = getString(Res.string.choose_image)
                val cell = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1") + ". " + choose)
                val cancel = getString(Res.string.cancel)
                cell.performMouseInput { rightClick(center) }
                onNodeWithText(choose).assertIsDisplayed()
                runOnIdle { picked shouldBe 0 }
                onNodeWithText(cancel).performClick()
                cell.performTouchInput { longClick(center) }
                onNodeWithText(choose).assertIsDisplayed()
                onNodeWithText(cancel).performClick()
                cell.performMouseInput { click(center) }
                runOnIdle { picked shouldBe 1 }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "画像入りセルでも右クリックでメニューを開き選択モードでは開かない" {
        val state = PicTsumuUiState(
            ProjectTable(
                0,
                1,
                1,
                listOf(ProjectTable.Cell(0, 0, "/test/image.png")),
                emptyList()
            )
        )
        try {
            runComposeUiTest {
                setContent {
                    TestPicTsumuScreen(
                        state = state,
                        onChooseImage = { _, _ -> },
                        onRemoveImage = { _, _ -> },
                    )
                }
                val cell = onNodeWithContentDescription(getString(Res.string.cell_position, "1", "1"))
                val remove = getString(Res.string.remove)
                cell.performMouseInput { rightClick(center) }
                onNodeWithText(remove).assertIsDisplayed()
                onNodeWithText(getString(Res.string.cancel)).performClick()
                cell.performMouseInput {
                    moveTo(center)
                    press(MouseButton.Secondary)
                    moveTo(center + Offset(width * .4f, 0f), delayMillis = 200)
                    release(MouseButton.Secondary)
                }
                onNodeWithText(remove).assertDoesNotExist()
                runOnIdle { state.startSelection() }
                cell.performMouseInput { rightClick(center) }
                onNodeWithText(remove).assertDoesNotExist()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
