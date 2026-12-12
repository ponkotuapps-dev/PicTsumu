@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Device tests use the target application's private storage and actual JNI library. */
internal class NativeRenderTest : FreeSpec({
    val renderFixture = NativeRenderFixture()
    beforeEach { renderFixture.open() }
    afterEach { renderFixture.close() }

    "サムネイルと元画像の寸法を返す" {
        val work = renderFixture.work
        val input = File(work, "thumbnail-input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "thumbnail.thum")
        val request = File(work, "thumbnail.json").apply {
            writeText(
                JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 1).put("maxHeight", 1)
                    .toString()
            )
        }
        var result: List<Long>? = null
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) {
                result = listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight)
            }
        }
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        result shouldBe listOf(2L, 2L, 1L, 1L)
        output.inputStream().use { stream ->
            val header = ByteArray(12)
            stream.read(header) shouldBe 12
            String(header, 0, 4, Charsets.US_ASCII) shouldBe "RIFF"
            String(header, 8, 4, Charsets.US_ASCII) shouldBe "WEBP"
        }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try {
            bitmap.width shouldBe 1
            bitmap.height shouldBe 1
            bitmap.getPixel(0, 0) shouldBe 0xff808040.toInt()
        } finally { bitmap.recycle() }
        output.delete() shouldBe true
        result = null
        val cancelled = NativeBridge.createCancelHandle()
        try {
            NativeBridge.cancelHandle(cancelled) shouldBe 0
            NativeBridge.thumbnail(request.absolutePath, cancelled, events) shouldBe 4
            result shouldBe null
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(cancelled) shouldBe 0 }
        val callbackFailure = NativeBridge.createCancelHandle()
        val failingEvents = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) { error("thumbnail callback") }
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) = Unit
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) = Unit
        }
        try {
            shouldThrow<IllegalStateException> {
                NativeBridge.thumbnail(request.absolutePath, callbackFailure, failingEvents)
            }.message shouldBe "thumbnail callback"
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(callbackFailure) shouldBe 0 }
        request.writeText(JSONObject(request.readText()).put("maxWidth", 0).toString())
        var failure: String? = null
        var unexpectedResult = false
        val invalidEvents = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { failure = message }
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) { unexpectedResult = true }
        }
        val invalidHandle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(request.absolutePath, invalidHandle, invalidEvents) shouldBe 1
            (failure?.contains("bounds") == true) shouldBe true
            unexpectedResult shouldBe false
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(invalidHandle) shouldBe 0 }
    }

    "JNI は JSON5 の描画とサムネイル要求を受け付ける" {
        val work = renderFixture.work
        val input = File(work, "input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "output.png")
        val render = File(work, "render.json5").apply {
            writeText(
                """
            { // unquoted keys, single-quoted strings, hex and trailing commas
              version: 1, output: {filePath: ${JSONObject.quote(output.absolutePath)}, format: 'png',},
              workDir: ${JSONObject.quote(work.absolutePath)},
              drawCommands: [{type: 'rectFill', left: 0, top: 0, right: 0x2, bottom: 2, color: '#FF00FF00',},],
            }
                """.trimIndent()
            )
        }
        val handle = NativeBridge.createCancelHandle()
        val renderEvents = NativeRenderEvents()
        try {
            NativeBridge.render(render.absolutePath, handle, renderEvents) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        renderEvents.logs.first() shouldBe "Render started"
        renderEvents.logs.last() shouldBe "Render completed"
        renderEvents.logs.count { it == "Render completed" } shouldBe 1
        val image = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try {
            image.width shouldBe 2
            image.height shouldBe 2
        } finally { image.recycle() }
        val thumbnail = File(work, "input.thum")
        val request = File(work, "thumbnail.json5").apply {
            writeText(
                """
            {inFile: ${JSONObject.quote(input.absolutePath)}, outFile: ${JSONObject.quote(thumbnail.absolutePath)},
             maxWidth: 0x1, maxHeight: 1,}
                """.trimIndent()
            )
        }
        var dimensions: List<Long>? = null
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) {
                dimensions = listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight)
            }
        }
        val thumbnailHandle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(request.absolutePath, thumbnailHandle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(thumbnailHandle) shouldBe 0 }
        dimensions shouldBe listOf(2L, 2L, 1L, 1L)
        thumbnail.exists() shouldBe true
    }

    "矩形塗りの画素と行進捗を返す" {
        val work = renderFixture.work
        val output = File(work, "fill.png")
        val handle = NativeBridge.createCancelHandle()
        (handle > 0) shouldBe true
        val progress = LongArray(2)
        val events = NativeRenderEvents { row, total ->
            progress[0] = row
            progress[1] = total
        }
        val result = NativeBridge.render(
            renderFixture.request(output, renderFixture.fill()).absolutePath,
            handle,
            events,
        )
        result shouldBe 0
        progress.toList() shouldBe listOf(2L, 2L)
        events.logs shouldBe listOf("Render started")
        events.errors shouldBe emptyList()
        NativeBridge.releaseCancelHandle(handle) shouldBe 0
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        bitmap.width shouldBe 3
        bitmap.height shouldBe 2
        for (y in 0..1) for (x in 0..2) bitmap.getPixel(x, y) shouldBe 0xff00ff00.toInt()
        bitmap.recycle()
    }

    "画像入力の画素を描画する" {
        val work = renderFixture.work
        val input = File(work, "input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { target -> source.copyTo(target) }
        }
        val commands = JSONArray().put(
            JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
        )
        val output = File(work, "image.png")
        val handle = NativeBridge.createCancelHandle()
        val events = NativeRenderEvents()
        val result = NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events)
        io.kotest.assertions.withClue("JNI errors: ${events.errors}") { result shouldBe 0 }
        NativeBridge.releaseCancelHandle(handle) shouldBe 0
        events.warnings shouldBe emptyList()
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        bitmap.getPixel(0, 0) shouldBe 0xffff0000.toInt()
        bitmap.getPixel(1, 0) shouldBe 0xff00ff00.toInt()
        bitmap.getPixel(0, 1) shouldBe 0xff0000ff.toInt()
        bitmap.getPixel(1, 1) shouldBe 0xffffff00.toInt()
        bitmap.recycle()
    }

    "３形式の Exif ８方向を描画とサムネイルに適用する" {
        val work = renderFixture.work
        val layouts = listOf(
            listOf("abc", "def"),
            listOf("cba", "fed"),
            listOf("fed", "cba"),
            listOf("def", "abc"),
            listOf("ad", "be", "cf"),
            listOf("da", "eb", "fc"),
            listOf("fc", "eb", "da"),
            listOf("cf", "be", "ad"),
        )
        val rgb = arrayOf(
            intArrayOf(220, 20, 20),
            intArrayOf(20, 220, 20),
            intArrayOf(20, 20, 220),
            intArrayOf(220, 220, 20),
            intArrayOf(220, 20, 220),
            intArrayOf(20, 220, 220)
        )
        val jpeg = arrayOf(
            intArrayOf(220, 20, 20),
            intArrayOf(19, 220, 20),
            intArrayOf(21, 20, 220),
            intArrayOf(219, 220, 20),
            intArrayOf(221, 20, 220),
            intArrayOf(20, 220, 220)
        )
        val lossyWebp = arrayOf(
            intArrayOf(125, 71, 25),
            intArrayOf(152, 132, 127),
            intArrayOf(0, 51, 125),
            intArrayOf(240, 186, 140),
            intArrayOf(118, 98, 94),
            intArrayOf(116, 168, 241)
        )
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        for (variant in listOf(
            "png", "png-adam7", "jpg", "jpg-progressive", "webp", "webp-lossy",
            "png-le", "png-adam7-le", "jpg-le", "jpg-progressive-le", "webp-le", "webp-lossy-le"
        )) for (orientation in 1..8) {
            val littleEndian = variant.endsWith("-le")
            val format = variant.removeSuffix("-le")
            val layout = layouts[orientation - 1]
            val width = layout[0].length
            val height = layout.size
            val extension = when { format.startsWith(
                "webp"
            ) -> "webp"
                format.startsWith("jpg") -> "jpg"
                else -> "png" }
            val suffix = if (littleEndian) "-le" else ""
            val input = File(work, "$format-$orientation$suffix.$extension")
            assets.open(
                "orientation_cases/${input.name}"
            ).use { source -> input.outputStream().use { source.copyTo(it) } }
            fun checkPixels(output: File) {
                val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
                try {
                    bitmap.width shouldBe width
                    bitmap.height shouldBe height
                    for (y in layout.indices) for (x in layout[y].indices) {
                        val expected = (
                            when { format.startsWith(
                                "jpg"
                            ) -> jpeg
                                format == "webp-lossy" -> lossyWebp
                                else -> rgb }
                            )[layout[y][x] - 'a']
                        val actual = bitmap.getPixel(x, y)
                        for ((channel, shift) in listOf(16, 8, 0).withIndex()) {
                            val value = (actual ushr shift) and 255
                            val tolerance = if (format.startsWith("jpg") || format == "webp-lossy") 3 else 0
                            check(kotlin.math.abs(value - expected[channel]) <= tolerance) {
                                "$format orientation=$orientation x=$x y=$y channel=$channel " +
                                    "expected=${expected[channel]} actual=$value"
                            }
                        }
                        (actual ushr 24) shouldBe 255
                    }
                } finally { bitmap.recycle() }
            }
            val rendered = File(work, "render-$variant-$orientation.png")
            val commands = JSONArray().put(
                JSONObject().put("type", "image").put("filePath", input.absolutePath)
                    .put("left", 0).put("top", 0).put("right", width).put("bottom", height)
            )
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(
                    renderFixture.request(rendered, commands).absolutePath,
                    handle,
                    NativeRenderEvents(),
                ) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            checkPixels(rendered)
            val thumbnail = File(work, "thumbnail-$variant-$orientation.webp")
            val spec = File(work, "thumbnail-$variant-$orientation.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", thumbnail.absolutePath)
                        .put("maxWidth", 8).put("maxHeight", 8).toString()
                )
            }
            var dimensions: List<Long>? = null
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) {
                    dimensions = listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight)
                }
            }
            val thumbHandle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.thumbnail(spec.absolutePath, thumbHandle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(thumbHandle) shouldBe 0 }
            dimensions shouldBe listOf(width.toLong(), height.toLong(), width.toLong(), height.toLong())
            checkPixels(thumbnail)
        }
    }

    "Adam7 PNG を JNI 経由で描画する" {
        val work = renderFixture.work
        val input = File(work, "adam7.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("adam7-rgba.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "adam7-out.png")
        val commands = JSONArray().put(
            JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 13).put("bottom", 9)
        )
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.render(
                renderFixture.request(output, commands).absolutePath,
                handle,
                NativeRenderEvents(),
            ) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        val image = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try {
            image.width shouldBe 13
            image.height shouldBe 9
            val color = image.getPixel(5, 4)
            kotlin.math.abs(android.graphics.Color.red(color) - 95).let { (it <= 2) shouldBe true }
            kotlin.math.abs(android.graphics.Color.green(color) - 108).let { (it <= 2) shouldBe true }
            kotlin.math.abs(android.graphics.Color.blue(color) - 83).let { (it <= 2) shouldBe true }
            android.graphics.Color.alpha(color) shouldBe 133
        } finally { image.recycle() }
    }

    "JNI で文字を描画する" {
        val work = renderFixture.work
        val font = File(work, "font.ttf")
        InstrumentationRegistry.getInstrumentation().context.assets.open("NotoMono-Regular.ttf").use { input ->
            font.outputStream().use { input.copyTo(it) }
        }
        val output = File(work, "text.png")
        val commands = JSONArray().put(
            JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
                .put("right", 80).put("bottom", 50).put("color", "#00000000")
        )
            .put(
                JSONObject().put(
                    "type",
                    "text"
                ).put("text", "Hé").put("left", 10).put("top", 10).put("right", 70).put("bottom", 45)
                    .put(
                        "alignment",
                        "center"
                    ).put("color", "#FFFF0000").put("fontSize", 24).put("fontPath", font.absolutePath)
            )
        val handle = NativeBridge.createCancelHandle()
        val events = NativeRenderEvents()
        try {
            NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        events.errors shouldBe emptyList()
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try {
            bitmap.width shouldBe 80
            bitmap.height shouldBe 50
            val xs = (0 until bitmap.width).filter { x ->
                (0 until bitmap.height).any { y ->
                    android.graphics.Color.alpha(bitmap.getPixel(x, y)) > 0
                }
            }
            xs.isNotEmpty() shouldBe true
            (kotlin.math.abs(xs.first() + xs.last() + 1 - 80) <= 1) shouldBe true
        } finally { bitmap.recycle() }
    }

    "JNI で文字境界を取得する" {
        val work = renderFixture.work
        val font = File(work, "bounds-font.ttf")
        InstrumentationRegistry.getInstrumentation().context.assets.open("NotoMono-Regular.ttf").use { input ->
            font.outputStream().use { input.copyTo(it) }
        }
        val request = File(work, "bounds.json").apply {
            writeText(JSONObject().put("font", font.absolutePath).put("fontSize", 24).put("text", "Hé").toString())
        }
        var starts: List<Int>? = null
        var ends: List<Long>? = null
        var result: List<Long>? = null
        val errors = mutableListOf<String>()
        val events = object : NativeBridge.TextBoundsEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { errors.add(message) }
            override fun onTextBoundsResult(
                left: Long,
                top: Long,
                right: Long,
                bottom: Long,
                lineHeight: Long,
                lastBaseLine: Long,
                lineStarts: IntArray,
                lineEnds: LongArray
            ) {
                result = listOf(left, top, right, bottom, lineHeight, lastBaseLine)
                starts = lineStarts.toList()
                ends = lineEnds.toList()
            }
        }
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.textBounds(request.absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        val bounds = requireNotNull(result)
        bounds.take(4) shouldBe listOf(0L, -19L, 26L, 0L)
        (bounds[4] > 0) shouldBe true
        bounds[5] shouldBe 0L
        starts shouldBe listOf(0)
        ends shouldBe listOf(26L)
        errors shouldBe emptyList()
        result = null
        request.writeText(
            JSONObject().put(
                "font",
                font.absolutePath
            ).put("fontSize", 24).put("text", "HéH").put("maxWidth", 0).toString()
        )
        val wrapped = NativeBridge.createCancelHandle()
        try {
            NativeBridge.textBounds(request.absolutePath, wrapped, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(wrapped) shouldBe 0 }
        val wrappedBounds = requireNotNull(result)
        wrappedBounds[0] shouldBe 0L
        wrappedBounds[1] shouldBe -17L
        (wrappedBounds[4] > 0) shouldBe true
        wrappedBounds[5] shouldBe wrappedBounds[4] * 2
        wrappedBounds[3] shouldBe wrappedBounds[5]
        starts shouldBe listOf(0, 0, 0)
        ends?.size shouldBe 3
        result = null
        val cancelled = NativeBridge.createCancelHandle()
        try {
            NativeBridge.cancelHandle(cancelled) shouldBe 0
            NativeBridge.textBounds(request.absolutePath, cancelled, events) shouldBe 4
            result shouldBe null
        } finally { NativeBridge.releaseCancelHandle(cancelled) shouldBe 0 }
    }

    "複数画像を指定位置に配置し間隔を透明にする" {
        val work = renderFixture.work
        val input = File(work, "input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { target -> source.copyTo(target) }
        }
        fun image(left: Int) = JSONObject().put("type", "image").put("filePath", input.absolutePath)
            .put("left", left).put("top", 0).put("right", left + 2).put("bottom", 2)
        val output = File(work, "multiple.png")
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.render(
                renderFixture.request(output, JSONArray().put(image(0)).put(image(4))).absolutePath, handle,
                NativeRenderEvents()
            ) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try {
            bitmap.width shouldBe 6
            bitmap.height shouldBe 2
            for (left in listOf(0, 4)) {
                bitmap.getPixel(left, 0) shouldBe 0xffff0000.toInt()
                bitmap.getPixel(left + 1, 0) shouldBe 0xff00ff00.toInt()
                bitmap.getPixel(left, 1) shouldBe 0xff0000ff.toInt()
                bitmap.getPixel(left + 1, 1) shouldBe 0xffffff00.toInt()
            }
            for (x in 2..3) for (y in 0..1) bitmap.getPixel(x, y) shouldBe 0
        } finally { bitmap.recycle() }
    }

    "JPEG と WebP の形式と品質を JNI 経由で指定する" {
        val work = renderFixture.work
        for (format in listOf("jpeg", "webp")) {
            val output = File(work, "image.$format")
            val outputSpec = JSONObject().put("filePath", output.absolutePath).put("format", format).put("quality", 100)
            val spec = JSONObject().put("version", 1).put("output", outputSpec)
                .put("workDir", work.absolutePath).put("drawCommands", renderFixture.fill())
            val request = File(work, "$format.json").apply { writeText(spec.toString()) }
            val handle = NativeBridge.createCancelHandle()
            val events = NativeRenderEvents()
            try {
                NativeBridge.render(request.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            events.errors shouldBe emptyList()
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                bitmap.width shouldBe 3
                bitmap.height shouldBe 2
                val color = bitmap.getPixel(1, 1)
                (android.graphics.Color.green(color) >= 250) shouldBe true
                (android.graphics.Color.red(color) <= 5) shouldBe true
                (android.graphics.Color.blue(color) <= 5) shouldBe true
            } finally { bitmap.recycle() }
        }
    }
})
