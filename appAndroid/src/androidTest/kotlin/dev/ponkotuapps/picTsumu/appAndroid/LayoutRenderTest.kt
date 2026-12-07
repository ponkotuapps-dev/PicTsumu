@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.model.LayoutSource
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreMock
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

internal class LayoutRenderTest : FreeSpec({
    "画像取込み時のセル既定値を保存する" {
        val work = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "layout-import-${System.nanoTime()}"
        )
        work.mkdir() shouldBe true
        try {
            val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            val bytes = ByteArrayOutputStream()
            try { bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes) shouldBe true } finally { bitmap.recycle() }
            val preferences = AppPref(PrefStoreMock())
            preferences.cellHorizontalAlign.set(7)
            preferences.cellAllowDownscale.set(false)
            preferences.cellScaleRatio.set(3)
            val repository = AndroidProjectRepository(work, preferences)
            val table = repository.importAt(ByteArrayInputStream(bytes.toByteArray()), 10000, 0, 0)
            table.cells.single().settings.horizontalAlign shouldBe 7
            table.cells.single().settings.scaleRatio shouldBe 3
            table.cells.single().settings.allowDownscale shouldBe false
            preferences.cellHorizontalAlign.set(3)
            repository.load().cells.single().settings.horizontalAlign shouldBe 7
        } finally { work.deleteRecursively() shouldBe true }
    }
    "共通レイアウトの二重外枠と画像を JNI で描画する" {
        val work = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "layout-render-${System.nanoTime()}"
        )
        work.mkdir() shouldBe true
        try {
            val input = File(work, "input.png")
            val source = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            try {
                source.setPixel(0, 0, 0xffffffffu.toInt())
                input.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) shouldBe true }
            } finally { source.recycle() }
            val output = File(work, "output.png")
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        input.absolutePath,
                        ProjectTable.ImageSettings(
                            backgroundArgb = 0xff0000ff
                        )
                    )
                ),
                emptyList(),
                ProjectTable.OutputSettings(
                    imagePadding = ProjectTable.Padding(1, 1, 1, 1),
                    outer = ProjectTable.Padding(1, 1, 1, 1),
                    outerFrameArgb = 0x80ff0000,
                    innerFrame = ProjectTable.Padding(1, 1, 1, 1),
                    innerFrameArgb = 0xff00ff00,
                    backgroundArgb = 0xff0000ff
                )
            )
            val request = TableLayout.plan(
                table,
                mapOf(input.absolutePath to LayoutSource(input.absolutePath, 1, 1)),
                output.absolutePath,
                work.absolutePath
            )
            val spec = File(work, "request.json").apply { writeText(request.toJson()) }
            val events = object : NativeBridge.Events {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(spec.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                bitmap.width shouldBe 7
                bitmap.height shouldBe 7
                bitmap.getPixel(0, 3) shouldBe 0xff80007fu.toInt()
                bitmap.getPixel(1, 3) shouldBe 0xff00ff00u.toInt()
                bitmap.getPixel(2, 3) shouldBe 0xff0000ffu.toInt()
                bitmap.getPixel(3, 3) shouldBe 0xffffffffu.toInt()
            } finally { bitmap.recycle() }
        } finally { work.deleteRecursively() shouldBe true }
    }
    "JNI の画像クリップは元画像の座標と画像余白を保持する" {
        val work = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "layout-clip-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        try {
            val input = File(work, "input.png")
            val source = Bitmap.createBitmap(3, 1, Bitmap.Config.ARGB_8888)
            try {
                source.setPixel(0, 0, 0xffff0000u.toInt())
                source.setPixel(1, 0, 0xff00ff00u.toInt())
                source.setPixel(2, 0, 0xff0000ffu.toInt())
                input.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) shouldBe true }
            } finally { source.recycle() }
            val cell = ProjectTable.Cell(
                0,
                0,
                input.absolutePath,
                ProjectTable.ImageSettings(allowUpscale = false, allowDownscale = false, backgroundArgb = 0xffffffff),
                ProjectTable.SourceSize(3, 1),
            )
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(cell),
                emptyList(),
                output = ProjectTable.OutputSettings(imagePadding = ProjectTable.Padding(left = 1, right = 1)),
                columnSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 3)),
            )
            val output = File(work, "output.png")
            val request = TableLayout.plan(table, output.absolutePath, work.absolutePath)
            request.outputSize() shouldBe (3 to 1)
            val spec = File(work, "request.json").apply { writeText(request.toJson()) }
            val events = object : NativeBridge.Events {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(spec.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            val rendered = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                rendered.width shouldBe 3
                rendered.height shouldBe 1
                (0..2).map { rendered.getPixel(it, 0) } shouldBe
                    listOf(0xffffffffu.toInt(), 0xff00ff00u.toInt(), 0xffffffffu.toInt())
            } finally { rendered.recycle() }
        } finally { work.deleteRecursively() shouldBe true }
    }
})
