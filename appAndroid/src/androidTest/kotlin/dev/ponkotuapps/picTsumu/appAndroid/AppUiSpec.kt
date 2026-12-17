@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import io.kotest.runner.junit4.FreeSpec
import org.junit.Rule

/** ActivityScenario が起動・再生成する画面を同じルールで検証する。 */
internal sealed class AppUiSpec(registerTests: AppUiSpec.() -> Unit) : FreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    fun label(vararg labels: String, substring: Boolean = false) = labels.map {
        hasText(it, substring = substring) or hasContentDescription(it, substring = substring)
    }.reduce { a, b -> a or b }

    fun awaitNode(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.waitUntil(15_000) {
            compose.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        return compose.onNode(matcher)
    }

    fun clickApp(vararg labels: String, scroll: Boolean = false) {
        val node = awaitNode(label(*labels) and hasClickAction())
        if (scroll) node.performScrollTo()
        node.assertIsDisplayed().performClick()
    }

    fun awaitProject(scenario: ActivityScenario<MainActivity>) = awaitActivity(scenario) { it.loadedUiState != null }

    fun awaitActivity(scenario: ActivityScenario<MainActivity>, predicate: (MainActivity) -> Boolean) {
        compose.waitUntil(20_000) {
            var ready = false
            scenario.onActivity { ready = predicate(it) }
            ready
        }
    }

    fun chooseFirstCell() {
        awaitNode(
            label("Choose an image", "画像を選択", substring = true) and hasClickAction()
        ).assertIsDisplayed().performClick()
    }

    init {
        registerTests(this)
    }
}

internal fun SemanticsNodeInteraction.bitmap() = captureToImage().asAndroidBitmap()

/** 両指を同一フレームで動かし、タッチスロップを超えるまで広げる。 */
internal fun SemanticsNodeInteraction.zoomIn(focus: Offset? = null) = performTouchInput {
    val origin = focus ?: center
    val start = Offset(30f, 0f)
    down(0, origin - start)
    down(1, origin + start)
    for (step in 1..20) {
        val distance = start + Offset(step * 3f, 0f)
        updatePointerTo(0, origin - distance)
        updatePointerTo(1, origin + distance)
        move(20)
    }
    up(1)
    up(0)
}
