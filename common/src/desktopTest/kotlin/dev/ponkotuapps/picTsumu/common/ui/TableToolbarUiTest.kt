package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.*
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
class TableToolbarUiTest : FreeSpec({
    "通常・セル選択・移動先選択のツールバーを区別し、初期化は通常時のみ可能" {
        val reset = getString(Res.string.reset_table)
        val select = getString(Res.string.select_cells)
        val finish = getString(Res.string.finish_selection)
        val move = getString(Res.string.move)
        val cancel = getString(Res.string.cancel)
        val menu = getString(Res.string.selection_actions)
        val moveTitle = getString(Res.string.choose_move_target)
        val confirmation = getString(Res.string.reset_table_confirmation)
        val selected = getString(Res.string.selected_count, "1")
        val cell = getString(Res.string.cell_position, "1", "1")
        fun assertColor(actual: Color, expected: Color) {
            (abs(actual.red - expected.red) < .02f &&
                abs(actual.green - expected.green) < .02f &&
                abs(actual.blue - expected.blue) < .02f) shouldBe true
        }
        for (theme in listOf(AppTheme.Light, AppTheme.Dark)) {
            val pref = AppPref(PrefStoreMock()).also { it.theme.set(theme) }
            val scheme = if (theme == AppTheme.Light) lightColorScheme() else darkColorScheme()
            val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/test/image.png")), emptyList())
            val state = PicTsumuUiState(table)
            var resetCount = 0
            try {
                runComposeUiTest {
                    setContent {
                        PicTsumuApp(state = state, preferences = pref, onChooseImage = { _, _ -> },
                            onResetTable = { resetCount++ }, onMoveCells = { _, _, _ -> })
                    }
                    val toolbar = onNodeWithTag("table-toolbar")
                    val resetIcon = onNodeWithContentDescription(reset)
                    val selectButton = onNodeWithContentDescription(select)
                    fun assertCentered(left: SemanticsNodeInteraction, right: SemanticsNodeInteraction, rightInset: Float = 0f) {
                        val center = toolbar.fetchSemanticsNode().boundsInRoot.center.x
                        val start = left.fetchSemanticsNode().boundsInRoot.left
                        val end = right.fetchSemanticsNode().boundsInRoot.right + rightInset
                        (abs((start + end) / 2f - center) <= 1f) shouldBe true
                    }
                    fun toolbarPixel(): Color = toolbar.captureToImage().toPixelMap()[1, 1]
                    resetIcon.assertIsDisplayed()
                    selectButton.assertIsDisplayed()
                    onNodeWithText(select).assertDoesNotExist()
                    (resetIcon.fetchSemanticsNode().boundsInRoot.left >= selectButton.fetchSemanticsNode().boundsInRoot.right) shouldBe true
                    onNodeWithText(reset).assertDoesNotExist()
                    assertCentered(selectButton, resetIcon)
                    // IconButtonは48dpのレイアウト枠の内側に40dpのセマンティクス領域を持つ。
                    val buttonSlotWidth = resetIcon.fetchSemanticsNode().boundsInRoot.center.x -
                        selectButton.fetchSemanticsNode().boundsInRoot.center.x
                    assertColor(toolbarPixel(), Color.Gray.copy(alpha = .3f).compositeOver(scheme.surface))
                    selectButton.performClick()
                    resetIcon.assertDoesNotExist()
                    onNodeWithContentDescription(cell).performClick()
                    onNodeWithText(selected).assertIsDisplayed()
                    val finishIcon = onNodeWithContentDescription(finish).assertIsDisplayed()
                    onNodeWithText(finish).assertDoesNotExist()
                    (finishIcon.fetchSemanticsNode().boundsInRoot.right <= onNodeWithText(selected).fetchSemanticsNode().boundsInRoot.left) shouldBe true
                    assertColor(toolbarPixel(), scheme.primaryContainer)
                    val menuIcon = onNodeWithContentDescription(menu).assertIsDisplayed()
                    onNodeWithText("⋮").assertDoesNotExist()
                    (menuIcon.fetchSemanticsNode().boundsInRoot.left >= onNodeWithText(selected).fetchSemanticsNode().boundsInRoot.right) shouldBe true
                    assertCentered(finishIcon, menuIcon)
                    menuIcon.performClick()
                    onNodeWithText(move).performClick()
                    onNodeWithText(moveTitle).assertIsDisplayed()
                    resetIcon.assertDoesNotExist()
                    assertColor(toolbarPixel(), scheme.tertiaryContainer)
                    val cancelIcon = onNodeWithContentDescription(cancel).assertIsDisplayed()
                    onNodeWithText(cancel).assertDoesNotExist()
                    assertCentered(onNodeWithText(moveTitle), cancelIcon,
                        (buttonSlotWidth - cancelIcon.fetchSemanticsNode().boundsInRoot.width) / 2f)
                    cancelIcon.performClick()
                    onNodeWithContentDescription(finish).performClick()
                    resetIcon.assertIsDisplayed()
                    resetIcon.performClick()
                    onNodeWithText(confirmation).assertIsDisplayed()
                    onNodeWithText(cancel).performClick()
                    runOnIdle { resetCount shouldBe 0 }
                    resetIcon.performClick()
                    onNodeWithText(reset).performClick()
                    runOnIdle { resetCount shouldBe 1 }
                }
            } finally {
                runBlocking { state.closeQueue() }
            }
        }
    }
})
