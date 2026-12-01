package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.Screen
import org.junit.Rule
import java.io.File

/** 保存画面の品質入力と保存ボタンの関係を実画面で確認する。 */
class OutputQualityUiTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "範囲外の WebP 品質では保存できず修正すると再び保存できる" {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val directory = File(instrumentation.targetContext.cacheDir, "output-quality-ui-${System.nanoTime()}")
            check(directory.mkdir())
            MainActivity.projectDirectoryOverride = directory
            try {
                val source = File(directory, "image.png")
                instrumentation.context.assets.open("input.png").use { input -> source.outputStream().use { input.copyTo(it) } }
                AndroidProjectStore(File(directory, "project.json")).save(ProjectTable(1, 1, 1,
                    listOf(ProjectTable.Cell(0, 0, source.absolutePath, sourceSize = ProjectTable.SourceSize(2, 2))),
                    emptyList(), output = ProjectTable.OutputSettings(format = ProjectTable.OutputFormat.WEBP)))
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(20_000) {
                        var opened = false
                        scenario.onActivity { it.loadedUiState?.let { state -> state.select(Screen.Save); opened = true } }
                        opened
                    }
                    compose.waitUntil(20_000) {
                        var ready = false
                        scenario.onActivity { ready = it.viewModel.uiState.previewImage != null && !it.viewModel.uiState.previewLoading && it.loadedUiState?.isBusy == false }
                        ready
                    }
                    val quality = compose.onNode(hasSetTextAction())
                    val save = compose.onAllNodes((hasText("Save") or hasText("保存")) and hasClickAction()).onLast()
                    quality.performScrollTo()
                    save.assertIsEnabled()
                    quality.performTextReplacement("101")
                    save.assertIsNotEnabled()
                    quality.performTextReplacement("64")
                    save.assertIsEnabled()
                    quality.performTextReplacement("")
                    save.assertIsEnabled()
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
