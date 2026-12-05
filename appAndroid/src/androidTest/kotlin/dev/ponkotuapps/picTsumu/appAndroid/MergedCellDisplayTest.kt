@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class MergedCellDisplayTest : FreeSpec({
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
                val deadline = SystemClock.uptimeMillis() + 15_000
                var found = false
                while (SystemClock.uptimeMillis() < deadline && !found) {
                    instrumentation.waitForIdleSync()
                    val screen = instrumentation.uiAutomation.takeScreenshot()
                    if (screen != null) {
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
                    }
                    if (!found) SystemClock.sleep(100)
                }
                found shouldBe true
                fun nodes(node: AccessibilityNodeInfo?): List<AccessibilityNodeInfo> = if (node == null) {
                    emptyList()
                } else {
                    listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }
                }
                val descriptions = nodes(
                    instrumentation.uiAutomation.rootInActiveWindow
                ).mapNotNull { it.contentDescription?.toString() }
                check(
                    descriptions.any {
                        it.contains("Merged: rows 1–2, columns 1–2") ||
                            it.contains("1 行目から 2 行目、1 列目から 2 列目まで連結")
                    }
                )
                check(descriptions.any { it.contains("Image with warning") || it.contains("警告のある画像") })
            }
        } finally {
            MainActivity.projectDirectoryOverride = null
            directory.deleteRecursively()
        }
    }
})
