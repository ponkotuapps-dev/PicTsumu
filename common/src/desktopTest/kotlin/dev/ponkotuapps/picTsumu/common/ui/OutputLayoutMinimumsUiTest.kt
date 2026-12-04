package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.*
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class OutputLayoutMinimumsUiTest : FreeSpec({
    "空セルの最低寸法は全体レイアウトで確定した時だけ更新される" {
        val pref = AppPref(PrefStoreMock())
        pref.setEmptyCellMinimums(12, 34)
        val state = PicTsumuUiState()
        try {
            state.select(Screen.Settings)
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent {
                    TestPicTsumuApp(
                        state = state,
                        preferences = pref,
                        onOutputSettingsChange = state::updateOutputSettings,
                    )
                }
                onNodeWithText(getString(Res.string.pref_empty_column_width)).assertDoesNotExist()
                onNodeWithText(getString(Res.string.pref_empty_row_height)).assertDoesNotExist()
                onNodeWithText(getString(Res.string.pref_preview_max_pixels)).assertExists()
                runOnIdle { state.select(Screen.Save) }
                val layout = onNodeWithText(getString(Res.string.output_layout))
                val width = onNodeWithTag("empty-cell-min-width")
                val height = onNodeWithTag("empty-cell-min-height")
                val ok = onNodeWithText(getString(Res.string.ok))
                layout.performClick()
                width.assertTextContains("12")
                height.assertTextContains("34")
                width.performTextReplacement("56")
                height.performTextReplacement("-1")
                ok.assertIsNotEnabled()
                height.performTextReplacement("78")
                ok.assertIsEnabled()
                runOnIdle { pref.layoutOptions() shouldBe LayoutOptions(34f, 12f) }
                onNodeWithText(getString(Res.string.cancel)).performClick()
                runOnIdle { pref.layoutOptions() shouldBe LayoutOptions(34f, 12f) }
                layout.performClick()
                width.assertTextContains("12").performTextReplacement("56")
                height.assertTextContains("34").performTextReplacement("78")
                ok.performClick()
                runOnIdle { pref.layoutOptions() shouldBe LayoutOptions(78f, 56f) }
                layout.performClick()
                width.assertTextContains("56")
                height.assertTextContains("78")
                onNodeWithText(getString(Res.string.cancel)).performClick()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
})
