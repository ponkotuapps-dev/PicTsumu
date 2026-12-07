@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_frame_bottom
import dev.ponkotuapps.picTsumu.common.resources.output_frame_color_argb
import dev.ponkotuapps.picTsumu.common.resources.output_frame_left
import dev.ponkotuapps.picTsumu.common.resources.output_frame_right
import dev.ponkotuapps.picTsumu.common.resources.output_frame_top
import dev.ponkotuapps.picTsumu.common.resources.output_image_padding
import dev.ponkotuapps.picTsumu.common.resources.output_inner_frame
import dev.ponkotuapps.picTsumu.common.resources.output_layout
import dev.ponkotuapps.picTsumu.common.resources.output_layout_empty_cells
import dev.ponkotuapps.picTsumu.common.resources.output_layout_gaps
import dev.ponkotuapps.picTsumu.common.resources.output_layout_overall
import dev.ponkotuapps.picTsumu.common.resources.output_outer_frame
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_column_width
import dev.ponkotuapps.picTsumu.common.resources.pref_empty_row_height
import dev.ponkotuapps.picTsumu.common.resources.pref_preview_max_pixels
import dev.ponkotuapps.picTsumu.common.ui.dialog.OutputLayoutDialog
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class OutputLayoutMinimumsUiTest : FreeSpec({
    "全体レイアウトの見出しと項目の順序を統一し、左右上下を正しく保存する" {
        var confirmed: ProjectTable.OutputSettings? = null
        runSkikoComposeUiTest(size = Size(400f, 640f)) {
            setContent {
                MaterialTheme {
                    OutputLayoutDialog(ProjectTable.OutputSettings(), true, {}, 0, 0) { output, _, _ ->
                        confirmed = output
                    }
                }
            }
            val headings = listOf(
                Res.string.output_layout,
                Res.string.output_layout_overall,
                Res.string.output_outer_frame,
                Res.string.output_inner_frame,
                Res.string.output_layout_gaps,
                Res.string.output_image_padding,
                Res.string.output_layout_empty_cells
            ).map { getString(it) }
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading) and hasAnyAncestor(isDialog()))
                .fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].single().text } shouldBe headings
            for ((frame, base) in listOf(Res.string.output_outer_frame to 10, Res.string.output_inner_frame to 20)) {
                val name = getString(frame)
                onNodeWithText(
                    getString(Res.string.output_frame_color_argb, name)
                ).performScrollTo().assertIsDisplayed()
                for ((index, field) in listOf(
                    Res.string.output_frame_left,
                    Res.string.output_frame_right,
                    Res.string.output_frame_top,
                    Res.string.output_frame_bottom
                ).withIndex()) {
                    onNode(hasText(getString(field, name)) and hasSetTextAction())
                        .performScrollTo().performTextReplacement((base + index).toString())
                }
            }
            onNodeWithText(getString(Res.string.ok)).performClick()
            runOnIdle {
                val result = checkNotNull(confirmed) { "Output layout was not confirmed" }
                result.outer shouldBe ProjectTable.Padding(10, 12, 11, 13)
                result.innerFrame shouldBe ProjectTable.Padding(20, 22, 21, 23)
            }
        }
    }
    "空セルの最低寸法は全体レイアウトで確定した時だけ更新される" {
        val pref = AppPref(PrefStoreMock())
        pref.setEmptyCellMinimums(12, 34)
        val state = PicTsumuUiState()
        try {
            state.select(Screen.Settings)
            runSkikoComposeUiTest(size = Size(640f, 640f)) {
                setContent {
                    TestPicTsumuScreen(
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
                width.performScrollTo().assertTextContains("12")
                height.performScrollTo().assertTextContains("34")
                width.performTextReplacement("56")
                height.performTextReplacement("-1")
                ok.assertIsNotEnabled()
                height.performTextReplacement("78")
                ok.assertIsEnabled()
                runOnIdle { pref.layoutOptions() shouldBe LayoutOptions(34f, 12f) }
                onNodeWithText(getString(Res.string.cancel)).performClick()
                runOnIdle { pref.layoutOptions() shouldBe LayoutOptions(34f, 12f) }
                layout.performClick()
                width.performScrollTo().assertTextContains("12").performTextReplacement("56")
                height.performScrollTo().assertTextContains("34").performTextReplacement("78")
                ok.performClick()
                runOnIdle { pref.layoutOptions() shouldBe LayoutOptions(78f, 56f) }
                layout.performClick()
                width.performScrollTo().assertTextContains("56")
                height.performScrollTo().assertTextContains("78")
                onNodeWithText(getString(Res.string.cancel)).performClick()
            }
        } finally {
            runBlocking { state.closeQueue() }
        }
    }
})
