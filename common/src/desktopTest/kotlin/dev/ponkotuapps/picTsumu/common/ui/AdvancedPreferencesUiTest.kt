@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_export
import dev.ponkotuapps.picTsumu.common.resources.archive_export_description
import dev.ponkotuapps.picTsumu.common.resources.archive_import
import dev.ponkotuapps.picTsumu.common.resources.archive_import_description
import dev.ponkotuapps.picTsumu.common.test.testDispatchers
import dev.ponkotuapps.picTsumu.common.ui.advanced.AdvancedScreen
import dev.ponkotuapps.picTsumu.common.ui.progress.WindowProgressKind
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class AdvancedPreferencesUiTest : FreeSpec({
    "特殊タブの設定行は幅を制限し、処理中はアーカイブ操作を無効にする" {
        var enabled by mutableStateOf(true)
        var exports = 0
        var imports = 0
        runSkikoComposeUiTest(size = Size(800f, 600f)) {
            setContent {
                val scope = rememberCoroutineScope()
                val controller = remember(scope) {
                    PicTsumuController(
                        uiState = PicTsumuUiState(queueScope = scope),
                        preferences = AppPref(PrefStoreMock()),
                        dispatchers = testDispatchers,
                        dialogContext = scope.coroutineContext,

                        createTableController = { mockk() },
                        createSaveController = { mockk() },
                        createSettingsController = { mockk() },
                        createAdvancedController = {
                            TestAdvancedController(it, export = { exports++ }, importAction = { imports++ })
                        },
                        createDialogController = { mockk() },
                        createOperationController = { TestOperationController(it) },
                        onDialogFailure = {},
                    )
                }
                MaterialTheme {
                    AdvancedScreen(
                        controller.advancedController,
                        windowProgressKind = if (enabled) null else WindowProgressKind.ARCHIVE_IMPORT,
                    )
                }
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
