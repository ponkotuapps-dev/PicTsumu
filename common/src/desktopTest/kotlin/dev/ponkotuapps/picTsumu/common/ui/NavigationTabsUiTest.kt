package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.*
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
class NavigationTabsUiTest : FreeSpec({
    "狭い画面でもテーブル・保存・設定・特殊の順に並び初期タブはテーブルになる" {
        val state = PicTsumuUiState()
        val tabs = listOf(
            Screen.Table to getString(Res.string.table),
            Screen.Save to getString(Res.string.save),
            Screen.Settings to getString(Res.string.settings),
            Screen.Developer to getString(Res.string.developer),
        )
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(320.dp, 600.dp).testTag("navigation-root")) {
                        PicTsumuApp(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val root = onNodeWithTag("navigation-root").fetchSemanticsNode().boundsInRoot
                val strip = onNodeWithTag("navigation-tabs").fetchSemanticsNode().boundsInRoot
                strip.left shouldBe root.left
                strip.right shouldBe root.right
                for ((_, label) in tabs) {
                    onNodeWithContentDescription(label).assertIsDisplayed()
                    onNodeWithText(label).assertDoesNotExist()
                }
                runOnIdle { state.snapshot.value.screen shouldBe Screen.Table }
                onNodeWithContentDescription(tabs.first().second).assertIsSelected()
                val centers = tabs.map { (_, label) ->
                    onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot.center.x
                }
                centers.zipWithNext().all { (left, right) -> left < right } shouldBe true
                for ((screen, label) in tabs) {
                    onNodeWithContentDescription(label).performClick().assertIsSelected()
                    runOnIdle { state.snapshot.value.screen shouldBe screen }
                }
                onNodeWithText(getString(Res.string.developer)).assertIsDisplayed()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "広い画面ではタブストリップだけを500dp幅に制限し中央に配置する" {
        val state = PicTsumuUiState()
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(800.dp, 600.dp).testTag("navigation-root")) {
                        PicTsumuApp(state = state, onChooseImage = { _, _ -> })
                    }
                }
                val root = onNodeWithTag("navigation-root").fetchSemanticsNode().boundsInRoot
                val strip = onNodeWithTag("navigation-tabs").fetchSemanticsNode().boundsInRoot
                (abs(strip.width - root.width * 500f / 800f) <= 1f) shouldBe true
                (abs(strip.center.x - root.center.x) <= 1f) shouldBe true
                val viewport = onNodeWithTag("table-viewport").fetchSemanticsNode().boundsInRoot
                viewport.width shouldBe root.width
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
