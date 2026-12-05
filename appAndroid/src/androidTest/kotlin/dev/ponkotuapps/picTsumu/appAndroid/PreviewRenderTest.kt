@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableLayout
import dev.ponkotuapps.picTsumu.common.model.previewPlan
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File

internal class PreviewRenderTest : FreeSpec({
    "共通レイアウトの WebP プレビューを JNI で描画する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val work = File(instrumentation.targetContext.cacheDir, "preview-test-${System.nanoTime()}")
        check(work.mkdir())
        try {
            val input = File(work, "source.png")
            instrumentation.context.assets.open(
                "input.png"
            ).use { source -> input.outputStream().use { source.copyTo(it) } }
            val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(input.absolutePath, dimensions)
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        input.absolutePath,
                        sourceSize = ProjectTable.SourceSize(
                            dimensions.outWidth.toLong(),
                            dimensions.outHeight.toLong()
                        )
                    )
                ),
                emptyList()
            )
            val output = File(work, "preview.webp")
            val plan = TableLayout.previewPlan(table, output.absolutePath, work.absolutePath, 100, 100)
            val spec = File(work, "preview.json").apply { writeText(plan.toJson()) }
            val events = object : NativeBridge.Events {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onError(message: String) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try { NativeBridge.render(spec.absolutePath, handle, events) shouldBe 0 } finally {
                NativeBridge.releaseCancelHandle(
                    handle
                )
            }
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try { (bitmap.width to bitmap.height) shouldBe plan.outputSize() } finally { bitmap.recycle() }
        } finally { work.deleteRecursively() }
    }
})
