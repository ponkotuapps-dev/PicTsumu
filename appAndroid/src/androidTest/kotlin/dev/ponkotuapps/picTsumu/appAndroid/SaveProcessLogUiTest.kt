@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import org.junit.Rule
import org.koin.core.context.GlobalContext
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 保存中のオーバーレイと保存後の処理ログ保持を確認する。 */
internal class SaveProcessLogUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "保存中のモーダルに処理ログを表示し完了後も保持する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "save-log-${System.nanoTime()}").apply { check(mkdir()) }
            MainActivity.projectDirectoryOverride = directory
            AndroidSaveJob.complete(SaveState.Idle)
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(15_000) {
                        var loaded = false
                        scenario.onActivity { loaded = it.loadedUiState != null }
                        loaded
                    }
                    AndroidSaveJob.complete(SaveState.Running)
                    AndroidSaveJob.progress(1, 10)
                    AndroidSaveJob.log("warning from renderer test")
                    val log = hasText("warning from renderer test", substring = true) and
                        hasAnyAncestor(hasTestTag("window-progress-overlay"))
                    compose.waitUntil(15_000) { compose.onAllNodes(log).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNode(log).assertExists()
                    AndroidSaveJob.complete(SaveState.Cancelled)
                    AndroidSaveJob.dismiss()
                    check(
                        GlobalContext.get().get<PicTsumuUiState>().saveProgress.value.log.contains(
                            "warning from renderer test"
                        )
                    )
                }
            } finally {
                AndroidSaveJob.complete(SaveState.Idle)
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
