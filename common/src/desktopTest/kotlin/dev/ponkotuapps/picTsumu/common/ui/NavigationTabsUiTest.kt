@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.developer
import dev.ponkotuapps.picTsumu.common.resources.failure_history
import dev.ponkotuapps.picTsumu.common.resources.failure_history_empty
import dev.ponkotuapps.picTsumu.common.resources.save
import dev.ponkotuapps.picTsumu.common.resources.settings
import dev.ponkotuapps.picTsumu.common.resources.table
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
internal class NavigationTabsUiTest : FreeSpec({
    "設定から常に失敗履歴を開ける" {
        val state = PicTsumuUiState()
        try {
            runComposeUiTest {
                setContent { TestPicTsumuScreen(state = state) }
                onNodeWithContentDescription(getString(Res.string.settings)).performClick()
                onNodeWithText(getString(Res.string.failure_history)).performScrollTo().performClick()
                val empty = getString(Res.string.failure_history_empty)
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodes(hasText(empty)).fetchSemanticsNodes().isNotEmpty()
                }
                onNodeWithText(empty).assertIsDisplayed()
                onNodeWithText(getString(Res.string.close)).performClick()
                onNodeWithText(empty).assertDoesNotExist()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "狭い画面でもテーブル・保存・設定・特殊の順に並び初期タブはテーブルになる" {
        val state = PicTsumuUiState()
        val tabs = listOf(
            Screen.Table to getString(Res.string.table),
            Screen.Save to getString(Res.string.save),
            Screen.Settings to getString(Res.string.settings),
            Screen.Advanced to getString(Res.string.developer),
        )
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(320.dp, 600.dp).testTag("navigation-root")) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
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
                onNodeWithTag("advanced-content").assertIsDisplayed()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
    "広い画面ではタブストリップだけを500dp幅に制限し中央に配置する" {
        val state = PicTsumuUiState()
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(800.dp, 600.dp).testTag("navigation-root")) {
                        TestPicTsumuScreen(state = state, onChooseImage = { _, _ -> })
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
    "4タブが48dpずつ収まらない幅では選択タブまで横スクロールする" {
        val state = PicTsumuUiState()
        try {
            runComposeUiTest {
                setContent {
                    Box(Modifier.size(160.dp, 600.dp).testTag("navigation-root")) {
                        TestPicTsumuScreen(state = state)
                    }
                }
                val strip = onNodeWithTag("navigation-tabs")
                val root = onNodeWithTag("navigation-root").fetchSemanticsNode().boundsInRoot
                strip.fetchSemanticsNode().boundsInRoot.width shouldBe root.width
                val table = onNodeWithContentDescription(getString(Res.string.table))
                val advanced = onNodeWithContentDescription(getString(Res.string.developer))
                table.assertIsDisplayed().assertIsSelected()
                runOnIdle { state.select(Screen.Advanced) }
                advanced.assertIsDisplayed().assertIsSelected()
                advanced.performClick()
                runOnIdle { state.snapshot.value.screen shouldBe Screen.Advanced }
                runOnIdle { state.select(Screen.Table) }
                table.assertIsDisplayed().assertIsSelected()
            }
        } finally { runBlocking { state.closeQueue() } }
    }
})
