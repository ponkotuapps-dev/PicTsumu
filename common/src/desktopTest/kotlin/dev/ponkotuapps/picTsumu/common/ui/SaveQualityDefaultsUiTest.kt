package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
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
                        PicTsumuApp(state = state, onOutputSettingsChange = state::updateOutputSettings,
                            onSave = { saved = state.table.output })
                    }
                }
                val quality = onNode(hasSetTextAction())
                val save = onNodeWithTag("save-output")
                val formats = listOf(
                    Triple(ProjectTable.OutputFormat.PNG, Res.string.pref_png_compression_desc, 3),
                    Triple(ProjectTable.OutputFormat.JPEG, Res.string.pref_jpeg_quality_desc, 65),
                    Triple(ProjectTable.OutputFormat.WEBP, Res.string.pref_webp_quality_desc, 70),
                )
                fun currentValue() = quality.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
                for ((format, description, other) in formats) {
                    onNodeWithText(format.name).performScrollTo().performClick()
                    quality.performScrollTo()
                    currentValue() shouldBe format.defaultEncodingValue.toString()
                    onNodeWithText(getString(description)).assertExists()
                    quality.performTextReplacement(other.toString())
                    currentValue() shouldBe other.toString()
                    quality.performTextReplacement("999")
                    save.assertIsNotEnabled()
                    quality.performTextReplacement("")
                    currentValue() shouldBe ""
                    waitUntil(timeoutMillis = 10_000) { runCatching { save.assertIsEnabled() }.isSuccess }
                    save.performClick()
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
