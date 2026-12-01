package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.*
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class NewImageDefaultsUiTest : FreeSpec({
    "新しい画像の既定値は通常の表ツールバーから編集し、既存画像への適用を選択できる" {
        for (hasImage in listOf(false, true)) {
            val pref = AppPref(PrefStoreMock())
            val old = ProjectTable.ImageSettings(padding = ProjectTable.Padding(top = 1))
            pref.writeDefaultImageSettingsDurably(old)
            val table = ProjectTable(0, 1, 1, if (hasImage)
                listOf(ProjectTable.Cell(0, 0, "/a", settings = old)) else emptyList(), emptyList())
            val state = PicTsumuUiState(table)
            val calls = mutableListOf<Boolean>()
            try {
                runSkikoComposeUiTest(size = Size(640f, 640f)) {
                    setContent {
                        TestPicTsumuApp(state = state, preferences = pref, onChooseImage = { _, _ -> },
                            onResetTable = {}, onUpdateCellDefaults = { new, previous, apply, snapshot ->
                                previous shouldBe pref.defaultImageSettings()
                                snapshot shouldBe state.table.detached()
                                calls.add(apply)
                                pref.writeDefaultImageSettingsDurably(new)
                            })
                    }
                    val button = onNode(hasText(getString(Res.string.edit_cell_defaults)) and hasClickAction())
                    button.assertIsDisplayed()
                    runOnIdle { state.startSelection() }
                    button.assertDoesNotExist()
                    runOnIdle { state.endSelection(); state.select(Screen.Settings) }
                    button.assertDoesNotExist()
                    onNodeWithText(getString(Res.string.edit_cell_defaults)).assertDoesNotExist()
                    runOnIdle { state.select(Screen.Table) }
                    val ok = onNodeWithText(getString(Res.string.ok))
                    val cancel = onNodeWithText(getString(Res.string.cancel))
                    val topLabel = getString(Res.string.pref_cell_padding_top)
                    fun edit(value: String) {
                        button.performClick()
                        onNode(hasSetTextAction() and hasText(topLabel))
                            .performScrollTo().performTextReplacement(value)
                    }
                    edit("12")
                    runOnIdle { state.updateBusyReason(BusyReason.EDITING_TABLE) }
                    ok.assertIsNotEnabled()
                    runOnIdle { state.clearBusyReason(BusyReason.EDITING_TABLE) }
                    ok.assertIsEnabled()
                    cancel.performClick()
                    runOnIdle { calls.isEmpty() shouldBe true; pref.defaultImageSettings() shouldBe old }
                    edit("12")
                    ok.performClick()
                    if (hasImage) {
                        cancel.performClick()
                        runOnIdle { calls.isEmpty() shouldBe true; pref.defaultImageSettings() shouldBe old }
                        edit("12")
                        ok.performClick()
                        onNodeWithText(getString(Res.string.defaults_only)).performClick()
                        runOnIdle { calls shouldBe listOf(false) }
                        edit("13")
                        ok.performClick()
                        onNodeWithText(getString(Res.string.apply_to_existing)).performClick()
                        runOnIdle { calls shouldBe listOf(false, true); pref.defaultImageSettings().padding.top shouldBe 13L }
                    } else {
                        runOnIdle { calls shouldBe listOf(false); pref.defaultImageSettings().padding.top shouldBe 12L }
                    }
                }
            } finally {
                runBlocking { state.closeQueue() }
            }
        }
    }
})
