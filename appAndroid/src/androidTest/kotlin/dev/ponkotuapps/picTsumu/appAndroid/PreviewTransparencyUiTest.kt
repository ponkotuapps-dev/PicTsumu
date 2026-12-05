@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.Screen
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class PreviewTransparencyUiTest : FreeSpec({
    "透明・白黒画像を市松模様に表示し出力背景色を反映する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val project = File(instrumentation.targetContext.cacheDir, "preview-alpha-${System.nanoTime()}").apply {
            check(mkdir())
        }
        MainActivity.projectDirectoryOverride = project
        try {
            val source = File(project, "image.png")
            val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            for (y in 0 until 50) for (x in 0 until 100) bitmap.setPixel(x, y, if (x < 50) Color.BLACK else Color.WHITE)
            try {
                source.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bitmap.recycle() }
            val table = ProjectTable(
                1,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        source.absolutePath,
                        sourceSize = ProjectTable.SourceSize(100, 100)
                    )
                ),
                emptyList()
            )
            AndroidProjectStore(File(project, "project.json")).save(table)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun nodes(
                    node: AccessibilityNodeInfo?
                ): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
                fun await(label: String, predicate: () -> Boolean) {
                    val deadline = SystemClock.uptimeMillis() + 20_000
                    while (SystemClock.uptimeMillis() < deadline) {
                        instrumentation.waitForIdleSync()
                        if (predicate()) return
                        SystemClock.sleep(80)
                    }
                    error(
                        "Timed out $label: " + nodes(instrumentation.uiAutomation.rootInActiveWindow).mapNotNull {
                            it.text ?: it.contentDescription
                        }
                    )
                }
                await("save screen") {
                    var opened = false
                    scenario.onActivity {
                        it.loadedUiState?.let { state ->
                            state.select(Screen.Save)
                            opened = true
                        }
                    }
                    opened
                }
                fun previewPixel(): Int? {
                    var pixel: Int? = null
                    scenario.onActivity { activity ->
                        if (!activity.viewModel.uiState.previewLoading) {
                            activity.viewModel.uiState.previewImage?.asAndroidBitmap()?.let {
                                pixel = it.getPixel(it.width / 2, it.height * 3 / 4)
                            }
                        }
                    }
                    return pixel
                }
                await("transparent preview") { previewPixel()?.let { Color.alpha(it) == 0 } == true }
                await("preview component") {
                    nodes(instrumentation.uiAutomation.rootInActiveWindow).any {
                        it.contentDescription?.toString() in setOf("Output preview", "出力プレビュー")
                    }
                }
                val preview = nodes(instrumentation.uiAutomation.rootInActiveWindow).first {
                    it.contentDescription?.toString() in setOf("Output preview", "出力プレビュー")
                }
                val bounds = Rect().also(preview::getBoundsInScreen)
                val side = minOf(bounds.width(), bounds.height())
                val x0 = bounds.centerX() - side / 2
                val y0 = bounds.centerY() - side / 2
                SystemClock.sleep(300)
                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                try {
                    val black = screenshot.getPixel(x0 + side / 4, y0 + side / 4)
                    val white = screenshot.getPixel(x0 + side * 3 / 4, y0 + side / 4)
                    check(
                        Color.red(black) < 32 && Color.green(black) < 32 && Color.blue(black) < 32
                    ) { "black icon pixel: $black" }
                    check(
                        Color.red(white) > 220 && Color.green(white) > 220 && Color.blue(white) > 220
                    ) { "white icon pixel: $white" }
                    val colors = mutableSetOf<Int>()
                    for (y in (y0 + side * 3 / 5) until (y0 + side * 4 / 5) step 4) for (x in (x0 + side / 4) until (
                        x0 +
                            side * 3 / 4
                        ) step 4) {
                        val color = screenshot.getPixel(x, y)
                        if (Color.red(color) == Color.green(color) && Color.green(color) == Color.blue(color)) {
                            colors.add(
                                Color.red(color)
                            )
                        }
                    }
                    val lightTiles = setOf(0xD0, 0x8B)
                    val darkTiles = setOf(0x34, 0x71)
                    val chicTiles = setOf(0x37, 0x77)
                    check(
                        colors.containsAll(lightTiles) || colors.containsAll(darkTiles) || colors.containsAll(chicTiles)
                    ) {
                        "checker colors: $colors"
                    }
                } finally { screenshot.recycle() }
                var beforeJpeg: androidx.compose.ui.graphics.ImageBitmap? = null
                scenario.onActivity {
                    beforeJpeg = it.viewModel.uiState.previewImage
                    it.viewModel.picTsumuController.saveController.onOutputSettingsChange(
                        it.loadedUiState!!.table.output.copy(format = ProjectTable.OutputFormat.JPEG)
                    )
                }
                await("JPEG preview remains transparent") {
                    var refreshed = false
                    scenario.onActivity {
                        refreshed = it.loadedUiState?.table?.output?.format == ProjectTable.OutputFormat.JPEG &&
                            it.viewModel.uiState.previewImage != null &&
                            it.viewModel.uiState.previewImage !== beforeJpeg && !it.viewModel.uiState.previewLoading
                    }
                    refreshed && previewPixel()?.let { Color.alpha(it) == 0 } == true
                }
                scenario.onActivity {
                    it.viewModel.picTsumuController.saveController.onOutputSettingsChange(
                        it.loadedUiState!!.table.output.copy(backgroundArgb = 0xffff0000L),
                    )
                }
                await("opaque background preview") {
                    previewPixel()?.let { Color.alpha(it) == 255 && Color.red(it) > 220 && Color.green(it) < 35 } ==
                        true
                }
                SystemClock.sleep(250)
                val opaque = instrumentation.uiAutomation.takeScreenshot()
                try {
                    val pixel = opaque.getPixel(bounds.centerX(), y0 + side * 3 / 4)
                    check(
                        Color.red(pixel) > 220 && Color.green(pixel) < 35 && Color.blue(pixel) < 35
                    ) { "background pixel: $pixel" }
                } finally { opaque.recycle() }
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            project.deleteRecursively()
        }
    }
})
