@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class TableGestureTest : FreeSpec({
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
                fun redBounds(): IntArray? {
                    val screen = instrumentation.uiAutomation.takeScreenshot() ?: return null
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
                val deadline = SystemClock.uptimeMillis() + 15_000
                var original: IntArray? = null
                while (SystemClock.uptimeMillis() < deadline && original == null) {
                    instrumentation.waitForIdleSync()
                    original = redBounds()
                    if (original == null) SystemClock.sleep(100)
                }
                val before = requireNotNull(original)
                val cx = (before[0] + before[2]) / 2f
                val cy = (before[1] + before[3]) / 2f
                val downTime = SystemClock.uptimeMillis()
                fun send(action: Int, points: List<Pair<Float, Float>>) {
                    val properties = points.indices.map { index ->
                        MotionEvent.PointerProperties().apply {
                            id = index
                            toolType = MotionEvent.TOOL_TYPE_FINGER
                        }
                    }.toTypedArray()
                    val coords = points.map { (x, y) ->
                        MotionEvent.PointerCoords().apply {
                            this.x = x
                            this.y = y
                            pressure = 1f
                            this.size = 1f
                        }
                    }.toTypedArray()
                    val event = MotionEvent.obtain(
                        downTime, SystemClock.uptimeMillis(), action, points.size, properties, coords,
                        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
                    )
                    try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, listOf((cx - 30) to cy))
                send(
                    MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    listOf((cx - 30) to cy, (cx + 30) to cy)
                )
                // 高密度端末のタッチスロップを超えた後も十分な移動量を確保する。
                for (i in 1..20) {
                    SystemClock.sleep(
                        20
                    )
                    send(MotionEvent.ACTION_MOVE, listOf((cx - 30 - i * 3) to cy, (cx + 30 + i * 3) to cy))
                }
                send(
                    MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    listOf((cx - 90) to cy, (cx + 90) to cy)
                )
                send(MotionEvent.ACTION_UP, listOf((cx - 90) to cy))
                instrumentation.waitForIdleSync()
                SystemClock.sleep(300)
                val zoomed = requireNotNull(redBounds())
                check((zoomed[2] - zoomed[0]) > (before[2] - before[0]) * 1.1f) {
                    "pinch did not enlarge the visible image: before=${before.contentToString()} " +
                        "zoomed=${zoomed.contentToString()}"
                }
                val zx = (zoomed[0] + zoomed[2]) / 2f
                val zy = (zoomed[1] + zoomed[3]) / 2f
                val swipeDown = SystemClock.uptimeMillis()
                fun swipe(action: Int, x: Float, y: Float) {
                    val properties = arrayOf(
                        MotionEvent.PointerProperties().apply {
                            id = 0
                            toolType = MotionEvent.TOOL_TYPE_FINGER
                        }
                    )
                    val coords = arrayOf(
                        MotionEvent.PointerCoords().apply {
                            this.x = x
                            this.y = y
                            pressure = 1f
                            this.size = 1f
                        }
                    )
                    val event = MotionEvent.obtain(
                        swipeDown, SystemClock.uptimeMillis(), action, 1, properties, coords,
                        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
                    )
                    try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
                }
                swipe(MotionEvent.ACTION_DOWN, zx, zy)
                for (i in 1..10) {
                    SystemClock.sleep(20)
                    swipe(MotionEvent.ACTION_MOVE, zx - i * 8, zy - i * 8)
                }
                swipe(MotionEvent.ACTION_UP, zx - 80, zy - 80)
                instrumentation.waitForIdleSync()
                SystemClock.sleep(300)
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
