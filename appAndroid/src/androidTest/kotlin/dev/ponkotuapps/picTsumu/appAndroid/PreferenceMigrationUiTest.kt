@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.pref.AppTheme
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.ui.Screen
import io.kotest.runner.junit4.FreeSpec
import org.junit.Rule
import java.io.File

/** 外部のAppPrefとドロップダウン・数値編集の接続を実機で確認する。 */
internal class PreferenceMigrationUiTest : FreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "テーマのドロップダウンと画素数の略記・検証・取消・確定" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "preference-migration-${System.nanoTime()}").apply { check(mkdir()) }
            val pref = appPref
            val oldTheme = pref.theme.value
            val oldPixels = pref.previewMaxPixels.value
            MainActivity.projectDirectoryOverride = directory
            try {
                pref.theme.set(AppTheme.System)
                pref.previewMaxPixels.set(1_500_000L)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(20_000) {
                        var opened = false
                        scenario.onActivity {
                            it.loadedUiState?.let { state ->
                                state.select(Screen.Settings)
                                opened = true
                            }
                        }
                        opened
                    }
                    val theme = compose.onNode(hasText("Theme") or hasText("テーマ"))
                    theme.performScrollTo().performClick()
                    compose.onNode(hasText("Dark soft") or hasText("暗いソフト")).performClick()
                    compose.waitUntil(10_000) { pref.theme.value == AppTheme.Chic }
                    compose.onNode(hasText("Dark soft") or hasText("暗いソフト"), useUnmergedTree = true).assertIsDisplayed()
                    theme.performScrollTo().performClick()
                    compose.onNode(hasText("Light soft") or hasText("明るいソフト")).performClick()
                    compose.waitUntil(10_000) { pref.theme.value == AppTheme.LightChic }
                    compose.onNode(
                        hasText("Light soft") or hasText("明るいソフト"),
                        useUnmergedTree = true
                    ).assertIsDisplayed()
                    val pixels = compose.onNode(hasText("Preview pixel limit") or hasText("プレビュー画素数上限"))
                    pixels.performScrollTo()
                    compose.onNode(hasText("1.5M"), useUnmergedTree = true).assertIsDisplayed()
                    pixels.performClick()
                    val input = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
                    val ok = compose.onNode(hasText("OK") and hasAnyAncestor(isDialog()) and hasClickAction())
                    val cancel = compose.onNode(
                        (hasText("Cancel") or hasText("キャンセル")) and hasAnyAncestor(isDialog()) and hasClickAction()
                    )
                    input.assertTextContains("1500000")
                    input.performTextReplacement("16777217")
                    ok.assertIsNotEnabled()
                    input.performTextReplacement("1048576")
                    ok.assertIsEnabled()
                    cancel.performClick()
                    check(pref.previewMaxPixels.value == 1_500_000L)
                    pixels.performClick()
                    input.performTextReplacement("1048576")
                    ok.assertIsEnabled().performClick()
                    compose.waitUntil(10_000) { pref.previewMaxPixels.value == 1_048_576L }
                    compose.onNode(hasText("1Mi"), useUnmergedTree = true).assertIsDisplayed()
                }
            } finally {
                pref.theme.set(oldTheme)
                pref.previewMaxPixels.set(oldPixels)
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
