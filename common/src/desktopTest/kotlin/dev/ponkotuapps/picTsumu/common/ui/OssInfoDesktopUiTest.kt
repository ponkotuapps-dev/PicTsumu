package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.close
import dev.ponkotuapps.picTsumu.common.resources.oss_empty
import dev.ponkotuapps.picTsumu.common.resources.oss_load_failed
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class OssInfoDesktopUiTest : FreeSpec({
    "３種類の一覧から依存を表示して閉じる" {
        val closeText = runBlocking { getString(Res.string.close) }
        runComposeUiTest {
            var closed = false
            setContent {
                MaterialTheme {
                    OssInfoDialog(load = {
                        listOf("JvmLibrary", "RustLibrary", "NativeLibrary").map { title ->
                            """{"schemaVersion":1,"dependencies":[{"title":"$title","version":"1.2","licenses":[]}]}"""
                        }
                    }, onDismiss = { closed = true })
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

    "空の一覧と読込みエラーに専用メッセージを出す" {
        val cases = listOf(
            """{"schemaVersion":1,"dependencies":[]}""" to Res.string.oss_empty,
            "invalid JSON" to Res.string.oss_load_failed,
        )
        for ((catalogue, message) in cases) {
            val expected = runBlocking { getString(message) }
            runComposeUiTest {
                setContent { MaterialTheme { OssInfoDialog(load = { listOf(catalogue) }, onDismiss = {}) } }
                waitUntil(timeoutMillis = 10_000) {
                    onAllNodes(hasText(expected)).fetchSemanticsNodes().isNotEmpty()
                }
            }
        }
    }
})
