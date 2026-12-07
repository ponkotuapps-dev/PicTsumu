@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.ImageSettingsPatch
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_allow_downscale
import dev.ponkotuapps.picTsumu.common.resources.cell_allow_upscale
import dev.ponkotuapps.picTsumu.common.resources.cell_horizontal_align
import dev.ponkotuapps.picTsumu.common.resources.cell_scale
import dev.ponkotuapps.picTsumu.common.resources.ok
import dev.ponkotuapps.picTsumu.common.ui.dialog.BulkCellSettingsDialog
import dev.ponkotuapps.picTsumu.common.ui.dialog.CellSettingsDialog
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class CellSettingsValidationUiTest : FreeSpec({
    "無効な色は確定せず、拡縮・配置の設定を渡す" {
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
            onNodeWithTag("argb-clear").performScrollTo().performClick()
            ok.assertIsEnabled()
            runOnIdle { confirmed shouldBe null }
            onNodeWithContentDescription(getString(Res.string.cell_horizontal_align))
                .performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
            val scale = onNodeWithContentDescription(getString(Res.string.cell_scale))
            scale.performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
            val upscale = onNodeWithContentDescription(getString(Res.string.cell_allow_upscale))
            val downscale = onNodeWithContentDescription(getString(Res.string.cell_allow_downscale))
            upscale.performScrollTo().assertIsOn().performClick()
            downscale.performScrollTo().assertIsOn().performClick()
            scale.performScrollTo().assertIsNotEnabled()
            upscale.performScrollTo().performClick()
            scale.performScrollTo().assertIsEnabled()
            upscale.performScrollTo().performClick()
            scale.performScrollTo().assertIsNotEnabled()
            ok.assertIsEnabled().performClick()
            runOnIdle {
                val result = checkNotNull(confirmed)
                result.horizontalAlign shouldBe 2
                result.allowUpscale shouldBe false
                result.allowDownscale shouldBe false
                result.scaleRatio shouldBe 3
                result.backgroundArgb shouldBe 0L
            }
        }
    }
    "一括設定の拡大と縮小は個別に選択・適用できる" {
        for (applyUpscale in listOf(true, false)) {
            var confirmed: ImageSettingsPatch? = null
            runSkikoComposeUiTest(size = Size(480f, 640f)) {
                setContent {
                    MaterialTheme {
                        BulkCellSettingsDialog(2, true, {}, { confirmed = it })
                    }
                }
                val checks = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
                checks.assertCountEquals(6)
                val upscale = onNodeWithContentDescription(getString(Res.string.cell_allow_upscale))
                val downscale = onNodeWithContentDescription(getString(Res.string.cell_allow_downscale))
                upscale.assertIsNotEnabled()
                downscale.assertIsNotEnabled()
                checks[if (applyUpscale) 1 else 2].performScrollTo().performClick()
                if (applyUpscale) {
                    upscale.performScrollTo().assertIsEnabled().assertIsOn().performClick()
                    downscale.assertIsNotEnabled()
                } else {
                    downscale.performScrollTo().assertIsEnabled().assertIsOn().performClick()
                    upscale.assertIsNotEnabled()
                }
                onNodeWithText(getString(Res.string.ok)).performClick()
                runOnIdle {
                    confirmed shouldBe if (applyUpscale) {
                        ImageSettingsPatch(allowUpscale = false)
                    } else {
                        ImageSettingsPatch(allowDownscale = false)
                    }
                }
            }
        }
    }
})
