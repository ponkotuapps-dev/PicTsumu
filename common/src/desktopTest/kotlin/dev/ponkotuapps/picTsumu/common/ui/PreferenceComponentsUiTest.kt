@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.color_argb_hex
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceColorArgb
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferencePanel
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceSpinner
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import me.zhanghai.compose.preference.SwitchPreference
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class PreferenceComponentsUiTest : FreeSpec({
    "スピナーは現在値に合わせて広がり、狭幅では省略せず折り返す" {
        for (size in listOf(Size(468f, 500f), Size(260f, 500f))) {
            val longValue = "システムに合わせる"
            var value by mutableStateOf(longValue)
            runSkikoComposeUiTest(size = size) {
                setContent {
                    MaterialTheme {
                        PreferencePanel {
                            PreferenceSpinner(
                                value = value,
                                onValueChange = { value = it },
                                items = listOf(longValue, "ライト"),
                                title = "テーマ"
                            )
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
                val titleLayout = layout("テーマ")
                titleLayout.hasVisualOverflow shouldBe false
                onNodeWithText("テーマ").performClick()
                onNodeWithText("ライト").performClick()
                val shortLayout = layout("ライト")
                shortLayout.hasVisualOverflow shouldBe false
                (shortLayout.size.width < longLayout.size.width) shouldBe true
            }
        }
    }
    "透明黒と未設定色のピッカー初期値は不透明な赤で、確定まで元の色を保持する" {
        var draft by mutableStateOf("00000000")
        runSkikoComposeUiTest(size = Size(400f, 650f)) {
            setContent {
                MaterialTheme {
                    PreferenceColorArgb(
                        enabled = true,
                        label = "Color",
                        draft = draft,
                        validate = false,
                        onChange = { draft = it },
                    )
                }
            }
            for (original in listOf("00000000", "", "00123456", "FF000000", "80123456")) {
                runOnIdle { draft = original }
                val expected = if (original.isEmpty() || original == "00000000") "FF804040" else original
                onNodeWithTag("argb-select").performClick()
                onNodeWithTag("argb-hex").assertTextEquals(getString(Res.string.color_argb_hex), expected)
                runOnIdle { draft shouldBe original }
                onNodeWithText(getString(Res.string.cancel)).performClick()
                runOnIdle { draft shouldBe original }
                onNodeWithTag("argb-select").performClick()
                onNodeWithText(getString(Res.string.ok)).performClick()
                runOnIdle { draft shouldBe expected }
            }
        }
    }
    "zhanghaiの外部状態・Spinner・スイッチとanyColorPickerをCompose共通UIで利用できる" {
        var value by mutableStateOf("First")
        var checked by mutableStateOf(false)
        var enabled by mutableStateOf(true)
        var color by mutableStateOf("80402010")
        runSkikoComposeUiTest(size = Size(400f, 650f)) {
            setContent {
                MaterialTheme {
                    Column {
                        PreferencePanel {
                            PreferenceSpinner(
                                value = value,
                                onValueChange = { value = it },
                                items = listOf("First", "Second"),
                                title = "Choice",
                                enabled = enabled
                            )
                            SwitchPreference(
                                value = checked,
                                onValueChange = { checked = it },
                                title = { Text("Switch") },
                                enabled = enabled
                            )
                        }
                        PreferenceColorArgb(
                            draft = color,
                            onChange = { color = it },
                            label = "Color",
                            enabled = enabled
                        )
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
            onNodeWithText(getString(Res.string.ok)).assertIsNotEnabled()
            onNodeWithTag("argb-hex").performTextReplacement("00123456")
            onNodeWithText(getString(Res.string.ok)).assertIsEnabled()
            runOnIdle { color shouldBe "80402010" }
            onNodeWithText(getString(Res.string.cancel)).performClick()
            runOnIdle { color shouldBe "80402010" }
            for (hex in listOf("00123456", "FFFFFFFF", "FF000000", "80123456")) {
                onNodeWithTag("argb-select").performClick()
                onNodeWithTag("argb-hex").performTextReplacement(hex)
                onNodeWithText(getString(Res.string.ok)).performClick()
                runOnIdle { color shouldBe hex }
            }
            onNodeWithTag("argb-select").performClick()
            for (space in listOf("Okhsl", "OkLCh", "HSV", "CMYK", "RGB")) {
                onNodeWithText(space).performClick()
            }
            onNodeWithText(getString(Res.string.ok)).performClick()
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
