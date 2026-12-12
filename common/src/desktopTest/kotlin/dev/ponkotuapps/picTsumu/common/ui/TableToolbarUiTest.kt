@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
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
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.bulk_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_position
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_default
import dev.ponkotuapps.picTsumu.common.resources.choose_move_target
import dev.ponkotuapps.picTsumu.common.resources.execute
import dev.ponkotuapps.picTsumu.common.resources.finish_selection
import dev.ponkotuapps.picTsumu.common.resources.merge
import dev.ponkotuapps.picTsumu.common.resources.move
import dev.ponkotuapps.picTsumu.common.resources.move_image_right
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.reset_cell_settings
import dev.ponkotuapps.picTsumu.common.resources.reset_table
import dev.ponkotuapps.picTsumu.common.resources.reset_table_confirmation
import dev.ponkotuapps.picTsumu.common.resources.select_cells
import dev.ponkotuapps.picTsumu.common.resources.selected_count
import dev.ponkotuapps.picTsumu.common.resources.selection_actions
import dev.ponkotuapps.picTsumu.common.resources.swap
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightChic
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

/** アンチエイリアスされたアイコン・文字の内側に、指定の前景色が描かれていることを確認する。 */
private fun SemanticsNodeInteraction.assertTint(expected: Color) {
    val pixels = captureToImage().toPixelMap()
    (0 until pixels.height).any { y ->
        (0 until pixels.width).any { x ->
            val color = pixels[x, y]
            abs(color.red - expected.red) < .04f &&
                abs(color.green - expected.green) < .04f &&
                abs(color.blue - expected.blue) < .04f
        }
    } shouldBe true
}

@OptIn(ExperimentalTestApi::class)
internal class TableToolbarUiTest : FreeSpec(
    {
        "通常・セル選択・移動先選択のツールバーを区別し、初期化は通常時のみ可能" {
            val reset = getString(Res.string.reset_table)
            val select = getString(Res.string.select_cells)
            val finish = getString(Res.string.finish_selection)
            val move = getString(Res.string.move)
            val cancel = getString(Res.string.cancel)
            val menu = getString(Res.string.selection_actions)
            val confirmation = getString(Res.string.reset_table_confirmation)
            val selected = getString(Res.string.selected_count, "1")
            val cell = getString(Res.string.cell_position, "1", "1")
            fun assertColor(actual: Color, expected: Color) {
                (
                    abs(actual.red - expected.red) < .02f &&
                        abs(actual.green - expected.green) < .02f &&
                        abs(actual.blue - expected.blue) < .02f
                    ) shouldBe true
            }
            for (theme in listOf(AppTheme.Light, AppTheme.Dark, AppTheme.Chic, AppTheme.LightChic)) {
                val pref = AppPref(PrefStoreMock()).also { it.theme.set(theme) }
                val colors = when (theme) {
                    AppTheme.Light -> AppColorsLightHighContrast
                    AppTheme.Dark -> AppColorsDarkHighContrast
                    AppTheme.Chic -> AppColorsDarkChic
                    AppTheme.LightChic -> AppColorsLightChic
                    AppTheme.System -> error("Unexpected theme")
                }
                val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/test/image.png")), emptyList())
                val state = PicTsumuUiState(table)

                @Suppress("CanBeVal")
                var resetCount = 0
                try {
                    runComposeUiTest {
                        setContent {
                            TestPicTsumuScreen(
                                state = state,
                                preferences = pref,
                                onChooseImage = { _, _ -> },
                                onResetTable = { resetCount++ },
                                onMoveCells = { _, _, _ -> },
                            )
                        }
                        val toolbar = onNodeWithTag("table-toolbar")
                        val resetIcon = onNodeWithContentDescription(reset)
                        val selectButton = onNodeWithContentDescription(select)
                        fun assertCentered(
                            left: SemanticsNodeInteraction,
                            right: SemanticsNodeInteraction,
                            rightInset: Float = 0f,
                        ) {
                            val center = toolbar.fetchSemanticsNode().boundsInRoot.center.x
                            val start = left.fetchSemanticsNode().boundsInRoot.left
                            val end = right.fetchSemanticsNode().boundsInRoot.right + rightInset
                            (abs((start + end) / 2f - center) <= 1f) shouldBe true
                        }

                        fun toolbarPixel(): Color = toolbar.captureToImage().toPixelMap()[1, 1]
                        resetIcon.assertIsDisplayed()
                        selectButton.assertIsDisplayed()
                        onNodeWithText(select).assertDoesNotExist()
                        (
                            resetIcon.fetchSemanticsNode().boundsInRoot.left >= selectButton.fetchSemanticsNode()
                                .boundsInRoot.right
                            ) shouldBe true
                        onNodeWithText(reset).assertDoesNotExist()
                        // IconButtonは48dpのレイアウト枠の内側に40dpのセマンティクス領域を持つ。
                        val buttonSlotWidth = resetIcon.fetchSemanticsNode().boundsInRoot.center.x -
                            selectButton.fetchSemanticsNode().boundsInRoot.center.x
                        val defaultsButton =
                            onNodeWithText(getString(Res.string.cell_settings_default)).assertIsDisplayed()
                        assertCentered(
                            selectButton,
                            defaultsButton,
                            -(buttonSlotWidth - selectButton.fetchSemanticsNode().boundsInRoot.width) / 2f,
                        )
                        assertColor(toolbarPixel(), colors.bgToolbarNormal)
                        selectButton.assertTint(colors.fgMain)
                        resetIcon.assertTint(colors.fgMain)
                        selectButton.performClick()
                        resetIcon.assertDoesNotExist()
                        onNodeWithContentDescription(cell).performClick()
                        onNodeWithText(selected).assertIsDisplayed()
                        val finishIcon = onNodeWithContentDescription(finish).assertIsDisplayed()
                        onNodeWithText(finish).assertDoesNotExist()
                        (
                            finishIcon.fetchSemanticsNode().boundsInRoot.right <=
                                onNodeWithText(selected).fetchSemanticsNode()
                                    .boundsInRoot.left
                            ) shouldBe true
                        assertColor(toolbarPixel(), colors.bgToolbarMultiSelect)
                        finishIcon.assertTint(colors.fgMain)
                        onNodeWithText(selected).assertTint(colors.fgMain)
                        val menuIcon = onNodeWithContentDescription(menu).assertIsDisplayed()
                        onNodeWithText("⋮").assertDoesNotExist()
                        (
                            menuIcon.fetchSemanticsNode().boundsInRoot.left >=
                                onNodeWithText(selected).fetchSemanticsNode().boundsInRoot.right
                            ) shouldBe true
                        menuIcon.assertTint(colors.fgMain)
                        assertCentered(finishIcon, menuIcon)
                        menuIcon.performClick()
                        val actionsInOrder = listOf(
                            onNodeWithText(getString(Res.string.bulk_cell_settings)),
                            onNodeWithText(getString(Res.string.reset_cell_settings)),
                            onNodeWithText(getString(Res.string.merge)),
                            onNodeWithText(move),
                            onNodeWithText(getString(Res.string.swap)),
                            onNodeWithTag("selection-remove-divider"),
                            onNodeWithText(getString(Res.string.remove)),
                        )
                        actionsInOrder.zipWithNext().forEach { (above, below) ->
                            (
                                above.fetchSemanticsNode().boundsInRoot.bottom <=
                                    below.fetchSemanticsNode().boundsInRoot.top
                                ) shouldBe true
                        }
                        onNodeWithText(move).performClick()
                        val confirm = onNodeWithTag("confirm-destination").assertIsDisplayed().assertIsNotEnabled()
                        val instruction = onNodeWithText(getString(Res.string.choose_move_target)).assertIsDisplayed()
                        onNodeWithText(" → ").assertIsDisplayed()
                        onNodeWithText(getString(Res.string.execute)).assertIsDisplayed()
                        onNodeWithText(" ↔ ").assertDoesNotExist()
                        resetIcon.assertDoesNotExist()
                        assertColor(toolbarPixel(), colors.bgToolbarDestinationSelect)
                        val cancelIcon = onNodeWithContentDescription(cancel).assertIsDisplayed()
                        onNodeWithText(cancel).assertDoesNotExist()
                        cancelIcon.assertTint(colors.fgMain)
                        val toolbarBounds = toolbar.fetchSemanticsNode().boundsInRoot
                        val confirmBounds = confirm.fetchSemanticsNode().boundsInRoot
                        val viewport = onNodeWithTag("table-viewport").fetchSemanticsNode().boundsInRoot
                        val instructionBounds = instruction.fetchSemanticsNode().boundsInRoot
                        (abs(confirmBounds.center.x - toolbarBounds.center.x) <= 1f) shouldBe true
                        (abs(viewport.top - toolbarBounds.bottom) <= 1f) shouldBe true
                        (confirmBounds.top >= viewport.top && confirmBounds.bottom <= viewport.bottom) shouldBe true
                        (instructionBounds.right <= cancelIcon.fetchSemanticsNode().boundsInRoot.left) shouldBe true
                        (instructionBounds.top >= toolbarBounds.top) shouldBe true
                        (instructionBounds.bottom <= toolbarBounds.bottom) shouldBe true
                        (confirmBounds.top >= toolbarBounds.bottom) shouldBe true
                        onNodeWithContentDescription(getString(Res.string.move_image_right, "1")).performClick()
                        confirm.assertIsEnabled()
                        confirm.assertTint(colors.fgBorder)
                        confirm.assertTint(colors.fgSelection)
                        confirm.assertTint(colors.fgDestination)
                        confirm.assertTint(colors.bgSelection)
                        confirm.assertTint(colors.bgDestination)
                        cancelIcon.performClick()
                        onNodeWithTag("confirm-destination").assertDoesNotExist()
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
        "通常ツールバーの画像ボタンと既定値テキストボタンは同じ前景色を使用する" {
            for (theme in listOf(AppTheme.Light, AppTheme.Dark, AppTheme.Chic, AppTheme.LightChic)) {
                val pref = AppPref(PrefStoreMock()).also { it.theme.set(theme) }
                val colors = when (theme) {
                    AppTheme.Light -> AppColorsLightHighContrast
                    AppTheme.Dark -> AppColorsDarkHighContrast
                    AppTheme.Chic -> AppColorsDarkChic
                    AppTheme.LightChic -> AppColorsLightChic
                    AppTheme.System -> error("Unexpected theme")
                }
                val state = PicTsumuUiState()
                try {
                    runComposeUiTest {
                        setContent {
                            TestPicTsumuScreen(
                                state = state,
                                preferences = pref,
                                onChooseImage = { _, _ -> },
                                onResetTable = {},
                                onUpdateCellDefaults = { _, _, _, _ -> },
                            )
                        }
                        onNodeWithContentDescription(getString(Res.string.select_cells)).assertTint(colors.fgMain)
                        onNodeWithText(getString(Res.string.cell_settings_default)).assertTint(colors.fgMain)
                        val background = colors.bgToolbarNormal
                        onNodeWithContentDescription(getString(Res.string.reset_table))
                            .assertTint(colors.fgMain.copy(alpha = .38f).compositeOver(background))
                    }
                } finally {
                    runBlocking { state.closeQueue() }
                }
            }
        }
    },
)
