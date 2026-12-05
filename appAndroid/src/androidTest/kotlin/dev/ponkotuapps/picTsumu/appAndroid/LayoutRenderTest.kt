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
            preferences.cellPaddingLeft.set(7)
            preferences.cellSizeLimitMode.set(ProjectTable.LimitMode.LONG_WITHIN)
            preferences.cellSizeLimitValue.set(123)
            val repository = AndroidProjectRepository(work, preferences)
            val table = repository.importAt(ByteArrayInputStream(bytes.toByteArray()), 10000, 0, 0)
            table.cells.single().settings.padding.left shouldBe 7L
            table.cells.single().settings.sizeLimit shouldBe ProjectTable.SizeLimit(
                ProjectTable.LimitMode.LONG_WITHIN,
                123
            )
            preferences.cellPaddingLeft.set(13)
            repository.load().cells.single().settings.padding.left shouldBe 7L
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
                            padding = ProjectTable.Padding(1, 1, 1, 1),
                            backgroundArgb = 0xff0000ff
                        )
                    )
                ),
                emptyList(),
                ProjectTable.OutputSettings(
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
})
