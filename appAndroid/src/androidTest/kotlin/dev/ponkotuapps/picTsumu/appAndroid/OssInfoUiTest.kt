@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.ui.Screen
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

internal class OssInfoUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "設定から実際の OSS 情報を表示して閉じる" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "oss-ui-${System.nanoTime()}")
            check(directory.mkdir())
            MainActivity.projectDirectoryOverride = directory
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(20_000) {
                        var ready = false
                        scenario.onActivity {
                            it.loadedUiState?.let { state ->
                                state.select(Screen.Settings)
                                ready = true
                            }
                        }
                        ready
                    }
                    val button = compose.onNode(
                        (hasText("OSS 情報") or hasText("Open-source licenses")) and hasClickAction()
                    )
                    button.performScrollTo().performClick()
                    compose.waitUntil(10_000) {
                        compose.onAllNodes(hasText("androidx.activity:activity")).fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNode(hasText("androidx.activity:activity")).assertIsDisplayed()
                    compose.onNode((hasText("閉じる") or hasText("Close")) and hasClickAction()).performClick()
                    button.assertIsDisplayed()
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
