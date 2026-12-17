@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import java.io.File

internal class PreviewTransparencyUiTest : AppUiSpec({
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
                emptyList(),
                output = ProjectTable.OutputSettings(format = ProjectTable.OutputFormat.PNG),
            )
            AndroidProjectStore(File(project, "project.json")).save(table)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun await(description: String, predicate: () -> Boolean) {
                    compose.waitUntil(description, 20_000, predicate)
                }
                awaitProject(scenario)
                clickApp("Save", "保存")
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
                val preview = awaitNode(label("Output preview", "出力プレビュー"))
                val screenshot = preview.bitmap()
                val side = minOf(screenshot.width, screenshot.height)
                val x0 = screenshot.width / 2 - side / 2
                val y0 = screenshot.height / 2 - side / 2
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
                // 保存形式だけを変えた場合は、透過を保持したプレビューを再利用する。
                clickApp("Output format", "保存形式", scroll = true)
                clickApp("JPEG")
                awaitActivity(scenario) {
                    it.loadedUiState?.table?.output?.format == ProjectTable.OutputFormat.JPEG &&
                        !it.viewModel.uiState.previewLoading
                }
                check(previewPixel()?.let { Color.alpha(it) == 0 } == true)
                scenario.onActivity {
                    it.viewModel.picTsumuController.saveController.onOutputSettingsChange(
                        it.loadedUiState!!.table.output.copy(backgroundArgb = 0xffff0000L),
                    )
                }
                await("opaque background preview") {
                    previewPixel()?.let { Color.alpha(it) == 255 && Color.red(it) > 220 && Color.green(it) < 35 } ==
                        true
                }
                val opaque = preview.bitmap()
                try {
                    val pixel = opaque.getPixel(opaque.width / 2, y0 + side * 3 / 4)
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
