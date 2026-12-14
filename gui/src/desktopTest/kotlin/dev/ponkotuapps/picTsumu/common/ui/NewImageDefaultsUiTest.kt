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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.apply_to_existing
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.cell_settings_default
import dev.ponkotuapps.picTsumu.common.resources.cell_vertical_align
import dev.ponkotuapps.picTsumu.common.resources.defaults_only
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_size_limit
import dev.ponkotuapps.picTsumu.common.ui.dialog.textId
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsDarkHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalTestApi::class)
internal class NewImageDefaultsUiTest : FreeSpec(
    {
        "新しい画像の既定値は通常の表ツールバーから編集し、既存画像への適用を選択できる" {
            for (hasImage in listOf(false, true)) {
                val pref = AppPref(PrefStoreMock())
                val old = ProjectTable.ImageSettings(verticalAlign = 1)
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
                    emptyList(),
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
                        val button = onNode(hasText(getString(Res.string.cell_settings_default)) and hasClickAction())
                        button.assertIsDisplayed()
                        runOnIdle { state.startSelection() }
                        button.assertDoesNotExist()
                        runOnIdle {
                            state.endSelection()
                            state.select(Screen.Settings)
                        }
                        button.assertDoesNotExist()
                        onNodeWithText(getString(Res.string.cell_settings_default)).assertDoesNotExist()
                        runOnIdle { state.select(Screen.Table) }
                        val ok = onNodeWithText(getString(Res.string.ok))
                        val cancel = onNodeWithText(getString(Res.string.cancel))
                        val topLabel = getString(Res.string.cell_vertical_align)
                        val dialogTitle = getString(Res.string.cell_settings_default)
                        val buttonLabel = getString(Res.string.cell_settings_default)
                        fun edit(value: String) {
                            button.performClick()
                            onNode(hasText(dialogTitle) and hasAnyAncestor(isDialog())).assertIsDisplayed()
                            onNode(
                                hasText(buttonLabel) and hasClickAction() and hasAnyAncestor(isDialog()),
                            ).assertDoesNotExist()
                            onNode(hasContentDescription(topLabel) and hasAnyAncestor(isDialog()))
                                .performScrollTo().performSemanticsAction(
                                    SemanticsActions.SetProgress,
                                ) { it(value.toFloat()) }
                        }
                        edit("2")
                        runOnIdle { state.updateBusyReason(BusyReason.EDITING_TABLE) }
                        ok.assertIsNotEnabled()
                        runOnIdle { state.clearBusyReason(BusyReason.EDITING_TABLE) }
                        ok.assertIsEnabled()
                        cancel.performClick()
                        runOnIdle {
                            calls.isEmpty() shouldBe true
                            pref.defaultImageSettings() shouldBe old
                        }
                        edit("2")
                        ok.performClick()
                        if (hasImage) {
                            onNodeWithTag("cell-defaults-confirmation-scroll").assertIsDisplayed()
                            for (label in listOf(
                                Res.string.apply_to_existing,
                                Res.string.defaults_only,
                                Res.string.cancel,
                            )) {
                                onNode(
                                    hasText(getString(label)) and
                                        hasAnyAncestor(hasTestTag("scrollable-settings-footer")),
                                )
                                    .assertIsDisplayed()
                            }
                            cancel.performClick()
                            runOnIdle {
                                calls.isEmpty() shouldBe true
                                pref.defaultImageSettings() shouldBe old
                            }
                            edit("2")
                            ok.performClick()
                            onNodeWithText(getString(Res.string.defaults_only)).performClick()
                            runOnIdle { calls shouldBe listOf(false) }
                            edit("3")
                            ok.performClick()
                            onNodeWithText(getString(Res.string.apply_to_existing)).performClick()
                            runOnIdle {
                                calls shouldBe listOf(false, true)
                                pref.defaultImageSettings().verticalAlign shouldBe 3
                            }
                        } else {
                            runOnIdle {
                                calls shouldBe listOf(false)
                                pref.defaultImageSettings().verticalAlign shouldBe 2
                            }
                        }
                    }
                } finally {
                    state.closeQueue()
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
                                PreferencePanel(backgroundColor = Color.Transparent) {
                                    PreferenceSpinner(
                                        value = ProjectTable.LimitMode.INPUT_IMAGE,
                                        onValueChange = {},
                                        items = ProjectTable.LimitMode.entries,
                                        title = stringResource(Res.string.output_size_limit),
                                        itemTextProvider = { stringResource(it.textId) },
                                    )
                                }
                            }
                        }
                    }
                    val row = onNodeWithText(getString(Res.string.output_size_limit))
                    row.assertIsDisplayed()
                    val pixels = onRoot().captureToImage().toPixelMap()
                    // 行の左右端近く、文字や矢印に重ならない位置を比較する。
                    pixels[1, 16].toArgb() shouldBe background.toArgb()
                    pixels[pixels.width - 2, 16].toArgb() shouldBe background.toArgb()
                }
            }
        }
    },
)
