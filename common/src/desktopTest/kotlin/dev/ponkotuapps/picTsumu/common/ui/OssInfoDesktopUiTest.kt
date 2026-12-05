@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.oss_empty
import dev.ponkotuapps.picTsumu.common.resources.oss_load_failed
import dev.ponkotuapps.picTsumu.common.ui.dialog.OssInfoDialog
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
internal class OssInfoDesktopUiTest : FreeSpec({
    "３種類の一覧から依存を表示して閉じる" {
        val closeText = runBlocking { getString(Res.string.close) }
        runComposeUiTest {
            var closed = false
            setContent {
                WithTestDispatchers {
                    MaterialTheme {
                        OssInfoDialog(load = {
                            listOf("JvmLibrary", "RustLibrary", "NativeLibrary").map { title ->
                                """
                                {"schemaVersion":1,"dependencies":[
                                    {"title":"$title","version":"1.2","licenses":[]}
                                ]}
                                """.trimIndent()
                            }
                        }, onDismiss = { closed = true })
                    }
                }
            }
            for (title in listOf("JvmLibrary", "RustLibrary", "NativeLibrary")) {
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodes(hasText(title, substring = true))
                        .fetchSemanticsNodes().isNotEmpty()
                }
            }
            onNodeWithText(closeText).performClick()
            runOnIdle { closed shouldBe true }
        }
    }

    "長いOSS一覧をマウスホイールでスクロールし末尾を表示できる" {
        val closeText = runBlocking { getString(Res.string.close) }
        val items = (1..30).joinToString(",") { index ->
            """{"title":"Library-$index","version":"1.2","description":"Dependency description","licenses":[]}"""
        }
        runComposeUiTest {
            setContent {
                WithTestDispatchers {
                    MaterialTheme {
                        OssInfoDialog(load = { listOf("""{"dependencies":[$items]}""") }, onDismiss = {})
                    }
                }
            }
            waitUntil(timeoutMillis = 10_000) {
                onAllNodes(hasText("Library-1")).fetchSemanticsNodes().isNotEmpty()
            }
            val list = onNode(hasScrollToIndexAction())
            for (ignored in 1..40) {
                list.performMouseInput {
                    moveTo(center)
                    scroll(12f)
                }
                waitForIdle()
                if (onAllNodes(hasText("Library-30")).fetchSemanticsNodes().isNotEmpty() && onNodeWithText("Library-30")
                        .isDisplayed()
                ) {
                    break
                }
            }
            onNodeWithText("Library-30").assertIsDisplayed()
            onNodeWithText(closeText).assertIsDisplayed()
        }
    }

    "マウス左ボタンで一覧を掴んで上下にスクロールできる" {
        val items = (1..30).joinToString(",") { index ->
            """{"title":"Library-$index","version":"1.2","description":"Dependency description","licenses":[]}"""
        }
        runComposeUiTest {
            setContent {
                WithTestDispatchers {
                    MaterialTheme {
                        OssInfoDialog(load = { listOf("""{"dependencies":[$items]}""") }, onDismiss = {})
                    }
                }
            }
            waitUntil(timeoutMillis = 10_000) {
                onAllNodes(hasText("Library-1")).fetchSemanticsNodes().isNotEmpty()
            }
            val list = onNode(hasScrollToIndexAction())
            for (ignored in 1..40) {
                list.performMouseInput {
                    moveTo(Offset(center.x, height * 0.8f))
                    press()
                    moveTo(Offset(center.x, height * 0.2f), delayMillis = 200)
                    release()
                }
                waitForIdle()
                if (onAllNodes(hasText("Library-30")).fetchSemanticsNodes().isNotEmpty() && onNodeWithText("Library-30")
                        .isDisplayed()
                ) {
                    break
                }
            }
            onNodeWithText("Library-30").assertIsDisplayed()
            for (ignored in 1..40) {
                list.performMouseInput {
                    moveTo(Offset(center.x, height * 0.2f))
                    press()
                    moveTo(Offset(center.x, height * 0.8f), delayMillis = 200)
                    release()
                }
                waitForIdle()
                if (onAllNodes(hasText("Library-1")).fetchSemanticsNodes().isNotEmpty() && onNodeWithText("Library-1")
                        .isDisplayed()
                ) {
                    break
                }
            }
            onNodeWithText("Library-1").assertIsDisplayed()
        }
    }

    "リンクはクリックで開き、リンクからドラッグしても誤って開かない" {
        val url = "https://example.com"
        val items = (1..30).joinToString(",") { index ->
            """{"title":"Library-$index","version":"1.2","url":"$url/$index","licenses":[]}"""
        }
        runComposeUiTest {
            val opened = mutableListOf<String>()
            setContent {
                WithTestDispatchers {
                    CompositionLocalProvider(
                        LocalUriHandler provides object : UriHandler {
                            override fun openUri(uri: String) { opened.add(uri) }
                        }
                    ) {
                        MaterialTheme {
                            OssInfoDialog(load = { listOf("""{"dependencies":[$items]}""") }, onDismiss = {})
                        }
                    }
                }
            }
            val link = onNodeWithText("$url/1")
            waitUntil(
                timeoutMillis = 10_000
            ) { onAllNodes(hasText("$url/1")).fetchSemanticsNodes().isNotEmpty() && link.isDisplayed() }
            link.performMouseInput {
                moveTo(center)
                press()
                release()
            }
            runOnIdle { opened.toList() shouldBe listOf("$url/1") }
            link.performMouseInput {
                moveTo(center)
                press()
                moveTo(center - Offset(0f, 120f), delayMillis = 200)
                release()
            }
            runOnIdle { opened.toList() shouldBe listOf("$url/1") }
            (
                onAllNodes(hasText("Library-1")).fetchSemanticsNodes().isNotEmpty() && onNodeWithText("Library-1")
                    .isDisplayed()
                ) shouldBe false
        }
    }

    "空の一覧と読込みエラーに専用メッセージを出す" {
        val cases = listOf(
            """{"schemaVersion":1,"dependencies":[]}""" to Res.string.oss_empty,
            "invalid JSON" to Res.string.oss_load_failed,
        )
        for ((catalogue, message) in cases) {
            val expected = runBlocking { getString(message) }
            runComposeUiTest {
                setContent {
                    WithTestDispatchers {
                        MaterialTheme { OssInfoDialog(load = { listOf(catalogue) }, onDismiss = {}) }
                    }
                }
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodes(hasText(expected)).fetchSemanticsNodes().isNotEmpty()
                }
            }
        }
    }
})
