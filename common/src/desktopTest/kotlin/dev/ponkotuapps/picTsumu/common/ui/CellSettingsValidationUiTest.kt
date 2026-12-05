@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.resources.pref_cell_padding_left
import dev.ponkotuapps.picTsumu.common.ui.dialog.CellSettingsDialog
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class CellSettingsValidationUiTest : FreeSpec({
    "無効な色と余白を確定せず、有効な値になった時だけ設定を渡す" {
        var confirmed: ProjectTable.ImageSettings? = null
        val cell = ProjectTable.Cell(
            0,
            0,
            "/image",
            ProjectTable.ImageSettings(backgroundArgb = 0x100000000L),
        )
        runSkikoComposeUiTest(size = Size(600f, 640f)) {
            setContent {
                MaterialTheme {
                    CellSettingsDialog(
                        cell = cell,
                        image = null,
                        enabled = true,
                        onDismiss = {},
                        onConfirm = { confirmed = it },
                    )
                }
            }
            val ok = onNodeWithText(getString(Res.string.ok))
            ok.assertIsNotEnabled()
            val left = onNode(hasText(getString(Res.string.pref_cell_padding_left)) and hasSetTextAction())
            left.performScrollTo().performTextReplacement("")
            onNodeWithTag("argb-clear").performScrollTo().performClick()
            ok.assertIsNotEnabled()
            runOnIdle { confirmed shouldBe null }
            left.performScrollTo().performTextReplacement("12")
            ok.assertIsEnabled().performClick()
            runOnIdle {
                val result = checkNotNull(confirmed)
                result.padding.left shouldBe 12L
                result.backgroundArgb shouldBe 0L
            }
        }
    }
})
