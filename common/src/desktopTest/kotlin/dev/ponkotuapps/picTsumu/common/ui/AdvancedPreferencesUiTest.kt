@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_export
import dev.ponkotuapps.picTsumu.common.resources.archive_export_description
import dev.ponkotuapps.picTsumu.common.resources.archive_import
import dev.ponkotuapps.picTsumu.common.resources.archive_import_description
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreen
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreenCallbacks
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class AdvancedPreferencesUiTest : FreeSpec({
    "特殊タブの設定行は幅を制限し、処理中はアーカイブ操作を無効にする" {
        var enabled by mutableStateOf(true)
        var exports = 0
        var imports = 0
        val callbacks = AdvancedScreenCallbacks(onExport = { exports++ }, onImport = { imports++ })
        runSkikoComposeUiTest(size = Size(800f, 600f)) {
            setContent {
                MaterialTheme { AdvancedScreen(enabled, callbacks) }
            }
            val viewport = onNodeWithTag("advanced-scroll").fetchSemanticsNode().boundsInRoot
            val content = onNodeWithTag("advanced-content").fetchSemanticsNode().boundsInRoot
            (abs(content.width - 500f) <= 1f) shouldBe true
            (abs(content.center.x - viewport.center.x) <= 1f) shouldBe true
            val export = onNodeWithText(getString(Res.string.archive_export))
            val import = onNodeWithText(getString(Res.string.archive_import))
            onNodeWithText(getString(Res.string.archive_export_description)).assertIsDisplayed()
            onNodeWithText(getString(Res.string.archive_import_description)).assertIsDisplayed()
            export.performClick()
            import.performClick()
            runOnIdle {
                exports shouldBe 1
                imports shouldBe 1
                enabled = false
            }
            export.performClick()
            import.performClick()
            runOnIdle {
                exports shouldBe 1
                imports shouldBe 1
            }
        }
    }
})
