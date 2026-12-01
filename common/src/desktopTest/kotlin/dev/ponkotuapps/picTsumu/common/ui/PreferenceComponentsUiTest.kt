package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import com.michaelflisar.composepreferences.screen.bool.PreferenceBool
import dev.ponkotuapps.picTsumu.common.ui.preference.ArgbPreferenceField
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.preferenceEnabled
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe

@OptIn(ExperimentalTestApi::class)
class PreferenceComponentsUiTest : FreeSpec({
    "スピナーは現在値に合わせて広がり、狭幅では省略せず折り返す" {
        for (size in listOf(Size(468f, 500f), Size(260f, 500f))) {
            val longValue = "システムに合わせる"
            var value by mutableStateOf(longValue)
            runSkikoComposeUiTest(size = size) {
                setContent {
                    MaterialTheme {
                        PreferencePanel {
                            PreferenceSpinner(value = value, onValueChange = { value = it },
                                items = listOf(longValue, "ライト"), title = "テーマ")
                        }
                    }
                }
                fun layout(text: String): TextLayoutResult {
                    val layouts = mutableListOf<TextLayoutResult>()
                    onNodeWithText(text, useUnmergedTree = true)
                        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    return layouts.single()
                }
                val longLayout = layout(longValue)
                longLayout.hasVisualOverflow shouldBe false
                if (size.width > 400f) longLayout.lineCount shouldBe 1
                layout("テーマ").hasVisualOverflow shouldBe false
                onNodeWithText("テーマ").performClick()
                onNodeWithText("ライト").performClick()
                val shortLayout = layout("ライト")
                shortLayout.hasVisualOverflow shouldBe false
                (shortLayout.size.width < longLayout.size.width) shouldBe true
            }
        }
    }
    "MFlisarの外部状態・Spinner・スイッチとanyColorPickerをCompose共通UIで利用できる" {
        var value by mutableStateOf("First")
        var checked by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        var color by mutableStateOf("80402010")
        runSkikoComposeUiTest(size = Size(400f, 650f)) {
            setContent {
                MaterialTheme {
                    Column {
                        PreferencePanel {
                            PreferenceSpinner( value = value, onValueChange = { value = it },
                                items = listOf("First", "Second"), title = "Choice", enabled = enabled.preferenceEnabled())
                            PreferenceBool(value = checked, onValueChange = { checked = it }, title = "Switch", enabled = enabled.preferenceEnabled())
                        }
                        ArgbPreferenceField(draft = color, onChange = { color = it }, label = "Color", enabled = enabled)
                    }
                }
            }
            val layouts = mutableListOf<TextLayoutResult>()
            onNodeWithText("First", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val titleLayouts = mutableListOf<TextLayoutResult>()
            onNodeWithText("Choice", useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayouts) }
            layouts.single().layoutInput.style.fontSize shouldBe titleLayouts.single().layoutInput.style.fontSize
            onNodeWithText("Choice").performClick()
            onNodeWithText("Second").performClick()
            runOnIdle { value shouldBe "Second" }
            onNodeWithText("Switch").performClick()
            runOnIdle { checked shouldBe true }
            onNodeWithTag("argb-select").performClick()
            onNode(isDialog()).assertExists()
            onNodeWithTag("argb-hex").performTextReplacement("123")
            onNodeWithText("OK").assertIsNotEnabled()
            onNodeWithTag("argb-hex").performTextReplacement("00123456")
            onNodeWithText("OK").assertIsEnabled()
            runOnIdle { color shouldBe "80402010" }
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            runOnIdle { color shouldBe "80402010" }
            for (hex in listOf("00123456", "FFFFFFFF", "FF000000", "80123456")) {
                onNodeWithTag("argb-select").performClick()
                onNodeWithTag("argb-hex").performTextReplacement(hex)
                onNodeWithText("OK", ignoreCase = true).performClick()
                runOnIdle { color shouldBe hex }
            }
            onNodeWithTag("argb-select").performClick()
            for (space in listOf("Okhsl", "OkLCh", "HSV", "CMYK", "RGB")) {
                onNodeWithText(space).performClick()
            }
            onNodeWithText("OK").performClick()
            runOnIdle { color shouldBe "80123456" }
            onNodeWithTag("argb-clear").performClick()
            runOnIdle { color shouldBe "00000000" }
            runOnIdle { enabled = false }
            onNodeWithText("Choice").performClick()
            onNodeWithText("First").assertDoesNotExist()
            onNodeWithText("Switch").performClick()
            runOnIdle { checked shouldBe true }
            onNodeWithTag("argb-select").assertIsNotEnabled()
            onNodeWithTag("argb-clear").assertIsNotEnabled()
            onNode(isDialog()).assertDoesNotExist()
        }
    }
})
