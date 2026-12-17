@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import java.io.File

internal class WideTableDisplayTest : AppUiSpec({
    "最大列数の表を高密度画面に表示する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "wide-display-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        try {
            val source = File(directory, "image.png")
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            for (file in listOf(source, File(source.path + ".thum"))) {
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            bitmap.eraseColor(Color.BLUE)
            val blue = File(directory, "blue.png")
            for (file in listOf(blue, File(blue.path + ".thum"))) {
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            bitmap.recycle()
            AndroidProjectStore(File(directory, "project.json")).save(
                ProjectTable(
                    revision = 1,
                    columns = 1024,
                    rows = 1,
                    cells = listOf(
                        ProjectTable.Cell(0, 0, source.absolutePath, sourceSize = ProjectTable.SourceSize(8, 8)),
                        ProjectTable.Cell(1, 0, blue.absolutePath, sourceSize = ProjectTable.SourceSize(8, 8)),
                        ProjectTable.Cell(1023, 0, source.absolutePath, sourceSize = ProjectTable.SourceSize(8, 8))
                    ),
                    merges = emptyList(),
                )
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val viewport = awaitNode(hasTestTag("table-viewport"))
                var redX = 0f
                var redY = 0f
                var initialRedLeft = 0
                compose.waitUntil(15_000) {
                    val screen = viewport.bitmap()
                    var minX = screen.width
                    var maxX = -1
                    var minY = screen.height
                    var maxY = -1
                    for (y in 0 until screen.height step 5) for (x in 0 until screen.width step 5) {
                        when (screen.getPixel(x, y)) {
                            Color.RED -> {
                                minX = minOf(minX, x)
                                maxX = maxOf(maxX, x)
                                minY = minOf(minY, y)
                                maxY = maxOf(maxY, y)
                            }
                        }
                    }
                    val found = maxX > minX && maxY > minY
                    if (found) {
                        redX = (minX + maxX) / 2f
                        redY = (minY + maxY) / 2f
                        initialRedLeft = minX
                    }
                    screen.recycle()
                    found
                }
                viewport.performTouchInput { swipe(Offset(redX, redY), Offset(redX - 180f, redY), 300) }
                val after = viewport.bitmap()
                var bluePixels = 0
                var redLeft = after.width
                for (y in 0 until after.height step 5) for (x in 0 until after.width step 5) {
                    if (after.getPixel(x, y) == Color.BLUE) bluePixels++
                    if (after.getPixel(x, y) == Color.RED) redLeft = minOf(redLeft, x)
                }
                check(bluePixels > 0 && (redLeft == after.width || redLeft < initialRedLeft)) {
                    "scroll did not move table: initialRedLeft=$initialRedLeft redLeft=$redLeft bluePixels=$bluePixels"
                }
                after.recycle()
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
