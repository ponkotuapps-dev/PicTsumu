@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.drop_overwrite_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_unmerge_confirm
import dev.ponkotuapps.picTsumu.common.resources.drop_wrap_result
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.dialog.askDropColumns
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class BatchDropDialogUiTest : FreeSpec({
    "折返し列数の入力に応じて矩形寸法を更新し、置換確認を経る" {
        val registry = ContentRegistry()
        var selected = 0
        var confirmed = false
        var mergeConfirmed = false
        runSkikoComposeUiTest(size = Size(500f, 480f)) {
            setContent {
                MaterialTheme {
                    val dialogScope = rememberCoroutineScope()
                    Column {
                        Button(onClick = {
                            dialogScope.launch {
                                selected = registry.askDropColumns(10) ?: return@launch
                                mergeConfirmed = registry.dialogConfirm(Res.string.drop_unmerge_confirm)
                                if (mergeConfirmed) {
                                    confirmed = registry.dialogConfirm(
                                        Res.string.drop_overwrite_confirm,
                                        "2"
                                    )
                                }
                            }
                        }) { Text("start drop") }
                        registry.Compose()
                    }
                }
            }
            onNodeWithText("start drop").performClick()
            val field = onNode(hasSetTextAction())
            field.performTextReplacement("3")
            onNodeWithText(getString(Res.string.drop_wrap_result, "10", "3", "4")).assertIsDisplayed()
            field.performTextReplacement("0")
            val ok = onNodeWithText(getString(Res.string.ok))
            ok.assertIsNotEnabled()
            field.performTextReplacement("3")
            ok.performClick()
            onNodeWithText(getString(Res.string.drop_unmerge_confirm)).assertIsDisplayed()
            onNodeWithText(getString(Res.string.drop_overwrite_confirm, "2")).assertDoesNotExist()
            runOnIdle {
                selected shouldBe 3
                confirmed shouldBe false
                mergeConfirmed shouldBe false
            }
            ok.performClick()
            onNodeWithText(getString(Res.string.drop_overwrite_confirm, "2")).assertIsDisplayed()
            runOnIdle {
                mergeConfirmed shouldBe true
                confirmed shouldBe false
            }
            ok.performClick()
            runOnIdle { confirmed shouldBe true }
        }
    }
})
