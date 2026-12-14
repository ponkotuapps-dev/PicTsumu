@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.LayoutOptions
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.input_scale_dimensions
import dev.ponkotuapps.picTsumu.common.resources.input_scale_label
import dev.ponkotuapps.picTsumu.common.resources.input_scale_min
import dev.ponkotuapps.picTsumu.common.resources.input_scale_no_down
import dev.ponkotuapps.picTsumu.common.resources.input_scale_no_up
import dev.ponkotuapps.picTsumu.common.resources.input_scale_ratio
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.output_divider_color
import dev.ponkotuapps.picTsumu.common.resources.output_divider_horizontal
import dev.ponkotuapps.picTsumu.common.resources.output_divider_thickness
import dev.ponkotuapps.picTsumu.common.resources.output_divider_vertical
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
    "入力画像のスライダーの左右の比率を表示して確定する" {
        var confirmed: ProjectTable.SizeLimit? = null
        val fixed = ProjectTable.AxisSizeMode.FIXED
        val table = ProjectTable(
            0,
            2,
            1,
            listOf(
                ProjectTable.Cell(0, 0, "/a", sourceSize = ProjectTable.SourceSize(50, 50)),
                ProjectTable.Cell(1, 0, "/b", sourceSize = ProjectTable.SourceSize(200, 200)),
            ),
            emptyList(),
            columnSizes = (0..1).associateWith { ProjectTable.AxisSize(fixed, 100) },
            rowSizes = mapOf(0 to ProjectTable.AxisSize(fixed, 100)),
        )
        runSkikoComposeUiTest(size = Size(320f, 640f)) {
            setContent {
                WithTestDispatchers {
                    MaterialTheme {
                        OutputLayoutDialog(table, true, {}, 0, 0) { output, _, _ ->
                            confirmed = output.sizeLimit
                        }
                    }
                }
            }
            val start = getString(Res.string.input_scale_min)
            val middle = getString(Res.string.input_scale_no_up)
            val end = getString(Res.string.input_scale_no_down)
            fun assertSize(ratio: String, width: Int, height: Int) {
                val label = runBlocking {
                    val size = getString(Res.string.input_scale_dimensions, width, height)
                    getString(Res.string.input_scale_label, ratio, size)
                }
                waitUntil(timeoutMillis = 10_000) {
                    runCatching { onNodeWithTag("input-scale-label").assertTextContains(label) }.isSuccess
                }
                onNodeWithText(label).performScrollTo().assertIsDisplayed()
                val textBounds = onNodeWithTag("input-scale-label").fetchSemanticsNode().boundsInRoot
                val sliderBounds = onNodeWithTag("input-scale-slider").fetchSemanticsNode().boundsInRoot
                (textBounds.bottom <= sliderBounds.top) shouldBe true
            }
            assertSize(middle, 100, 50)
            val slider = onNodeWithTag("input-scale-slider")
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
            assertSize(getString(Res.string.input_scale_ratio, start, 3, 7, middle), 80, 40)
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(17f) }
            val rightRatio = getString(Res.string.input_scale_ratio, middle, 3, 7, end)
            assertSize(rightRatio, 310, 155)
            val outerLeft = getString(Res.string.output_frame_left, getString(Res.string.output_outer_frame))
            onNode(hasText(outerLeft) and hasSetTextAction()).performScrollTo().performTextReplacement("20")
            assertSize(rightRatio, 341, 155)
            val verticalDivider = getString(Res.string.output_divider_vertical)
            val thickness = getString(Res.string.output_divider_thickness, verticalDivider)
            onNode(hasText(thickness) and hasSetTextAction()).performScrollTo().performTextReplacement("10")
            assertSize(rightRatio, 341, 155)
            onAllNodesWithTag("argb-select")[3].performScrollTo().performClick()
            onNodeWithTag("argb-hex").performTextReplacement("80123456")
            onNode(
                hasText(getString(Res.string.ok)) and
                    hasAnyAncestor(isDialog() and hasAnyDescendant(hasTestTag("argb-hex"))),
            ).performClick()
            assertSize(rightRatio, 388, 155)
            onAllNodesWithTag("argb-clear")[3].performScrollTo().performClick()
            assertSize(rightRatio, 341, 155)
            onNodeWithText(getString(Res.string.ok)).performClick()
            runOnIdle { confirmed shouldBe ProjectTable.SizeLimit(inputRatio = 17) }
        }
    }
    "全体レイアウトの見出しと項目の順序を統一し、左右上下を正しく保存する" {
        var confirmed: ProjectTable.OutputSettings? = null
        runSkikoComposeUiTest(size = Size(400f, 640f)) {
            setContent {
                MaterialTheme {
                    OutputLayoutDialog(
                        ProjectTable(
                            0,
                            1,
                            1,
                            emptyList(),
                            emptyList(),
                            ProjectTable.OutputSettings(
                                verticalDivider = ProjectTable.Divider(2, 0xff123456),
                                horizontalDivider = ProjectTable.Divider(3, 0x80112233),
                            ),
                        ),
                        true,
                        {},
                        0,
                        0,
                    ) { output, _, _ ->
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
                Res.string.output_divider_vertical,
                Res.string.output_divider_horizontal,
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
            val dividers = listOf(Res.string.output_divider_vertical to 7, Res.string.output_divider_horizontal to 9)
            for ((divider, value) in dividers) {
                val title = getString(divider)
                onNodeWithText(getString(Res.string.output_divider_color, title)).performScrollTo().assertIsDisplayed()
                onNode(hasText(getString(Res.string.output_divider_thickness, title)) and hasSetTextAction())
                    .performScrollTo().performTextReplacement(value.toString())
            }
            onNodeWithContentDescription("#FF123456").performScrollTo().assertIsDisplayed()
            onNodeWithContentDescription("#80112233").performScrollTo().assertIsDisplayed()
            onAllNodesWithTag("argb-clear")[3].performScrollTo().performClick()
            onNodeWithText(getString(Res.string.ok)).performClick()
            runOnIdle {
                val result = checkNotNull(confirmed) { "Output layout was not confirmed" }
                result.outer shouldBe ProjectTable.Padding(10, 12, 11, 13)
                result.innerFrame shouldBe ProjectTable.Padding(20, 22, 21, 23)
                result.verticalDivider shouldBe ProjectTable.Divider(7, 0)
                result.horizontalDivider shouldBe ProjectTable.Divider(9, 0x80112233)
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
