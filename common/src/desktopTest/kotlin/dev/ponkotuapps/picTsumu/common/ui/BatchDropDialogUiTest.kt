package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.*
import dev.ponkotuapps.picTsumu.common.ui.dialog.BatchDropDialogs
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class BatchDropDialogUiTest : FreeSpec({
    "折返し列数の入力に応じて矩形寸法を更新し、置換確認を経る" {
        var count by mutableStateOf<Int?>(10)
        var overwrites by mutableStateOf<Int?>(null)
        var selected = 0
        var confirmed = false
        var unmerge by mutableStateOf(false)
        var mergeConfirmed = false
        runSkikoComposeUiTest(size = Size(500f, 480f)) {
            setContent {
                MaterialTheme {
                    BatchDropDialogs(
                        imageCount = count, overwrittenCount = overwrites, confirmUnmerge = unmerge,
                        onColumns = { selected = it; count = null; overwrites = 2; unmerge = true },
                        onConfirmUnmerge = { mergeConfirmed = true; unmerge = false },
                        onConfirm = { confirmed = true; overwrites = null },
                        onDismiss = { count = null; overwrites = null; unmerge = false },
                    )
                }
            }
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
            runOnIdle { selected shouldBe 3; confirmed shouldBe false; mergeConfirmed shouldBe false }
            ok.performClick()
            onNodeWithText(getString(Res.string.drop_overwrite_confirm, "2")).assertIsDisplayed()
            runOnIdle { mergeConfirmed shouldBe true; confirmed shouldBe false }
            ok.performClick()
            runOnIdle { confirmed shouldBe true }
        }
    }
})
