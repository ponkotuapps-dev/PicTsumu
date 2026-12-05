@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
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
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.Screen
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 保存品質ダイアログの検証・取消・確定を実画面で確認する。 */
internal class OutputQualityUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "範囲外の WebP 品質は確定不可、取消と空欄の既定値を検証する" {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val directory = File(instrumentation.targetContext.cacheDir, "output-quality-ui-${System.nanoTime()}")
            check(directory.mkdir())
            MainActivity.projectDirectoryOverride = directory
            try {
                val source = File(directory, "image.png")
                instrumentation.context.assets.open(
                    "input.png"
                ).use { input -> source.outputStream().use { input.copyTo(it) } }
                AndroidProjectStore(File(directory, "project.json")).save(
                    ProjectTable(
                        1,
                        1,
                        1,
                        listOf(
                            ProjectTable.Cell(0, 0, source.absolutePath, sourceSize = ProjectTable.SourceSize(2, 2))
                        ),
                        emptyList(),
                        output = ProjectTable.OutputSettings(format = ProjectTable.OutputFormat.WEBP)
                    )
                )
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(20_000) {
                        var opened = false
                        scenario.onActivity {
                            it.loadedUiState?.let { state ->
                                state.select(Screen.Save)
                                opened = true
                            }
                        }
                        opened
                    }
                    compose.waitUntil(20_000) {
                        var ready = false
                        scenario.onActivity {
                            ready = it.viewModel.uiState.previewImage != null && !it.viewModel.uiState.previewLoading &&
                                it.loadedUiState?.isBusy == false
                        }
                        ready
                    }
                    val quality = compose.onNode(hasText("WebP quality") or hasText("WebP 品質"))
                    val input = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
                    val ok = compose.onNode(hasText("OK") and hasAnyAncestor(isDialog()) and hasClickAction())
                    val cancel = compose.onNode(
                        (hasText("Cancel") or hasText("キャンセル")) and hasAnyAncestor(isDialog()) and hasClickAction()
                    )
                    val save = compose.onAllNodes((hasText("Save") or hasText("保存")) and hasClickAction()).onLast()
                    quality.performScrollTo()
                    save.assertIsEnabled()
                    quality.performClick()
                    input.performTextReplacement("101")
                    ok.assertIsNotEnabled()
                    input.performTextReplacement("64")
                    ok.assertIsEnabled()
                    cancel.performClick()
                    scenario.onActivity { check(it.viewModel.uiState.table.output.webpQuality == 85) }
                    quality.performClick()
                    input.performTextReplacement("64")
                    ok.performClick()
                    scenario.onActivity { check(it.viewModel.uiState.table.output.webpQuality == 64) }
                    quality.performClick()
                    input.performTextReplacement("")
                    ok.assertIsEnabled().performClick()
                    scenario.onActivity { check(it.viewModel.uiState.table.output.webpQuality == 85) }
                    save.assertIsEnabled()
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
