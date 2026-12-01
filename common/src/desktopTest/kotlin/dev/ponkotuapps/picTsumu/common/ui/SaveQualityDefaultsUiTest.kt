package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.*
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class SaveQualityDefaultsUiTest : FreeSpec({
    "全形式で初期値と説明を表示し、空欄を既定値として保存できる" {
        val table = ProjectTable(0, 1, 1, listOf(ProjectTable.Cell(0, 0, "/a",
            sourceSize = ProjectTable.SourceSize(20, 20))), emptyList(),
            output = ProjectTable.OutputSettings(pngCompressionLevel = null))
        val state = PicTsumuUiState(table)
        var saved: ProjectTable.OutputSettings? = null
        try {
            state.select(Screen.Save)
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(600.dp, 500.dp)) {
                        TestPicTsumuApp(state = state, onOutputSettingsChange = state::updateOutputSettings,
                            onSave = { saved = state.table.output })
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
                    val title = getString(when (format) {
                        ProjectTable.OutputFormat.PNG -> Res.string.pref_png_compression
                        ProjectTable.OutputFormat.JPEG -> Res.string.pref_jpeg_quality
                        ProjectTable.OutputFormat.WEBP -> Res.string.pref_webp_quality
                    })
                    val quality = onNodeWithText(title).performScrollTo()
                    currentValue(format.defaultEncodingValue).assertExists()
                    val layouts = mutableListOf<TextLayoutResult>()
                    currentValue(format.defaultEncodingValue).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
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
