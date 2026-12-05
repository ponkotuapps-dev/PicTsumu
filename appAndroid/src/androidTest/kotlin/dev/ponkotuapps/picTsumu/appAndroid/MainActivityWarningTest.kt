@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.cell_limited_dimensions
import dev.ponkotuapps.picTsumu.common.resources.cell_settings
import dev.ponkotuapps.picTsumu.common.resources.cell_source_dimensions
import dev.ponkotuapps.picTsumu.common.resources.image_warning_accessible
import dev.ponkotuapps.picTsumu.common.resources.image_warnings
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_long_fixed
import dev.ponkotuapps.picTsumu.common.resources.pref_limit_none
import dev.ponkotuapps.picTsumu.common.resources.table
import org.jetbrains.compose.resources.getString
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 画像の色空間警告とセル設定の寸法を確認する。 */
internal class MainActivityWarningTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "画像の警告バッジと説明を表示し再生成後も保持する" {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val directory = File(instrumentation.targetContext.cacheDir, "warning-ui-${System.nanoTime()}")
            check(directory.mkdir())
            MainActivity.projectDirectoryOverride = directory
            try {
                val table = instrumentation.context.assets.open("input-gamma.png").use {
                    AndroidProjectRepository(directory).importFirst(it, 10000)
                }
                check(table.cells.single().warnings.isNotEmpty())
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(15_000) {
                        var loaded = false
                        scenario.onActivity {
                            loaded = it.loadedUiState?.let { state -> !state.isBusy && state.table == table } == true
                        }
                        loaded
                    }
                    val warning = getString(Res.string.image_warning_accessible)
                    compose.onNode(hasContentDescription(warning, substring = true)).assertExists()
                    compose.onNode(
                        (
                            hasContentDescription("Row 1, column 1", substring = true) or
                                hasContentDescription("1 行目、1 列目", substring = true)
                            ) and hasClickAction()
                    ).performClick()
                    compose.onNode(
                        hasText(getString(Res.string.image_warnings)) and hasAnyAncestor(isDialog())
                    ).assertIsDisplayed()
                    compose.onNode(
                        hasText("PNG has an unsupported color profile; RGB values are unchanged") and
                            hasAnyAncestor(isDialog())
                    ).assertExists()
                    compose.onNode(
                        hasText(getString(Res.string.cell_settings)) and hasAnyAncestor(isDialog()) and hasClickAction()
                    ).performClick()
                    val source = checkNotNull(table.cells.single().sourceSize)
                    val dimensions =
                        getString(Res.string.cell_source_dimensions, source.width.toString(), source.height.toString())
                    compose.onNode(hasText(dimensions)).performScrollTo().assertExists()
                    compose.onNode(
                        hasText(getString(Res.string.pref_limit_none)) and hasClickAction()
                    ).performScrollTo().performClick()
                    compose.onNode(
                        hasText(getString(Res.string.pref_limit_long_fixed)) and hasClickAction()
                    ).performClick()
                    compose.onAllNodes(
                        hasSetTextAction() and hasAnyAncestor(isDialog())
                    ).onLast().performTextReplacement("100")
                    val factor = 100f / maxOf(source.width, source.height).toFloat()
                    val limited =
                        getString(
                            Res.string.cell_limited_dimensions,
                            (source.width.toFloat() * factor).toString(),
                            (source.height.toFloat() * factor).toString()
                        )
                    compose.onNode(hasText(limited)).performScrollTo().assertExists()
                    scenario.recreate()
                    compose.waitUntil(15_000) {
                        var restored = false
                        scenario.onActivity {
                            restored = it.loadedUiState?.table?.cells?.singleOrNull()?.warnings?.isNotEmpty() == true
                        }
                        restored
                    }
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                check(directory.deleteRecursively())
            }
        }
    }
}
