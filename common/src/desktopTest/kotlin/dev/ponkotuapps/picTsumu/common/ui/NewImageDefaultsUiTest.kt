@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.apply_to_existing
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_background_argb
import dev.ponkotuapps.picTsumu.common.resources.cell_defaults_title
import dev.ponkotuapps.picTsumu.common.resources.cell_section_color
import dev.ponkotuapps.picTsumu.common.resources.cell_section_padding
import dev.ponkotuapps.picTsumu.common.resources.cell_section_size_limit
import dev.ponkotuapps.picTsumu.common.resources.defaults_only
import dev.ponkotuapps.picTsumu.common.resources.edit_cell_defaults
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_bottom
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_left
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_right
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_top
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_size_limit_mode
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.table
import dev.ponkotuapps.picTsumu.common.ui.preference.SizeLimitModePreference
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class NewImageDefaultsUiTest : FreeSpec({
    "新しい画像の既定値は通常の表ツールバーから編集し、既存画像への適用を選択できる" {
        for (hasImage in listOf(false, true)) {
            val pref = AppPref(PrefStoreMock())
            val old = ProjectTable.ImageSettings(padding = ProjectTable.Padding(top = 1))
            pref.writeDefaultImageSettingsDurably(old)
            val table = ProjectTable(
                0,
                1,
                1,
                if (hasImage) {
                    listOf(ProjectTable.Cell(0, 0, "/a", settings = old))
                } else {
                    emptyList()
                },
                emptyList()
            )
            val state = PicTsumuUiState(table)
            val calls = mutableListOf<Boolean>()
            try {
                runSkikoComposeUiTest(size = Size(640f, 640f)) {
                    setContent {
                        TestPicTsumuScreen(
                            state = state,
                            preferences = pref,
                            onChooseImage = { _, _ -> },
                            onResetTable = {},
                            onUpdateCellDefaults = { new, previous, apply, snapshot ->
                                previous shouldBe pref.defaultImageSettings()
                                snapshot shouldBe state.table.detached()
                                calls.add(apply)
                                pref.writeDefaultImageSettingsDurably(new)
                            },
                        )
                    }
                    val button = onNode(hasText(getString(Res.string.edit_cell_defaults)) and hasClickAction())
                    button.assertIsDisplayed()
                    runOnIdle { state.startSelection() }
                    button.assertDoesNotExist()
                    runOnIdle {
                        state.endSelection()
                        state.select(Screen.Settings)
                    }
                    button.assertDoesNotExist()
                    onNodeWithText(getString(Res.string.edit_cell_defaults)).assertDoesNotExist()
                    runOnIdle { state.select(Screen.Table) }
                    val ok = onNodeWithText(getString(Res.string.ok))
                    val cancel = onNodeWithText(getString(Res.string.cancel))
                    val topLabel = getString(Res.string.pref_cell_padding_top)
                    val dialogTitle = getString(Res.string.cell_defaults_title)
                    val buttonLabel = getString(Res.string.edit_cell_defaults)
                    val headings = listOf(
                        Res.string.cell_defaults_title,
                        Res.string.cell_section_size_limit,
                        Res.string.cell_section_color,
                        Res.string.cell_section_padding
                    ).map { getString(it) }
                    val fields = listOf(
                        Res.string.pref_cell_size_limit_mode,
                        Res.string.cell_background_argb,
                        Res.string.pref_cell_padding_left,
                        Res.string.pref_cell_padding_right,
                        Res.string.pref_cell_padding_top,
                        Res.string.pref_cell_padding_bottom
                    ).map { getString(it) }
                    fun edit(value: String) {
                        button.performClick()
                        onNode(hasText(dialogTitle) and hasAnyAncestor(isDialog())).assertIsDisplayed()
                        onNode(hasText(buttonLabel) and hasAnyAncestor(isDialog())).assertDoesNotExist()
                        onAllNodes(
                            SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) and
                                hasAnyAncestor(isDialog())
                        )
                            .fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].single().text } shouldBe
                            headings
                        val positions = fields.map { label ->
                            onNode(hasText(label) and hasAnyAncestor(isDialog())).fetchSemanticsNode().positionInRoot.y
                        }
                        positions.zipWithNext().all { (a, b) -> a < b } shouldBe true
                        onNode(hasSetTextAction() and hasText(topLabel))
                            .performScrollTo().performTextReplacement(value)
                    }
                    edit("12")
                    runOnIdle { state.updateBusyReason(BusyReason.EDITING_TABLE) }
                    ok.assertIsNotEnabled()
                    runOnIdle { state.clearBusyReason(BusyReason.EDITING_TABLE) }
                    ok.assertIsEnabled()
                    cancel.performClick()
                    runOnIdle {
                        calls.isEmpty() shouldBe true
                        pref.defaultImageSettings() shouldBe old
                    }
                    edit("12")
                    ok.performClick()
                    if (hasImage) {
                        onNodeWithTag("cell-defaults-confirmation-scroll").assertIsDisplayed()
                        for (label in listOf(
                            Res.string.apply_to_existing,
                            Res.string.defaults_only,
                            Res.string.cancel
                        )) {
                            onNode(
                                hasText(getString(label)) and hasAnyAncestor(hasTestTag("scrollable-settings-footer"))
                            )
                                .assertIsDisplayed()
                        }
                        cancel.performClick()
                        runOnIdle {
                            calls.isEmpty() shouldBe true
                            pref.defaultImageSettings() shouldBe old
                        }
                        edit("12")
                        ok.performClick()
                        onNodeWithText(getString(Res.string.defaults_only)).performClick()
                        runOnIdle { calls shouldBe listOf(false) }
                        edit("13")
                        ok.performClick()
                        onNodeWithText(getString(Res.string.apply_to_existing)).performClick()
                        runOnIdle {
                            calls shouldBe listOf(false, true)
                            pref.defaultImageSettings().padding.top shouldBe 13L
                        }
                    } else {
                        runOnIdle {
                            calls shouldBe listOf(false)
                            pref.defaultImageSettings().padding.top shouldBe 12L
                        }
                    }
                }
            } finally {
                runBlocking { state.closeQueue() }
            }
        }
    }
    "ダイアログ内のサイズ制限行は親背景を透過し、ライト・ダーク双方の配色を維持する" {
        for (dark in listOf(false, true)) {
            val background = if (dark) Color(0xff30343b) else Color(0xffebe4f0)
            runSkikoComposeUiTest(size = Size(400f, 240f)) {
                setContent {
                    AppTheme(if (dark) AppColorsDarkHighContrast else AppColorsLightHighContrast) {
                        Box(Modifier.fillMaxWidth().background(background)) {
                            SizeLimitModePreference(ProjectTable.LimitMode.NONE, {}, true)
                        }
                    }
                }
                val row = onNodeWithText(getString(Res.string.pref_cell_size_limit_mode))
                row.assertIsDisplayed()
                val pixels = onRoot().captureToImage().toPixelMap()
                // 行の左右端近く、文字や矢印に重ならない位置を比較する。
                pixels[1, 16].toArgb() shouldBe background.toArgb()
                pixels[pixels.width - 2, 16].toArgb() shouldBe background.toArgb()
            }
        }
    }
})
