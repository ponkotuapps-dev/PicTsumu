@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.output_folder_invalid
import dev.ponkotuapps.picTsumu.common.resources.output_name_example
import dev.ponkotuapps.picTsumu.common.resources.output_name_invalid
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.save.FileNameField
import dev.ponkotuapps.picTsumu.common.ui.save.OutputFolderField
import dev.ponkotuapps.picTsumu.common.ui.theme.AppColorsLightHighContrast
import dev.ponkotuapps.picTsumu.common.ui.theme.AppTheme
import dev.ponkotuapps.picTsumu.common.ui.theme.materialColorScheme
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class FileNameFieldUiTest : FreeSpec({
    "展開例とエラーは設定行のsubtitleの一部であり、エラー行だけに色を設定する" {
        var name by mutableStateOf("PicTsumu")
        var result by mutableStateOf(Result.success("PicTsumu.png"))
        var folder by mutableStateOf("images")
        val colors = AppColorsLightHighContrast
        val scheme = colors.materialColorScheme()
        runSkikoComposeUiTest(size = Size(400f, 600f)) {
            setContent {
                AppTheme(colors) {
                    PreferencePanel {
                        FileNameField(name, result, true, { Result.success(it) }, { name = it })
                        OutputFolderField(folder, true, { folder = it })
                    }
                }
            }
            fun subtitle(value: String, detail: String, error: Boolean): SemanticsNodeInteraction {
                val summary = "$value\n$detail"
                val node = onNodeWithText(summary).assertIsDisplayed()
                    .assert(hasClickAction() or hasAnyAncestor(hasClickAction()))
                val text = node.fetchSemanticsNode().config[SemanticsProperties.Text].first { it.text == summary }
                val errorRanges = text.spanStyles.filter { it.item.color == scheme.error }
                if (error) {
                    errorRanges.size shouldBe 1
                    errorRanges.single().start shouldBe value.length + 1
                    errorRanges.single().end shouldBe summary.length
                } else {
                    errorRanges.isEmpty() shouldBe true
                }
                return node
            }
            val example = getString(Res.string.output_name_example, "PicTsumu.png")
            subtitle("PicTsumu", example, false).performClick()
            onNode(isDialog()).assertExists()
            onNode(hasText(getString(Res.string.cancel)) and hasAnyAncestor(isDialog())).performClick()
            runOnIdle {
                name = "invalid"
                result = Result.failure(IllegalArgumentException("test error"))
                folder = "../images"
            }
            subtitle("invalid", getString(Res.string.output_name_invalid, "test error"), true)
            subtitle("../images", getString(Res.string.output_folder_invalid), true)
            runOnIdle { folder = "images" }
            onNodeWithText("images").assertIsDisplayed()
            onNodeWithText(getString(Res.string.output_folder_invalid), substring = true).assertDoesNotExist()
        }
    }
})
