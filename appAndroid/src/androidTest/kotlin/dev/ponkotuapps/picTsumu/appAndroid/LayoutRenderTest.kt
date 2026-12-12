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
    "ウェイトによる共通レイアウトを JNI で描画する" {
        val work = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "weighted-layout-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        try {
            fun source(name: String, width: Int, height: Int, color: Int): ProjectTable.Cell {
                val path = File(work, "$name.png")
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(color)
                    path.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) shouldBe true }
                } finally { bitmap.recycle() }
                return ProjectTable.Cell(
                    0,
                    0,
                    path.absolutePath,
                    sourceSize = ProjectTable.SourceSize(width.toLong(), height.toLong()),
                )
            }
            val table = ProjectTable(
                0,
                2,
                1,
                listOf(
                    source("red", 2, 2, 0xffff0000u.toInt()),
                    source("green", 4, 2, 0xff00ff00u.toInt()).copy(x = 1),
                ),
                emptyList(),
            )
            for (weight in listOf(50.0, 200.0)) {
                val weighted = table.copy(
                    columnSizes = mapOf(
                        0 to ProjectTable.AxisSize(weight = weight),
                        1 to ProjectTable.AxisSize(weight = weight * 2),
                    ),
                    output = table.output.copy(sizeLimit = ProjectTable.SizeLimit(inputRatio = 20)),
                )
                val output = File(work, "output-$weight.png")
                val request = TableLayout.plan(weighted, output.absolutePath, work.absolutePath)
                request.outputSize() shouldBe (6 to 2)
                val spec = File(work, "request.json").apply { writeText(request.toJson()) }
                val events = NativeRenderEvents()
                val handle = NativeBridge.createCancelHandle()
                try {
                    NativeBridge.render(spec.absolutePath, handle, events) shouldBe 0
                } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                val rendered = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
                try {
                    rendered.width shouldBe 6
                    rendered.height shouldBe 2
                    for (y in 0 until 2) for (x in 0 until 6) {
                        rendered.getPixel(x, y) shouldBe if (x < 2) 0xffff0000u.toInt() else 0xff00ff00u.toInt()
                    }
                } finally { rendered.recycle() }
            }
            val reduced = table.copy(
                cells = listOf(
                    source("tall", 1, 2, 0xffff0000u.toInt()),
                    source("square", 3, 3, 0xff00ff00u.toInt()).copy(x = 1),
                ),
                rowSizes = mapOf(0 to ProjectTable.AxisSize(ProjectTable.AxisSizeMode.FIXED, 2)),
                columnSizes = mapOf(0 to ProjectTable.AxisSize(reduceWhitespace = true)),
            )
            val output = File(work, "reduced.png")
            val request = TableLayout.plan(reduced, output.absolutePath, work.absolutePath)
            request.outputSize() shouldBe (3 to 2)
            val spec = File(work, "request.json").apply { writeText(request.toJson()) }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(spec.absolutePath, handle, NativeRenderEvents()) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            val rendered = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                rendered.width shouldBe 3
                rendered.height shouldBe 2
                for (y in 0 until 2) for (x in 0 until 3) {
                    rendered.getPixel(x, y) shouldBe if (x == 0) 0xffff0000u.toInt() else 0xff00ff00u.toInt()
                }
            } finally { rendered.recycle() }
        } finally { work.deleteRecursively() shouldBe true }
    }
    "JNI の区切り線は画像間隔との最大値の中央に描画される" {
        val work = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "layout-dividers-${System.nanoTime()}"
        ).apply { check(mkdir()) }
        try {
            val input = File(work, "input.png")
            val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(0xffffffffu.toInt())
                input.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) shouldBe true }
            } finally { bitmap.recycle() }
            val table = ProjectTable(
                0,
                2,
                2,
                (0..1).flatMap { y ->
                    (0..1).map { x ->
                        ProjectTable.Cell(x, y, input.absolutePath, sourceSize = ProjectTable.SourceSize(2, 2))
                    }
                },
                emptyList(),
                ProjectTable.OutputSettings(
                    backgroundArgb = 0xff000000,
                    horizontalGap = 4,
                    verticalGap = 1,
                    verticalDivider = ProjectTable.Divider(2, 0xffff0000),
                    horizontalDivider = ProjectTable.Divider(3, 0xff00ff00),
                ),
            )
            val output = File(work, "output.png")
            val request = TableLayout.plan(table, output.absolutePath, work.absolutePath)
            request.outputSize() shouldBe (12 to 13)
            val spec = File(work, "request.json").apply { writeText(request.toJson()) }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(spec.absolutePath, handle, NativeRenderEvents()) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            val rendered = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                rendered.width shouldBe 12
                rendered.height shouldBe 13
                for (y in 0 until 13) for (x in 0 until 12) {
                    val expected = when {
                        y in 0..2 || y in 5..7 || y in 10..12 -> 0xff00ff00u
                        x in 0..1 || x in 5..6 || x in 10..11 -> 0xffff0000u
                        x == 4 || x == 7 -> 0xff000000u
                        else -> 0xffffffffu
                    }
                    rendered.getPixel(x, y) shouldBe expected.toInt()
                }
            } finally { rendered.recycle() }

            val transparentOutput = File(work, "transparent-divider.png")
            val transparent = table.copy(
                output = table.output.copy(verticalDivider = ProjectTable.Divider(10, 0x00ff0000)),
            )
            val transparentRequest = TableLayout.plan(transparent, transparentOutput.absolutePath, work.absolutePath)
            transparentRequest.outputSize() shouldBe (8 to 13)
            spec.writeText(transparentRequest.toJson())
            val transparentHandle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(spec.absolutePath, transparentHandle, NativeRenderEvents()) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(transparentHandle) shouldBe 0 }
            val transparentBitmap = requireNotNull(BitmapFactory.decodeFile(transparentOutput.absolutePath))
            try {
                transparentBitmap.width shouldBe 8
                transparentBitmap.height shouldBe 13
                for (y in 0 until 13) for (x in 0 until 8) {
                    val expected = when {
                        y in 0..2 || y in 5..7 || y in 10..12 -> 0xff00ff00u
                        x in 2..5 -> 0xff000000u
                        else -> 0xffffffffu
                    }
                    transparentBitmap.getPixel(x, y) shouldBe expected.toInt()
                }
            } finally { transparentBitmap.recycle() }

            val merged = table.copy(
                cells = table.cells.filterNot { it.x == 1 && it.y == 0 },
                merges = listOf(ProjectTable.Merge(0, 0, 1, 0, ProjectTable.Point(0, 0))),
                output = table.output.copy(verticalGap = 7),
            )
            val mergedOutput = File(work, "merged.png")
            val mergedRequest = TableLayout.plan(merged, mergedOutput.absolutePath, work.absolutePath)
            mergedRequest.outputSize() shouldBe (12 to 17)
            spec.writeText(mergedRequest.toJson())
            val mergedHandle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(spec.absolutePath, mergedHandle, NativeRenderEvents()) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(mergedHandle) shouldBe 0 }
            val mergedBitmap = requireNotNull(BitmapFactory.decodeFile(mergedOutput.absolutePath))
            try {
                for (x in 5..6) {
                    for (y in 5..6) mergedBitmap.getPixel(x, y) shouldBe 0xff000000u.toInt()
                    for (y in 7..9) mergedBitmap.getPixel(x, y) shouldBe 0xff00ff00u.toInt()
                    for (y in 10..13) mergedBitmap.getPixel(x, y) shouldBe 0xffff0000u.toInt()
                }
            } finally { mergedBitmap.recycle() }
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
