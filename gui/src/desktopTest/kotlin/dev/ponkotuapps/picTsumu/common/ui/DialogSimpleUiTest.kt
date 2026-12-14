@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cancel
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.move_invalid
import dev.ponkotuapps.picTsumu.common.resources.remove
import dev.ponkotuapps.picTsumu.common.resources.remove_selected_confirmation
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogConfirm
import dev.ponkotuapps.picTsumu.common.ui.dialog.dialogOk
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class DialogSimpleUiTest : FreeSpec({
    "共通確認は動的な確定可否を反映し、取消と確定を区別する" {
        val registry = ContentRegistry()
        val results = mutableListOf<Boolean>()
        var enabled by mutableStateOf(false)
        runSkikoComposeUiTest {
            setContent {
                MaterialTheme {
                    val dialogScope = rememberCoroutineScope()
                    Column {
                        Button(onClick = {
                            dialogScope.launch {
                                results += registry.dialogConfirm(
                                    Res.string.remove_selected_confirmation,
                                    "3",
                                    confirmId = Res.string.remove,
                                    confirmEnabled = { enabled },
                                )
                            }
                        }) { Text("confirm") }
                        Button(onClick = {
                            dialogScope.launch {
                                results += registry.dialogOk(Res.string.move_invalid, confirmId = Res.string.close)
                            }
                        }) { Text("notice") }
                        registry.Compose()
                    }
                }
            }
            val remove = onNodeWithText(getString(Res.string.remove))
            val cancel = onNodeWithText(getString(Res.string.cancel))
            onNodeWithText("confirm").performClick()
            onNodeWithText(getString(Res.string.remove_selected_confirmation, "3")).assertIsDisplayed()
            remove.assertIsNotEnabled()
            cancel.performClick()
            runOnIdle { results shouldBe listOf(false) }
            onNodeWithText("confirm").performClick()
            runOnIdle { enabled = true }
            remove.assertIsEnabled().performClick()
            runOnIdle { results shouldBe listOf(false, true) }
            onNodeWithText("notice").performClick()
            onNodeWithText(getString(Res.string.move_invalid)).assertIsDisplayed()
            cancel.assertDoesNotExist()
            onNodeWithText(getString(Res.string.close)).performClick()
            runOnIdle { results shouldBe listOf(false, true, true) }
        }
    }
})
