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

internal class TableGestureTest : AppUiSpec({
    "ピンチで拡大し斜めスワイプで表を移動する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.cacheDir, "table-gestures-${System.nanoTime()}")
        check(directory.mkdir())
        MainActivity.projectDirectoryOverride = directory
        try {
            fun image(name: String, color: Int): String {
                val file = File(directory, name)
                val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                for (output in listOf(
                    file,
                    File(file.path + ".thum")
                )) output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
                return file.absolutePath
            }
            val red = image("red.png", Color.RED)
            val other = image("other.png", Color.GREEN)
            val size = ProjectTable.SourceSize(8, 8)
            AndroidProjectStore(File(directory, "project.json")).save(
                ProjectTable(
                    1,
                    10,
                    10,
                    listOf(
                        ProjectTable.Cell(0, 0, other, sourceSize = size),
                        ProjectTable.Cell(1, 0, red, sourceSize = size),
                        ProjectTable.Cell(9, 9, other, sourceSize = size)
                    ),
                    emptyList()
                )
            )
            ActivityScenario.launch(MainActivity::class.java).use {
                val viewport = awaitNode(hasTestTag("table-viewport"))
                fun redBounds(): IntArray? {
                    val screen = viewport.bitmap()
                    var left = screen.width
                    var right = -1
                    var top = screen.height
                    var bottom = -1
                    for (y in 0 until screen.height step 3) for (x in 0 until screen.width step 3) {
                        if (screen.getPixel(x, y) == Color.RED) {
                            left = minOf(left, x)
                            right = maxOf(right, x)
                            top = minOf(top, y)
                            bottom = maxOf(bottom, y)
                        }
                    }
                    screen.recycle()
                    return if (right > left && bottom > top) intArrayOf(left, top, right, bottom) else null
                }
                var original: IntArray? = null
                compose.waitUntil(15_000) {
                    original = redBounds()
                    original != null
                }
                val before = requireNotNull(original)
                val cx = (before[0] + before[2]) / 2f
                val cy = (before[1] + before[3]) / 2f
                viewport.zoomIn(Offset(cx, cy))
                val zoomed = requireNotNull(redBounds())
                check((zoomed[2] - zoomed[0]) > (before[2] - before[0]) * 1.1f) {
                    "pinch did not enlarge the visible image: before=${before.contentToString()} " +
                        "zoomed=${zoomed.contentToString()}"
                }
                val zx = (zoomed[0] + zoomed[2]) / 2f
                val zy = (zoomed[1] + zoomed[3]) / 2f
                viewport.performTouchInput { swipe(Offset(zx, zy), Offset(zx - 80f, zy - 80f), 300) }
                val moved = requireNotNull(redBounds())
                check(
                    (moved[0] + moved[2]) < (zoomed[0] + zoomed[2]) - 30 &&
                        (moved[1] + moved[3]) < (zoomed[1] + zoomed[3]) - 30
                ) {
                    "diagonal swipe did not move both axes: zoomed=${zoomed.contentToString()} " +
                        "moved=${moved.contentToString()}"
                }
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
