@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 空表の四辺と選択状態を Compose のセマンティクスで検証する。 */
internal class TableEdgeAccessibilityTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "四辺の追加ボタンに方向と位置がある" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "edge-accessibility-${System.nanoTime()}")
            check(directory.mkdir())
            MainActivity.projectDirectoryOverride = directory
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(15_000) {
                        var ready = false
                        scenario.onActivity { ready = it.loadedUiState?.isBusy == false }
                        ready
                    }
                    val descriptions = listOf(
                        "Add a row above and place an image in column 1" to "上に行を追加して 1 列目に画像を置く",
                        "Add a row below and place an image in column 1" to "下に行を追加して 1 列目に画像を置く",
                        "Add a column on the left and place an image in row 1" to "左に列を追加して 1 行目に画像を置く",
                        "Add a column on the right and place an image in row 1" to "右に列を追加して 1 行目に画像を置く",
                    )
                    for ((english, japanese) in descriptions) {
                        compose.onNode(hasContentDescription(english) or hasContentDescription(japanese)).assertExists()
                    }
                    compose.onNode(
                        hasContentDescription("Select cells") or hasContentDescription("セルを選択")
                    ).performClick()
                    val cell = hasContentDescription("Row 1, column 1") or hasContentDescription("1 行目、1 列目")
                    compose.onNode(cell).performClick()
                    compose.onNode(cell).assert(
                        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected") or
                            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "選択済み"),
                    )
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
