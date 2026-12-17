@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import java.io.File

internal class MergedCellDisplayTest : AppUiSpec({
    "結合セルに画像全体を一体として表示する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "merged-display-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        try {
            val source = File(directory, "image.png")
            val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            for (y in 0 until 64) for (x in 0 until 64) bitmap.setPixel(
                x,
                y,
                when {
                    y < 32 && x < 32 -> Color.RED
                    y < 32 -> Color.GREEN
                    x < 32 -> Color.BLUE
                    else -> Color.YELLOW
                }
            )
            for (file in listOf(source, File(source.path + ".thum"))) {
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            bitmap.recycle()
            AndroidProjectStore(File(directory, "project.json")).save(
                ProjectTable(
                    revision = 1,
                    columns = 2,
                    rows = 2,
                    cells = listOf(
                        ProjectTable.Cell(
                            0,
                            0,
                            source.absolutePath,
                            sourceSize = ProjectTable.SourceSize(64, 64),
                            warnings = listOf("test warning")
                        )
                    ),
                    merges = listOf(ProjectTable.Merge(0, 0, 1, 1, ProjectTable.Point(0, 0))),
                )
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                awaitProject(scenario)
                val viewport = awaitNode(hasTestTag("table-viewport"))
                compose.waitUntil(15_000) {
                    val screen = viewport.bitmap()
                    var found = false
                    var minX = screen.width
                    var minY = screen.height
                    var maxX = -1
                    var maxY = -1
                    for (y in 0 until screen.height step 3) for (x in 0 until screen.width step 3) {
                        if (screen.getPixel(x, y) == Color.RED) {
                            minX = minOf(minX, x)
                            minY = minOf(minY, y)
                            maxX = maxOf(maxX, x)
                            maxY = maxOf(maxY, y)
                        }
                    }
                    if (maxX - minX > 20 && maxY - minY > 20) {
                        val dx = maxX - minX
                        val dy = maxY - minY
                        val a = screen.getPixel(minX + dx / 2, minY + dy / 2)
                        val b = screen.getPixel(maxX + dx / 2, minY + dy / 2)
                        val c = screen.getPixel(minX + dx / 2, maxY + dy / 2)
                        val d = screen.getPixel(maxX + dx / 2, maxY + dy / 2)
                        found = listOf(a, b, c, d) == listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
                    }
                    screen.recycle()
                    found
                }
                awaitNode(
                    label("Merged: rows 1–2, columns 1–2", "1 行目から 2 行目、1 列目から 2 列目まで連結", substring = true)
                ).assertIsDisplayed()
                awaitNode(label("Image with warning", "警告のある画像", substring = true)).assertIsDisplayed()
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
