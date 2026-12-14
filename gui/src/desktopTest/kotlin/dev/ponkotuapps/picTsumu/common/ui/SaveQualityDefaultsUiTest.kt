@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_jpeg_quality_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_output_format
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression
import dev.ponkotuapps.picTsumu.common.resources.pref_png_compression_desc
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality
import dev.ponkotuapps.picTsumu.common.resources.pref_webp_quality_desc
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.table
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class SaveQualityDefaultsUiTest : FreeSpec({
    "全形式で初期値と説明を表示し、空欄を既定値として保存できる" {
        val table = ProjectTable(
            0,
            1,
            1,
            listOf(
                ProjectTable.Cell(
                    0,
                    0,
                    "/a",
                    sourceSize = ProjectTable.SourceSize(20, 20)
                )
            ),
            emptyList(),
            output = ProjectTable.OutputSettings(pngCompressionLevel = null)
        )
        val state = PicTsumuUiState(table)
        var saved: ProjectTable.OutputSettings? = null
        try {
            state.select(Screen.Save)
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(600.dp, 500.dp)) {
                        TestPicTsumuScreen(
                            state = state,
                            onOutputSettingsChange = state::updateOutputSettings,
                            onSave = { saved = state.table.output }
                        )
                    }
                }
                val input = onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
                fun currentValue(value: Int) = onNodeWithText(value.toString(), useUnmergedTree = true)
                val ok = onNode(hasText(getString(Res.string.ok)) and hasAnyAncestor(isDialog()))
                val cancel = onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog()))
                val save = onNodeWithTag("save-output")
                val formats = listOf(
                    Triple(ProjectTable.OutputFormat.PNG, Res.string.pref_png_compression_desc, 3),
                    Triple(ProjectTable.OutputFormat.JPEG, Res.string.pref_jpeg_quality_desc, 65),
                    Triple(ProjectTable.OutputFormat.WEBP, Res.string.pref_webp_quality_desc, 70),
                )
                for ((format, description, other) in formats) {
                    onNodeWithText(getString(Res.string.pref_output_format)).performScrollTo().performClick()
                    onNode(hasText(format.name) and hasClickAction() and hasAnyAncestor(isPopup())).performClick()
                    val title = getString(
                        when (format) {
                            ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression
                            ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality
                            ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality
                        }
                    )
                    val quality = onNodeWithText(title).performScrollTo()
                    currentValue(format.defaultEncodingValue).assertExists()
                    val layouts = mutableListOf<TextLayoutResult>()
                    currentValue(
                        format.defaultEncodingValue
                    ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    layouts.single().layoutInput.style.fontSize shouldBe 16.sp
                    onNodeWithText(getString(description)).assertExists()
                    onNode(hasSetTextAction()).assertDoesNotExist()
                    quality.performClick()
                    input.performTextReplacement(other.toString())
                    ok.assertIsEnabled()
                    input.performTextReplacement("999")
                    ok.assertIsNotEnabled()
                    runOnIdle {
                        state.table.output.let {
                            when (format) {
                                ProjectTable.OutputFormat.PNG -> it.pngCompressionLevel ?: format.defaultEncodingValue
                                ProjectTable.OutputFormat.JPEG -> it.jpegQuality
                                ProjectTable.OutputFormat.WEBP -> it.webpQuality
                            }
                        } shouldBe format.defaultEncodingValue
                    }
                    cancel.performClick()
                    currentValue(format.defaultEncodingValue).assertExists()
                    quality.performClick()
                    input.performTextReplacement(other.toString())
                    ok.performClick()
                    currentValue(other).assertExists()
                    quality.performClick()
                    input.performTextReplacement("")
                    ok.assertIsEnabled().performClick()
                    currentValue(format.defaultEncodingValue).assertExists()
                    waitUntil(timeoutMillis = 10_000) { runCatching { save.assertIsEnabled() }.isSuccess }
                    runOnIdle { saved = null }
                    save.performClick()
                    waitUntil(timeoutMillis = 10_000) { saved != null }
                    runOnIdle {
                        val output = requireNotNull(saved)
                        val actual = when (format) {
                            ProjectTable.OutputFormat.PNG -> output.pngCompressionLevel
                            ProjectTable.OutputFormat.JPEG -> output.jpegQuality
                            ProjectTable.OutputFormat.WEBP -> output.webpQuality
                        }
                        actual shouldBe format.defaultEncodingValue
                    }
                }
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
