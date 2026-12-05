@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.Screen
import org.junit.Rule
import java.io.File
import io.kotest.runner.junit4.FreeSpec as PlatformFreeSpec

/** 元画像の消失が保存画面と保存直前に通知されることを確認する。 */
internal class MissingSourceDisplayTest : PlatformFreeSpec() {
    @get:Rule
    val compose = createEmptyComposeRule()

    init {
        "存在しない元画像を保存画面で通知する" {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val directory = File(context.cacheDir, "missing-source-${System.nanoTime()}")
            check(directory.mkdir())
            MainActivity.projectDirectoryOverride = directory
            try {
                val missing = File(directory, "missing.png")
                AndroidProjectStore(File(directory, "project.json")).save(
                    ProjectTable(
                        1,
                        1,
                        1,
                        listOf(
                            ProjectTable.Cell(0, 0, missing.absolutePath, sourceSize = ProjectTable.SourceSize(2, 2))
                        ),
                        emptyList(),
                    )
                )
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(15_000) {
                        var opened = false
                        scenario.onActivity { activity ->
                            activity.loadedUiState?.let {
                                it.select(
                                    Screen.Save
                                )
                                opened = true
                            }
                        }
                        opened
                    }
                    val message = hasText("A source image is missing or cannot be read.") or
                        hasText("元画像が見つからないか、読み取れません。")
                    compose.waitUntil(15_000) { compose.onAllNodes(message).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNode(message).assertExists()
                    compose.onAllNodes(
                        (hasText("Save") or hasText("保存")) and hasClickAction()
                    ).onLast().assertIsNotEnabled()
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
        "プレビュー後に消えた元画像を保存直前に検出する" {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val directory = File(instrumentation.targetContext.cacheDir, "removed-source-${System.nanoTime()}")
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
                    )
                )
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    compose.waitUntil(20_000) {
                        var opened = false
                        scenario.onActivity { activity ->
                            activity.loadedUiState?.let {
                                it.select(
                                    Screen.Save
                                )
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
                    val freeWork = hasText("Free work space:", substring = true) or hasText(
                        "作業領域の空き容量：",
                        substring =
                        true
                    )
                    val freeDestination = hasText("Output folder free space:", substring = true) or hasText(
                        "保存先の空き容量：",
                        substring = true
                    )
                    compose.waitUntil(
                        20_000
                    ) {
                        compose.onAllNodes(freeWork).fetchSemanticsNodes().isNotEmpty() &&
                            compose.onAllNodes(freeDestination).fetchSemanticsNodes().isNotEmpty()
                    }
                    val save = compose.onAllNodes((hasText("Save") or hasText("保存")) and hasClickAction()).onLast()
                    check(source.delete())
                    save.performClick()
                    val message = hasText("A source image is missing or cannot be read.") or
                        hasText("元画像が見つからないか、読み取れません。")
                    compose.waitUntil(20_000) { compose.onAllNodes(message).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNode(message).assertExists()
                    check(AndroidSaveJob.state.value !is SaveState.Running)
                }
            } finally {
                MainActivity.projectDirectoryOverride = null
                directory.deleteRecursively()
            }
        }
    }
}
