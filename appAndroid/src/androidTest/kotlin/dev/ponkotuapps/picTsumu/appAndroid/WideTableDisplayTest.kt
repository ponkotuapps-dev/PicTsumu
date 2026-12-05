@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class WideTableDisplayTest : FreeSpec({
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
                val deadline = SystemClock.uptimeMillis() + 15_000
                var found = false
                var redX = 0f
                var redY = 0f
                var initialRedLeft = 0
                while (SystemClock.uptimeMillis() < deadline && !found) {
                    instrumentation.waitForIdleSync()
                    val screen = instrumentation.uiAutomation.takeScreenshot()
                    if (screen != null) {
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
                        found = maxX > minX && maxY > minY
                        if (found) {
                            redX = (minX + maxX) / 2f
                            redY = (minY + maxY) / 2f
                            initialRedLeft = minX
                        }
                        screen.recycle()
                    }
                    if (!found) SystemClock.sleep(100)
                }
                found shouldBe true
                val downTime = SystemClock.uptimeMillis()
                fun send(action: Int, x: Float, time: Long) {
                    val event = MotionEvent.obtain(downTime, time, action, x, redY, 0)
                    try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, redX, downTime)
                for (step in 1..10) {
                    SystemClock.sleep(20)
                    send(MotionEvent.ACTION_MOVE, redX - step * 18f, SystemClock.uptimeMillis())
                }
                send(MotionEvent.ACTION_UP, redX - 180f, SystemClock.uptimeMillis())
                instrumentation.waitForIdleSync()
                SystemClock.sleep(300)
                val after = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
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
