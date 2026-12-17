@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.matchers.shouldBe
import java.io.File

internal class OutputLayoutUiTest : AppUiSpec({
    "output layout validates input and persists the edited frame" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "output-layout-ui-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        try {
            val source = File(directory, "image.png")
            instrumentation.context.assets.open(
                "input.png"
            ).use { input -> source.outputStream().use { input.copyTo(it) } }
            val store = AndroidProjectStore(File(directory, "project.json"))
            store.save(
                ProjectTable(
                    1,
                    1,
                    1,
                    listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            source.absolutePath,
                            sourceSize = ProjectTable.SourceSize(2, 2)
                        )
                    ),
                    emptyList()
                )
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun waitFor(description: String, predicate: () -> Boolean) {
                    compose.waitUntil(description, 20_000, predicate)
                }
                awaitProject(scenario)
                clickApp("Save", "保存")
                waitFor("preview") {
                    var ready = false
                    scenario.onActivity {
                        ready = it.viewModel.uiState.previewImage != null && !it.viewModel.uiState.previewLoading &&
                            it.loadedUiState?.isBusy == false
                    }
                    ready
                }
                val reset = label("Reset preview zoom", "プレビューの拡大率を戻す") and hasClickAction()
                awaitNode(reset).assertIsNotEnabled()
                val preview = awaitNode(label("Output preview", "出力プレビュー"))
                preview.zoomIn()
                awaitNode(reset and isEnabled()).assertIsEnabled()
                val beforePan = preview.bitmap()
                preview.performTouchInput { swipe(center, center + Offset(60f, 60f), 300) }
                val afterPan = preview.bitmap()
                var changed = 0
                for (y in 0 until beforePan.height step 3) {
                    for (x in 0 until beforePan.width step 3) {
                        if (beforePan.getPixel(x, y) != afterPan.getPixel(x, y)) changed++
                    }
                }
                beforePan.recycle()
                afterPan.recycle()
                check(changed > 100) { "Panning did not visibly move the preview (changed samples: $changed)" }
                compose.onNode(reset).performClick()
                awaitNode(reset and isNotEnabled()).assertIsNotEnabled()
                clickApp("Image layout", "出力画像のレイアウト")
                val left = label("Outer frame 1 left width", "外枠1の左辺の幅") and hasSetTextAction()
                val field = awaitNode(left).performScrollTo()
                val ok = compose.onNode(hasText("OK") and hasClickAction())
                field.performTextReplacement("-1")
                ok.assertIsNotEnabled()
                field.performTextReplacement("12")
                ok.assertIsEnabled()
                // 回転しても同じActivity・同じ待機中ダイアログと未確定入力を維持する。
                lateinit var originalActivity: MainActivity
                var originalRequested = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                var originalOrientation = Configuration.ORIENTATION_UNDEFINED
                scenario.onActivity {
                    originalActivity = it
                    originalRequested = it.requestedOrientation
                    originalOrientation = it.resources.configuration.orientation
                }
                try {
                    val target = if (originalOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                        Configuration.ORIENTATION_PORTRAIT
                    } else {
                        Configuration.ORIENTATION_LANDSCAPE
                    }
                    scenario.onActivity {
                        it.requestedOrientation = if (target == Configuration.ORIENTATION_LANDSCAPE) {
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                    waitFor("rotation while editing") {
                        var rotated = false
                        scenario.onActivity {
                            check(it === originalActivity) { "Activity recreated during rotation" }
                            rotated = it.resources.configuration.orientation == target
                        }
                        rotated
                    }
                    field.assertTextContains("12")
                    scenario.onActivity {
                        it.requestedOrientation = if (originalOrientation == Configuration.ORIENTATION_LANDSCAPE) {
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                    waitFor("rotation back while editing") {
                        var rotated = false
                        scenario.onActivity {
                            check(it === originalActivity)
                            rotated = it.resources.configuration.orientation == originalOrientation
                        }
                        rotated
                    }
                    field.assertTextContains("12")
                } finally {
                    scenario.onActivity { it.requestedOrientation = originalRequested }
                }
                ok.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
                waitFor("persisted width") { store.load()?.output?.outer?.left == 12L }
                waitFor("updated preview") {
                    var updated = false
                    scenario.onActivity {
                        updated = it.viewModel.uiState.previewImage?.width == 14 &&
                            it.viewModel.uiState.previewImage?.height == 2 && !it.viewModel.uiState.previewLoading
                    }
                    updated
                }
                scenario.recreate()
                waitFor("restored width") {
                    var restored = false
                    scenario.onActivity { restored = it.loadedUiState?.table?.output?.outer?.left == 12L }
                    restored
                }
                store.load()!!.output.outer.left shouldBe 12L
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
