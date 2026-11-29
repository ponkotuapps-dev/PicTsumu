package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.runner.junit4.FreeSpec
import io.kotest.matchers.shouldBe
import org.json.JSONArray
import org.json.JSONObject
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Deflater

/** Device tests use the target application's private storage and actual JNI library. */
class NativeRenderTest : FreeSpec() {
    private class Events(val progress: (Long, Long) -> Unit = { _, _ -> }) : NativeBridge.Events {
        val logs = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()
        override fun onProgress(row: Long, total: Long) = progress(row, total)
        override fun onWarning(message: String) { warnings.add(message) }
        override fun onLog(message: String) { logs.add(message) }
        override fun onError(message: String) { errors.add(message) }
    }

    private data class Quadruple(val name: String, val width: Int, val height: Int, val warning: Boolean)
    private lateinit var work: File

    private fun request(output: File, commands: JSONArray): File {
        val spec = JSONObject().put("version", 1)
            .put("output", JSONObject().put("filePath", output.absolutePath).put("format", "png"))
            .put("workDir", work.absolutePath)
            .put("drawCommands", commands)
        return File(work, "request-${System.nanoTime()}.json").apply { writeText(spec.toString(), Charsets.UTF_8) }
    }

    private fun fill(): JSONArray = JSONArray().put(JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
        .put("right", 3).put("bottom", 2).put("color", "#FF00FF00"))

    private fun exifOrientations() {
        val layouts = listOf(
            listOf("abc", "def"), listOf("cba", "fed"), listOf("fed", "cba"), listOf("def", "abc"),
            listOf("ad", "be", "cf"), listOf("da", "eb", "fc"), listOf("fc", "eb", "da"), listOf("cf", "be", "ad"),
        )
        val rgb = arrayOf(intArrayOf(220, 20, 20), intArrayOf(20, 220, 20), intArrayOf(20, 20, 220),
            intArrayOf(220, 220, 20), intArrayOf(220, 20, 220), intArrayOf(20, 220, 220))
        val jpeg = arrayOf(intArrayOf(220, 20, 20), intArrayOf(19, 220, 20), intArrayOf(21, 20, 220),
            intArrayOf(219, 220, 20), intArrayOf(221, 20, 220), intArrayOf(20, 220, 220))
        val lossyWebp = arrayOf(intArrayOf(125, 71, 25), intArrayOf(152, 132, 127), intArrayOf(0, 51, 125),
            intArrayOf(240, 186, 140), intArrayOf(118, 98, 94), intArrayOf(116, 168, 241))
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        for (variant in listOf("png", "png-adam7", "jpg", "jpg-progressive", "webp", "webp-lossy",
            "png-le", "png-adam7-le", "jpg-le", "jpg-progressive-le", "webp-le", "webp-lossy-le")) for (orientation in 1..8) {
            val littleEndian = variant.endsWith("-le")
            val format = variant.removeSuffix("-le")
            val layout = layouts[orientation - 1]
            val width = layout[0].length
            val height = layout.size
            val extension = when { format.startsWith("webp") -> "webp"; format.startsWith("jpg") -> "jpg"; else -> "png" }
            val suffix = if (littleEndian) "-le" else ""
            val input = File(work, "$format-$orientation$suffix.$extension")
            assets.open("orientation_cases/${input.name}").use { source -> input.outputStream().use { source.copyTo(it) } }
            fun checkPixels(output: File) {
                val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
                try {
                    bitmap.width shouldBe width
                    bitmap.height shouldBe height
                    for (y in layout.indices) for (x in layout[y].indices) {
                        val expected = (when { format.startsWith("jpg") -> jpeg; format == "webp-lossy" -> lossyWebp; else -> rgb })[layout[y][x] - 'a']
                        val actual = bitmap.getPixel(x, y)
                        for ((channel, shift) in listOf(16, 8, 0).withIndex()) {
                            val value = (actual ushr shift) and 255
                            val tolerance = if (format.startsWith("jpg") || format == "webp-lossy") 3 else 0
                            check(kotlin.math.abs(value - expected[channel]) <= tolerance) {
                                "$format orientation=$orientation x=$x y=$y channel=$channel expected=${expected[channel]} actual=$value"
                            }
                        }
                        (actual ushr 24) shouldBe 255
                    }
                } finally { bitmap.recycle() }
            }
            val rendered = File(work, "render-$variant-$orientation.png")
            val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", width).put("bottom", height))
            val handle = NativeBridge.createCancelHandle()
            try { NativeBridge.render(request(rendered, commands).absolutePath, handle, Events()) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            checkPixels(rendered)
            val thumbnail = File(work, "thumbnail-$variant-$orientation.webp")
            val spec = File(work, "thumbnail-$variant-$orientation.json").apply {
                writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", thumbnail.absolutePath)
                    .put("maxWidth", 8).put("maxHeight", 8).toString())
            }
            var dimensions: List<Long>? = null
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                    dimensions = listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight)
                }
            }
            val thumbHandle = NativeBridge.createCancelHandle()
            try { NativeBridge.thumbnail(spec.absolutePath, thumbHandle, events) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(thumbHandle) shouldBe 0 }
            dimensions shouldBe listOf(width.toLong(), height.toLong(), width.toLong(), height.toLong())
            checkPixels(thumbnail)
        }
    }

    private fun adam7Image() {
        val input = File(work, "adam7.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("adam7-rgba.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "adam7-out.png")
        val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
            .put("left", 0).put("top", 0).put("right", 13).put("bottom", 9))
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.render(request(output, commands).absolutePath, handle, Events()) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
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

    private fun json5Requests() {
        val input = File(work, "input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "output.png")
        val render = File(work, "render.json5").apply { writeText("""
            { // unquoted keys, single-quoted strings, hex and trailing commas
              version: 1, output: {filePath: ${JSONObject.quote(output.absolutePath)}, format: 'png',},
              workDir: ${JSONObject.quote(work.absolutePath)},
              drawCommands: [{type: 'rectFill', left: 0, top: 0, right: 0x2, bottom: 2, color: '#FF00FF00',},],
            }
        """.trimIndent()) }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.render(render.absolutePath, handle, Events()) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        val image = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try { image.width shouldBe 2; image.height shouldBe 2 }
        finally { image.recycle() }
        val thumbnail = File(work, "input.thum")
        val request = File(work, "thumbnail.json5").apply { writeText("""
            {inFile: ${JSONObject.quote(input.absolutePath)}, outFile: ${JSONObject.quote(thumbnail.absolutePath)},
             maxWidth: 0x1, maxHeight: 1,}
        """.trimIndent()) }
        var dimensions: List<Long>? = null
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                dimensions = listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight)
            }
        }
        val thumbnailHandle = NativeBridge.createCancelHandle()
        try { NativeBridge.thumbnail(request.absolutePath, thumbnailHandle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(thumbnailHandle) shouldBe 0 }
        dimensions shouldBe listOf(2L, 2L, 1L, 1L)
        thumbnail.exists() shouldBe true
    }

    private fun textBounds() {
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
            override fun onTextBoundsResult(left: Long, top: Long, right: Long, bottom: Long, lineHeight: Long, lastBaseLine: Long, lineStarts: IntArray, lineEnds: LongArray) { result = listOf(left, top, right, bottom, lineHeight, lastBaseLine); starts = lineStarts.toList(); ends = lineEnds.toList() }
        }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.textBounds(request.absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        val bounds = requireNotNull(result)
        bounds.take(4) shouldBe listOf(0L, -19L, 26L, 0L)
        (bounds[4] > 0) shouldBe true
        bounds[5] shouldBe 0L
        starts shouldBe listOf(0)
        ends shouldBe listOf(26L)
        errors shouldBe emptyList()
        result = null
        request.writeText(JSONObject().put("font", font.absolutePath).put("fontSize", 24).put("text", "HéH").put("maxWidth", 0).toString())
        val wrapped = NativeBridge.createCancelHandle()
        try { NativeBridge.textBounds(request.absolutePath, wrapped, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(wrapped) shouldBe 0 }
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

    private fun textRendering() {
        val font = File(work, "font.ttf")
        InstrumentationRegistry.getInstrumentation().context.assets.open("NotoMono-Regular.ttf").use { input ->
            font.outputStream().use { input.copyTo(it) }
        }
        val output = File(work, "text.png")
        val commands = JSONArray().put(JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
            .put("right", 80).put("bottom", 50).put("color", "#00000000"))
            .put(JSONObject().put("type", "text").put("text", "Hé").put("left", 10).put("top", 10).put("right", 70).put("bottom", 45)
                .put("alignment", "center").put("color", "#FFFF0000").put("fontSize", 24).put("fontPath", font.absolutePath))
        val handle = NativeBridge.createCancelHandle()
        val events = Events()
        try { NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        events.errors shouldBe emptyList()
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try {
            bitmap.width shouldBe 80
            bitmap.height shouldBe 50
            val xs = (0 until bitmap.width).filter { x -> (0 until bitmap.height).any { y -> android.graphics.Color.alpha(bitmap.getPixel(x, y)) > 0 } }
            xs.isNotEmpty() shouldBe true
            (kotlin.math.abs(xs.first() + xs.last() + 1 - 80) <= 1) shouldBe true
        } finally { bitmap.recycle() }
    }

    private fun outputFormats() {
        for (format in listOf("jpeg", "webp")) {
            val output = File(work, "image.$format")
            val outputSpec = JSONObject().put("filePath", output.absolutePath).put("format", format).put("quality", 100)
            val spec = JSONObject().put("version", 1).put("output", outputSpec)
                .put("workDir", work.absolutePath).put("drawCommands", fill())
            val request = File(work, "$format.json").apply { writeText(spec.toString()) }
            val handle = NativeBridge.createCancelHandle()
            val events = Events()
            try { NativeBridge.render(request.absolutePath, handle, events) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            events.errors shouldBe emptyList()
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                bitmap.width shouldBe 3; bitmap.height shouldBe 2
                val color = bitmap.getPixel(1, 1)
                (android.graphics.Color.green(color) >= 250) shouldBe true
                (android.graphics.Color.red(color) <= 5) shouldBe true
                (android.graphics.Color.blue(color) <= 5) shouldBe true
            } finally { bitmap.recycle() }
        }
    }

    private fun thumbnail() {
        val input = File(work, "thumbnail-input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "thumbnail.thum")
        val request = File(work, "thumbnail.json").apply {
            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                .put("maxWidth", 1).put("maxHeight", 1)
                .toString())
        }
        var starts: List<Int>? = null
        var ends: List<Long>? = null
        var result: List<Long>? = null
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                result = listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight)
            }
        }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        result shouldBe listOf(2L, 2L, 1L, 1L)
        output.inputStream().use { input ->
            val header = ByteArray(12)
            input.read(header) shouldBe 12
            String(header, 0, 4, Charsets.US_ASCII) shouldBe "RIFF"
            String(header, 8, 4, Charsets.US_ASCII) shouldBe "WEBP"
        }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try { bitmap.width shouldBe 1; bitmap.height shouldBe 1; bitmap.getPixel(0, 0) shouldBe 0xff808040.toInt() }
        finally { bitmap.recycle() }
        output.delete() shouldBe true
        result = null
        val cancelled = NativeBridge.createCancelHandle()
        try {
            NativeBridge.cancelHandle(cancelled) shouldBe 0
            NativeBridge.thumbnail(request.absolutePath, cancelled, events) shouldBe 4
            result shouldBe null; output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(cancelled) shouldBe 0 }
        val callbackFailure = NativeBridge.createCancelHandle()
        val failingEvents = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) { throw IllegalStateException("thumbnail callback") }
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) = Unit
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
        }
        try {
            shouldThrow<IllegalStateException> { NativeBridge.thumbnail(request.absolutePath, callbackFailure, failingEvents) }.message shouldBe "thumbnail callback"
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
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) { unexpectedResult = true }
        }
        val invalidHandle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(request.absolutePath, invalidHandle, invalidEvents) shouldBe 1
            (failure?.contains("bounds") == true) shouldBe true
            unexpectedResult shouldBe false
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(invalidHandle) shouldBe 0 }
    }

    private fun thumbnailColorWarning() {
        val input = File(work, "gamma.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input-gamma.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "gamma.thum")
        val request = File(work, "gamma.json").apply {
            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                .put("maxWidth", 2).put("maxHeight", 2).toString())
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings shouldBe listOf("PNG has an unsupported color profile; RGB values are unchanged")
        output.exists() shouldBe true
        output.delete() shouldBe true
        val failing = object : NativeBridge.ThumbnailEvents by events {
            override fun onWarning(message: String) { throw IllegalStateException("warning callback") }
        }
        val second = NativeBridge.createCancelHandle()
        try {
            shouldThrow<IllegalStateException> { NativeBridge.thumbnail(request.absolutePath, second, failing) }.message shouldBe "warning callback"
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(second) shouldBe 0 }
    }

    private fun thumbnailExtendedXmpAfterScan() {
        val original = InstrumentationRegistry.getInstrumentation().context.assets.open("tile-icc.jpg").use { it.readBytes() }
        val namespace = "http://ns.adobe.com/hdr-gain-map/1.0/".toByteArray(Charsets.US_ASCII)
        fun segment(offset: Int, bytes: ByteArray): ByteArray {
            val packet = java.io.ByteArrayOutputStream()
            java.io.DataOutputStream(packet).use { out ->
                out.write("http://ns.adobe.com/xmp/extension/\u0000".toByteArray(Charsets.US_ASCII))
                out.write("0123456789ABCDEF0123456789ABCDEF".toByteArray(Charsets.US_ASCII))
                out.writeInt(namespace.size)
                out.writeInt(offset)
                out.write(bytes)
            }
            val result = java.io.ByteArrayOutputStream()
            java.io.DataOutputStream(result).use { out ->
                out.writeByte(0xff); out.writeByte(0xe1); out.writeShort(packet.size() + 2); out.write(packet.toByteArray())
            }
            return result.toByteArray()
        }
        val input = File(work, "extended-after-scan.jpg")
        input.writeBytes(original.copyOfRange(0, original.size - 2) + segment(12, namespace.copyOfRange(12, namespace.size)) +
            segment(0, namespace.copyOfRange(0, 12)) + byteArrayOf(0xff.toByte(), 0xd9.toByte()))
        val output = File(work, "extended.webp")
        val request = File(work, "extended.json").apply {
            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                .put("maxWidth", 2).put("maxHeight", 2).toString())
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings.contains("JPEG may contain an HDR gain map; HDR is not reproduced") shouldBe true
    }

    private fun pngXmpWarnings() {
        val original = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        fun intBytes(value: Int) = ByteBuffer.allocate(4).putInt(value).array()
        fun checkXmp(payload: ByteArray, after: Boolean, badCrc: Boolean, expectedWarnings: List<String>,
                     source: ByteArray = original, includeGain: Boolean = false,
                     expectedPixels: List<Int> = listOf(0xffff0000.toInt(), 0xff00ff00.toInt(), 0xff0000ff.toInt(), 0xffffff00.toInt())) {
            val contents = "iTXt".toByteArray() + payload
            val crc = CRC32().apply { update(contents) }.value.toInt() xor if (badCrc) 1 else 0
            val chunk = intBytes(payload.size) + contents + intBytes(crc)
            val marker = (if (after) "IEND" else "IDAT").toByteArray()
            val position = (4..source.size - 4).first { source.copyOfRange(it, it + 4).contentEquals(marker) } - 4
            val gainType = "gmAP".toByteArray()
            val gainChunk = if (includeGain) intBytes(0) + gainType + intBytes(CRC32().apply { update(gainType) }.value.toInt()) else byteArrayOf()
            val input = File(work, "xmp.png").apply { writeBytes(source.copyOfRange(0, position) + gainChunk + chunk + source.copyOfRange(position, source.size)) }
            for (thumbnail in listOf(false, true)) {
                val output = File(work, "xmp-output.png")
                val warnings = mutableListOf<String>()
                val handle = NativeBridge.createCancelHandle()
                try {
                    if (thumbnail) {
                        val spec = File(work, "xmp.json").apply { writeText(JSONObject().put("inFile", input.absolutePath)
                            .put("outFile", output.absolutePath).put("maxWidth", 2).put("maxHeight", 2).toString()) }
                        val events = object : NativeBridge.ThumbnailEvents {
                            override fun onProgress(row: Long, total: Long) = Unit
                            override fun onWarning(message: String) { warnings.add(message) }
                            override fun onLog(message: String) = Unit
                            override fun onError(message: String) { error(message) }
                            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
                        }
                        NativeBridge.thumbnail(spec.absolutePath, handle, events) shouldBe 0
                    } else {
                        val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                            .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
                        val events = Events()
                        NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 0
                        warnings.addAll(events.warnings)
                    }
                } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                warnings shouldBe expectedWarnings
                val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
                try {
                    bitmap.width shouldBe 2
                    bitmap.height shouldBe 2
                    listOf(bitmap.getPixel(0, 0), bitmap.getPixel(1, 0), bitmap.getPixel(0, 1), bitmap.getPixel(1, 1)) shouldBe expectedPixels
                } finally { bitmap.recycle() }
                output.delete() shouldBe true
            }
        }
        fun compress(text: ByteArray): ByteArray {
            val deflater = Deflater()
            try {
                deflater.setInput(text)
                deflater.finish()
                val buffer = ByteArray(8192)
                val count = deflater.deflate(buffer)
                check(deflater.finished())
                return buffer.copyOf(count)
            } finally { deflater.end() }
        }
        fun payload(text: ByteArray, compressed: Boolean) = "XML:com.adobe.xmp".toByteArray() +
            byteArrayOf(0, if (compressed) 1 else 0, 0, 0, 0) + text
        val hdr = "PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged"
        val unknown = "PNG XMP cannot be fully inspected; HDR may not be reproduced"
        for (compressed in listOf(false, true)) for (after in listOf(false, true)) for (gain in listOf(false, true)) {
            val text = (if (gain) "http://ns.adobe.com/hdr-gain-map/1.0/" else "ordinary metadata").toByteArray()
            checkXmp(payload(if (compressed) compress(text) else text, compressed), after, false, if (gain) listOf(hdr) else emptyList())
        }
        checkXmp(payload("invalid".toByteArray(), false), false, true, listOf(unknown))
        checkXmp(payload("invalid".toByteArray(), true), false, false, listOf(unknown))
        checkXmp(payload(compress(ByteArray(4 * 1024 * 1024 + 1) { 'x'.code.toByte() }), true), false, false, listOf(unknown))
        val icc = InstrumentationRegistry.getInstrumentation().context.assets.open("icc-nonsrgb.png").use { it.readBytes() }
        checkXmp(payload("invalid".toByteArray(), true), false, false,
            listOf("PNG has an unsupported color profile; RGB values are unchanged", hdr, unknown), icc, true,
            listOf(0xfff50000.toInt(), 0xff00f500.toInt(), 0xff0000f5.toInt(), 0xffb4b4b4.toInt()))
        val gamma = InstrumentationRegistry.getInstrumentation().context.assets.open("input-gamma.png").use { it.readBytes() }
        checkXmp(payload("ordinary metadata".toByteArray(), false), false, false,
            listOf("PNG has an unsupported color profile; RGB values are unchanged", hdr), gamma, true)
    }

    private fun webpXmpWarning() {
        for (identifier in listOf("http://ns.adobe.com/hdr-gain-map/1.0/", "urn:com:apple:photo:2020:aux:hdrgainmap", "http://ns.apple.com/HDRGainMap/1.0/")) {
            val original = InstrumentationRegistry.getInstrumentation().context.assets.open("tile-icc.webp").use { it.readBytes() }
            original[20] = (original[20].toInt() or 4).toByte()
            val xmp = ByteArray(16 * 1024 - 8) { 32 } + identifier.toByteArray()
            fun little(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())
            val bytes = original + "XMP ".toByteArray() + little(xmp.size) + xmp + ByteArray(xmp.size % 2)
            little(bytes.size - 8).copyInto(bytes, 4)
            val input = File(work, "hdr-xmp.webp").apply { writeBytes(bytes) }
            val output = File(work, "hdr-xmp.thum")
            val request = File(work, "hdr-xmp.json").apply {
                writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString())
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings.contains("Embedded ICC profile is unsupported or cannot be verified; RGB values are unchanged") shouldBe false
            warnings.contains("WebP XMP may describe an HDR gain map; HDR is not reproduced") shouldBe true
            output.exists() shouldBe true
            output.delete() shouldBe true
        }
    }

    private fun realColorProfiles(directory: String = "real-icc") {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val fixtures = JSONArray(assets.open("$directory/manifest.json").bufferedReader().use { it.readText() })
        for (index in 0 until fixtures.length()) {
            val fixture = fixtures.getJSONObject(index)
            val name = fixture.getString("file")
            val input = File(work, name)
            assets.open("$directory/$name").use { source -> input.outputStream().use { source.copyTo(it) } }
            val expected = fixture.getJSONArray("pixels")
            for (thumbnail in listOf(false, true)) {
                val output = File(work, "output-${if (thumbnail) "thumb.webp" else "render.png"}")
                val warnings = mutableListOf<String>()
                val handle = NativeBridge.createCancelHandle()
                try {
                    if (thumbnail) {
                        var resultReceived = false
                        val spec = File(work, "thumb.json").apply {
                            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                                .put("maxWidth", 2).put("maxHeight", 2).toString())
                        }
                        val events = object : NativeBridge.ThumbnailEvents {
                            override fun onProgress(row: Long, total: Long) = Unit
                            override fun onWarning(message: String) { warnings.add(message) }
                            override fun onLog(message: String) = Unit
                            override fun onError(message: String) { error(message) }
                            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                                resultReceived = true
                                listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight) shouldBe listOf(2L, 2L, 2L, 2L)
                            }
                        }
                        NativeBridge.thumbnail(spec.absolutePath, handle, events) shouldBe 0
                        resultReceived shouldBe true
                    } else {
                        val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                            .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
                        val events = Events()
                        NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 0
                        warnings.addAll(events.warnings)
                    }
                } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                warnings.isNotEmpty() shouldBe fixture.getBoolean("warning")
                if (fixture.has("warningText")) warnings shouldBe listOf(fixture.getString("warningText"))
                val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
                try {
                    bitmap.width shouldBe 2
                    bitmap.height shouldBe 2
                    for (pixel in 0 until 4) {
                        val actual = bitmap.getPixel(pixel % 2, pixel / 2)
                        for ((component, shift) in listOf(16, 8, 0).withIndex()) {
                            val value = (actual ushr shift) and 255
                            val reference = expected.getJSONArray(pixel).getInt(component)
                            check(kotlin.math.abs(value - reference) <= 2) {
                                "$name thumbnail=$thumbnail pixel=$pixel component=$component expected=$reference actual=$value"
                            }
                        }
                    }
                } finally { bitmap.recycle() }
                output.delete() shouldBe true
            }
        }
    }

    private fun externalRealHdr(png: Boolean = false) {
        val fixtures = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "real-hdr")
        val cases = if (png) listOf(Quadruple("skia", 128, 128, true)) else listOf(
            Quadruple("ultrahdr", 600, 600, true), Quadruple("apple", 525, 361, false),
        )
        for ((name, expectedWidth, expectedHeight, expectWarning) in cases) {
            val input = File(fixtures, "$name.${if (png) "png" else "jpg"}")
            val expected = File(fixtures, "$name.rgb").readBytes()
            expected.size shouldBe expectedWidth * expectedHeight * 3
            for (thumbnail in listOf(false, true)) {
                val output = File(work, if (thumbnail) "$name.webp" else "$name.png")
                val warnings = mutableListOf<String>()
                val handle = NativeBridge.createCancelHandle()
                try {
                    if (thumbnail) {
                        var resultReceived = false
                        val spec = File(work, "$name.json").apply {
                            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                                .put("maxWidth", 32).put("maxHeight", 32).toString())
                        }
                        val events = object : NativeBridge.ThumbnailEvents {
                            override fun onProgress(row: Long, total: Long) = Unit
                            override fun onWarning(message: String) { warnings.add(message) }
                            override fun onLog(message: String) = Unit
                            override fun onError(message: String) { error(message) }
                            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                                resultReceived = true
                                sourceWidth shouldBe expectedWidth.toLong()
                                sourceHeight shouldBe expectedHeight.toLong()
                                check(thumbnailWidth in 1L..32L && thumbnailHeight in 1L..32L)
                            }
                        }
                        NativeBridge.thumbnail(spec.absolutePath, handle, events) shouldBe 0
                        resultReceived shouldBe true
                    } else {
                        val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                            .put("left", 0).put("top", 0).put("right", expectedWidth).put("bottom", expectedHeight))
                        val events = Events()
                        NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 0
                        warnings.addAll(events.warnings)
                        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
                        try {
                            bitmap.width shouldBe expectedWidth
                            bitmap.height shouldBe expectedHeight
                            val shifts = intArrayOf(16, 8, 0)
                            for (y in 0 until expectedHeight) for (x in 0 until expectedWidth) {
                                val pixel = bitmap.getPixel(x, y)
                                val offset = (y * expectedWidth + x) * 3
                                for ((component, shift) in shifts.withIndex()) {
                                    val actual = (pixel ushr shift) and 255
                                    val reference = expected[offset + component].toInt() and 255
                                    check(kotlin.math.abs(actual - reference) <= 2) { "$name x=$x y=$y component=$component" }
                                }
                            }
                        } finally { bitmap.recycle() }
                    }
                } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                warnings.any { it.contains("HDR gain map") || it.contains("HDR-related metadata") } shouldBe expectWarning
                output.delete() shouldBe true
            }
        }
    }

    private fun colorProfilePolicy() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val fixtures = listOf(
            "icc-absent.png" to false, "icc-absent.jpg" to false, "icc-absent.webp" to false,
            "icc-v4.png" to false, "icc-v4.jpg" to false, "icc-v4.webp" to false,
            "icc-v4-display.png" to false, "icc-v4-display.jpg" to false, "icc-v4-display.webp" to false,
            "icc-v4-appearance.png" to false, "icc-v4-appearance.jpg" to false, "icc-v4-appearance.webp" to false,
            "icc-generated-lut.png" to false,
            "icc-overlap-short.jpg" to false, "icc-overlap-same.jpg" to false,
            "icc-overlap-distinct.jpg" to true,
            "icc-srgb.png" to false, "tile-icc.jpg" to false, "tile-icc.webp" to false,
            "icc-nonsrgb.png" to true, "icc-nonsrgb.jpg" to true, "icc-nonsrgb.webp" to true,
            "icc-cicp-pq.png" to true, "icc-cicp-pq.jpg" to true, "icc-cicp-pq.webp" to true,
        )
        for ((name, expectWarning) in fixtures) {
            val input = File(work, name)
            assets.open(name).use { source -> input.outputStream().use { source.copyTo(it) } }
            val renderOutput = File(work, "$name-render.png")
            val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
            val renderEvents = Events()
            val renderHandle = NativeBridge.createCancelHandle()
            try { NativeBridge.render(request(renderOutput, commands).absolutePath, renderHandle, renderEvents) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(renderHandle) shouldBe 0 }
            renderEvents.errors shouldBe emptyList()
            renderEvents.warnings.isNotEmpty() shouldBe expectWarning
            if (name.startsWith("icc-") && !name.startsWith("icc-cicp-") &&
                !(name.startsWith("icc-v4-appearance.") && !name.endsWith(".png"))) {
                val bitmap = requireNotNull(BitmapFactory.decodeFile(renderOutput.absolutePath))
                val expected = intArrayOf(
                    android.graphics.Color.rgb(245, 0, 0), android.graphics.Color.rgb(0, 245, 0),
                    android.graphics.Color.rgb(0, 0, 245), android.graphics.Color.rgb(180, 180, 180),
                )
                val tolerance = if (name.endsWith(".jpg")) 2 else 0
                for (index in expected.indices) {
                    val actual = bitmap.getPixel(index % 2, index / 2)
                    for (shift in listOf(0, 8, 16, 24)) {
                        val a = (actual ushr shift) and 255
                        val b = (expected[index] ushr shift) and 255
                        check(kotlin.math.abs(a - b) <= tolerance) {
                            "$name pixel=$index component=$shift expected=$b actual=$a tolerance=$tolerance"
                        }
                    }
                }
                bitmap.recycle()
            }
            val thumbOutput = File(work, "$name-thumb.webp")
            val thumbRequest = File(work, "$name-thumb.json").apply {
                writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", thumbOutput.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString())
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try { NativeBridge.thumbnail(thumbRequest.absolutePath, handle, events) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings.isNotEmpty() shouldBe expectWarning
            if (name.startsWith("icc-overlap-")) {
                val bitmap = requireNotNull(BitmapFactory.decodeFile(thumbOutput.absolutePath))
                try {
                    bitmap.width shouldBe 2
                    bitmap.height shouldBe 2
                    val expected = intArrayOf(android.graphics.Color.rgb(245, 0, 0), android.graphics.Color.rgb(0, 245, 0),
                        android.graphics.Color.rgb(0, 0, 245), android.graphics.Color.rgb(180, 180, 180))
                    for (index in expected.indices) {
                        val actual = bitmap.getPixel(index % 2, index / 2)
                        for (shift in listOf(0, 8, 16, 24)) {
                            check(kotlin.math.abs(((actual ushr shift) and 255) - ((expected[index] ushr shift) and 255)) <= 2)
                        }
                    }
                } finally { bitmap.recycle() }
            }
        }
    }

    private fun missingExtendedXmpReference() {
        val source = InstrumentationRegistry.getInstrumentation().context.assets.open("icc-absent.jpg").use { it.readBytes() }
        val payload = ("http://ns.adobe.com/xap/1.0/\u0000" +
            "<rdf:Description xmpNote:HasExtendedXMP=\"0123456789ABCDEF0123456789ABCDEF\"/>").toByteArray()
        val length = payload.size + 2
        val input = File(work, "missing-xmp.jpg").apply {
            writeBytes(source.copyOfRange(0, 2) + byteArrayOf(0xff.toByte(), 0xe1.toByte(),
                (length ushr 8).toByte(), length.toByte()) + payload + source.copyOfRange(2, source.size))
        }
        val warning = "JPEG extended XMP cannot be fully inspected; HDR may not be reproduced"
        val output = File(work, "missing-xmp.png")
        val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
            .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
        val renderEvents = Events()
        val renderHandle = NativeBridge.createCancelHandle()
        try { NativeBridge.render(request(output, commands).absolutePath, renderHandle, renderEvents) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(renderHandle) shouldBe 0 }
        renderEvents.warnings.contains(warning) shouldBe true
        output.delete() shouldBe true
        val thumbRequest = File(work, "missing-xmp-thumb.json").apply {
            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                .put("maxWidth", 2).put("maxHeight", 2).toString())
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.thumbnail(thumbRequest.absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings.contains(warning) shouldBe true
    }

    private fun colorLutVariants() {
        val asset = InstrumentationRegistry.getInstrumentation().context.assets.open("icc-v4.jpg")
            .use { it.readBytes() }
        val signature = "ICC_PROFILE\u0000".toByteArray(Charsets.US_ASCII)
        val marker = (0..asset.size - signature.size).first { index ->
            signature.indices.all { asset[index + it] == signature[it] }
        }
        val profile = marker + signature.size + 2
        fun u32(bytes: ByteArray, at: Int): Int = (0..3).fold(0) { value, i ->
            (value shl 8) or (bytes[at + i].toInt() and 255)
        }
        val count = u32(asset, profile + 128)
        val entry = (0 until count).map { profile + 132 + it * 12 }
            .first { String(asset, it, 4, Charsets.US_ASCII) == "A2B0" }
        val lut = profile + u32(asset, entry + 4)
        val clut = lut + u32(asset, lut + 24)
        val center = clut + 20 + ((8 * 17 * 17 + 8 * 17 + 8) * 3) * 2
        for ((name, change, expectedWarning) in listOf(
            Triple("near", 1, false), Triple("different", 0x40, true),
        )) {
            val input = File(work, "lut-$name.jpg")
            val bytes = asset.copyOf().also { it[center] = (it[center].toInt() xor change).toByte() }
            input.writeBytes(bytes)
            val output = File(work, "lut-$name.png")
            val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
            val events = Events()
            val handle = NativeBridge.createCancelHandle()
            try { NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            events.errors shouldBe emptyList()
            events.warnings.isNotEmpty() shouldBe expectedWarning
        }
        // Changing valid descriptive text avoids whole-profile identity and
        // exercises recognition of the color-bearing tags and mluc text.
        val descriptionEntry = (0 until count).map { profile + 132 + it * 12 }
            .first { String(asset, it, 4, Charsets.US_ASCII) == "desc" }
        val description = profile + u32(asset, descriptionEntry + 4)
        val renamed = asset.copyOf().also { it[description + 30] = (it[description + 30].toInt() xor 1).toByte() }
        val input = File(work, "lut-renamed.jpg").apply { writeBytes(renamed) }
        val output = File(work, "lut-renamed.png")
        val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
            .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
        val events = Events()
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        events.errors shouldBe emptyList()
        events.warnings shouldBe emptyList()
    }

    private fun thumbnailIccWarnings() {
        for (name in listOf("tile-icc.jpg", "tile-icc.webp")) {
            val input = File(work, name)
            InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            val output = File(work, "$name.thum")
            val request = File(work, "$name.json").apply {
                writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString())
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings shouldBe emptyList()
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try { bitmap.width shouldBe 2; bitmap.height shouldBe 2 }
            finally { bitmap.recycle() }
        }
    }

    private fun thumbnailExifColorWarnings() {
        for (ext in listOf("png", "jpg", "webp")) {
            val name = "color-exif-le.$ext"
            val input = File(work, name)
            InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            val output = File(work, "$name.thum")
            val request = File(work, "$name.json").apply {
                writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString())
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
            finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings.contains("EXIF color space is not sRGB; RGB values are unchanged") shouldBe true
            if (ext != "png") warnings.contains("Embedded ICC profile is unsupported or cannot be verified; RGB values are unchanged") shouldBe false
            output.exists() shouldBe true
        }
    }

    private fun thumbnailHdrWarning() {
        val input = File(work, "hdr.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input-hdr.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "hdr.thum")
        val request = File(work, "hdr.json").apply {
            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                .put("maxWidth", 2).put("maxHeight", 2).toString())
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings shouldBe listOf("PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged")
        output.exists() shouldBe true
    }

    private fun thumbnailJpegGainMapWarning() {
      for (name in listOf("tile-gainmap-xmp.jpg", "tile-gainmap-iso.jpg")) {
        val input = File(work, name)
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "$name.thum")
        val request = File(work, "$name.json").apply {
            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                .put("maxWidth", 2).put("maxHeight", 2).toString())
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try { NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0 }
        finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings.contains("JPEG may contain an HDR gain map; HDR is not reproduced") shouldBe true
        warnings.contains("Embedded ICC profile is unsupported or cannot be verified; RGB values are unchanged") shouldBe false
        warnings.contains("EXIF color space is not sRGB; RGB values are unchanged") shouldBe true
        output.exists() shouldBe true
      }
    }

    private fun fillAndProgress() {
        val output = File(work, "fill.png")
        val handle = NativeBridge.createCancelHandle()
        (handle > 0) shouldBe true
        val progress = LongArray(2)
        val events = Events { row, total ->
            progress[0] = row; progress[1] = total
        }
        val result = NativeBridge.render(request(output, fill()).absolutePath, handle, events)
        result shouldBe 0
        progress.toList() shouldBe listOf(2L, 2L)
        events.logs shouldBe listOf("Render started")
        events.errors shouldBe emptyList()
        NativeBridge.releaseCancelHandle(handle) shouldBe 0
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        bitmap.width shouldBe 3; bitmap.height shouldBe 2
        for (y in 0..1) for (x in 0..2) bitmap.getPixel(x, y) shouldBe 0xff00ff00.toInt()
        bitmap.recycle()
    }

    private fun imageInputAndPixels() {
        val input = File(work, "input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { target -> source.copyTo(target) }
        }
        val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
            .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
        val output = File(work, "image.png")
        val handle = NativeBridge.createCancelHandle()
        val events = Events()
        val result = NativeBridge.render(request(output, commands).absolutePath, handle, events)
        io.kotest.assertions.withClue("JNI errors: ${events.errors}") { result shouldBe 0 }
        NativeBridge.releaseCancelHandle(handle) shouldBe 0
        events.warnings shouldBe emptyList()
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        bitmap.getPixel(0, 0) shouldBe 0xffff0000.toInt(); bitmap.getPixel(1, 0) shouldBe 0xff00ff00.toInt()
        bitmap.getPixel(0, 1) shouldBe 0xff0000ff.toInt(); bitmap.getPixel(1, 1) shouldBe 0xffffff00.toInt()
        bitmap.recycle()
    }

    private fun multipleImagesAndGap() {
        val input = File(work, "input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { target -> source.copyTo(target) }
        }
        fun image(left: Int) = JSONObject().put("type", "image").put("filePath", input.absolutePath)
            .put("left", left).put("top", 0).put("right", left + 2).put("bottom", 2)
        val output = File(work, "multiple.png")
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.render(request(output, JSONArray().put(image(0)).put(image(4))).absolutePath, handle, Events()) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
        try {
            bitmap.width shouldBe 6; bitmap.height shouldBe 2
            for (left in listOf(0, 4)) {
                bitmap.getPixel(left, 0) shouldBe 0xffff0000.toInt()
                bitmap.getPixel(left + 1, 0) shouldBe 0xff00ff00.toInt()
                bitmap.getPixel(left, 1) shouldBe 0xff0000ff.toInt()
                bitmap.getPixel(left + 1, 1) shouldBe 0xffffff00.toInt()
            }
            for (x in 2..3) for (y in 0..1) bitmap.getPixel(x, y) shouldBe 0
        } finally { bitmap.recycle() }
    }

    private fun cancellationAndCallbackExceptionDoNotPublish() {
        val cancelled = File(work, "cancelled.png")
        val handle = NativeBridge.createCancelHandle()
        NativeBridge.cancelHandle(handle) shouldBe 0
        NativeBridge.render(request(cancelled, fill()).absolutePath, handle, Events()) shouldBe 4
        cancelled.exists() shouldBe false; NativeBridge.releaseCancelHandle(handle) shouldBe 0
        val failed = File(work, "failed.png")
        val second = NativeBridge.createCancelHandle()
        val error = shouldThrow<IllegalStateException> {
            NativeBridge.render(request(failed, fill()).absolutePath, second, Events { _, _ -> throw IllegalStateException("callback") })
        }
        error.message shouldBe "callback"
        failed.exists() shouldBe false; NativeBridge.releaseCancelHandle(second) shouldBe 0
    }

    private fun cancelFromProgress() {
        val renderOutput = File(work, "cancel-progress.png")
        val renderHandle = NativeBridge.createCancelHandle()
        val renderEvents = Events { row, _ ->
            if (row == 1L) NativeBridge.cancelHandle(renderHandle) shouldBe 0
        }
        try {
            NativeBridge.render(request(renderOutput, fill()).absolutePath, renderHandle, renderEvents) shouldBe 4
            renderOutput.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(renderHandle) shouldBe 0 }

        for (format in listOf("png", "jpeg", "webp")) {
            val finalOutput = File(work, "cancel-final.$format")
            val finalRequest = request(finalOutput, fill())
            val json = JSONObject(finalRequest.readText())
            json.getJSONObject("output").put("format", format)
            finalRequest.writeText(json.toString())
            val finalHandle = NativeBridge.createCancelHandle()
            val finalEvents = Events { row, total ->
                if (row == total) NativeBridge.cancelHandle(finalHandle) shouldBe 0
            }
            try {
                NativeBridge.render(finalRequest.absolutePath, finalHandle, finalEvents) shouldBe 4
                finalOutput.exists() shouldBe false
            } finally { NativeBridge.releaseCancelHandle(finalHandle) shouldBe 0 }
        }

        val input = File(work, "cancel-input.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "cancel-thumbnail.webp")
        val thumbnailRequest = File(work, "cancel-thumbnail.json").apply {
            writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                .put("maxWidth", 2).put("maxHeight", 2).toString())
        }
        val thumbnailHandle = NativeBridge.createCancelHandle()
        var resultReceived = false
        val thumbnailEvents = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) {
                if (row == 1L) NativeBridge.cancelHandle(thumbnailHandle) shouldBe 0
            }
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) = Unit
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                resultReceived = true
            }
        }
        try {
            NativeBridge.thumbnail(thumbnailRequest.absolutePath, thumbnailHandle, thumbnailEvents) shouldBe 4
            resultReceived shouldBe false
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(thumbnailHandle) shouldBe 0 }

        val finalThumbnailHandle = NativeBridge.createCancelHandle()
        var finalResultReceived = false
        val finalThumbnailEvents = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) {
                if (row == total) NativeBridge.cancelHandle(finalThumbnailHandle) shouldBe 0
            }
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) = Unit
            override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                finalResultReceived = true
            }
        }
        try {
            NativeBridge.thumbnail(thumbnailRequest.absolutePath, finalThumbnailHandle, finalThumbnailEvents) shouldBe 4
            finalResultReceived shouldBe false
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(finalThumbnailHandle) shouldBe 0 }
        work.listFiles()!!.none { it.name.startsWith(".pictsumu") } shouldBe true
    }

    private fun cancelDuringIntermediateDecode(assetName: String) {
        val input = File(work, assetName)
        InstrumentationRegistry.getInstrumentation().context.assets.open(assetName).use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        for (thumbnail in listOf(false, true)) {
            val output = File(work, if (thumbnail) "cancel-coeff.webp" else "cancel-coeff.png")
            val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 4096).put("bottom", 4096))
            val spec = if (thumbnail) File(work, "cancel-coeff.json").apply {
                writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 64).put("maxHeight", 64).toString())
            } else request(output, commands)
            val handle = NativeBridge.createCancelHandle()
            val result = java.util.concurrent.atomic.AtomicInteger(-1)
            val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
            val progress = java.util.concurrent.atomic.AtomicBoolean(false)
            val thumbnailResult = java.util.concurrent.atomic.AtomicBoolean(false)
            val events = object : NativeBridge.Events {
                override fun onProgress(row: Long, total: Long) { progress.set(true) }
                override fun onWarning(message: String) = Unit
                override fun onError(message: String) = Unit
                override fun onLog(message: String) = Unit
            }
            val thumbnailEvents = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) { progress.set(true) }
                override fun onWarning(message: String) = Unit
                override fun onError(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                    thumbnailResult.set(true)
                }
            }
            val worker = Thread {
                try {
                    result.set(if (thumbnail) NativeBridge.thumbnail(spec.absolutePath, handle, thumbnailEvents)
                        else NativeBridge.render(spec.absolutePath, handle, events))
                } catch (error: Throwable) { failure.set(error) }
            }.apply { start() }
            try {
                val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30)
                var observed = false
                while (worker.isAlive && System.nanoTime() < deadline) {
                    observed = File("/proc/self/fd").listFiles().orEmpty().any { fd ->
                        val name = try { android.system.Os.readlink(fd.absolutePath) } catch (_: Exception) { "" }
                        name.contains("/.pictsumu-render-") &&
                            name.contains("/pictsumu-") && name.endsWith(" (deleted)")
                    }
                    if (observed) break
                    Thread.sleep(1)
                }
                check(observed) { "$assetName intermediate file was not observed" }
                NativeBridge.cancelHandle(handle) shouldBe 0
                worker.join(20_000)
                check(!worker.isAlive) { "$assetName decode did not stop" }
                failure.get()?.let { throw it }
                result.get() shouldBe 4
                progress.get() shouldBe false
                thumbnailResult.get() shouldBe false
                output.exists() shouldBe false
                work.listFiles()!!.map { it.name }.toSet() shouldBe setOf(input.name, spec.name)
            } finally {
                NativeBridge.cancelHandle(handle)
                worker.join(20_000)
                check(!worker.isAlive) { "worker did not stop during cleanup" }
                NativeBridge.releaseCancelHandle(handle) shouldBe 0
                spec.delete() shouldBe true
            }
        }
    }

    private fun cancelDuringJpegMetadataScan() {
        val fixture = InstrumentationRegistry.getInstrumentation().context.assets.open("icc-absent.jpg")
            .use { it.readBytes() }
        check(fixture.takeLast(2) == listOf(0xff.toByte(), 0xd9.toByte()))
        val input = File(work, "sparse-scan.jpg")
        java.io.RandomAccessFile(input, "rw").use { file ->
            file.write(fixture, 0, fixture.size - 2)
            file.seek(file.filePointer + 512L * 1024 * 1024)
            file.write(byteArrayOf(0xff.toByte(), 0xd9.toByte()))
        }
        for (thumbnail in listOf(false, true)) {
            val output = File(work, if (thumbnail) "cancel-scan.webp" else "cancel-scan.png")
            val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2))
            val spec = if (thumbnail) File(work, "cancel-scan-thumb.json").apply {
                writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString())
            } else request(output, commands)
            val handle = NativeBridge.createCancelHandle()
            val started = java.util.concurrent.CountDownLatch(1)
            val resume = java.util.concurrent.CountDownLatch(1)
            val result = java.util.concurrent.atomic.AtomicInteger(-1)
            val workerTid = java.util.concurrent.atomic.AtomicInteger(-1)
            val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
            val thumbnailResult = java.util.concurrent.atomic.AtomicBoolean(false)
            fun waitForController() {
                started.countDown()
                check(resume.await(10, java.util.concurrent.TimeUnit.SECONDS))
            }
            val events = object : NativeBridge.Events {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onError(message: String) = Unit
                override fun onLog(message: String) {
                    waitForController()
                }
            }
            val thumbnailEvents = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onError(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                    thumbnailResult.set(true)
                }
            }
            val worker = Thread {
                workerTid.set(android.os.Process.myTid())
                try {
                    if (thumbnail) waitForController()
                    result.set(if (thumbnail) NativeBridge.thumbnail(spec.absolutePath, handle, thumbnailEvents)
                        else NativeBridge.render(spec.absolutePath, handle, events))
                }
                catch (error: Throwable) { failure.set(error) }
            }.apply { start() }
            fun readCharacters(): Long = File("/proc/self/task/${workerTid.get()}/io").readLines()
                .first { it.startsWith("rchar:") }.substringAfter(':').trim().toLong()
            try {
                check(started.await(10, java.util.concurrent.TimeUnit.SECONDS)) { "render did not start" }
                val baseline = readCharacters()
                resume.countDown()
                val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
                var observed = false
                while (worker.isAlive && System.nanoTime() < deadline) {
                    if (readCharacters() - baseline >= 8L * 1024 * 1024) { observed = true; break }
                    Thread.sleep(1)
                }
                check(observed) { "JPEG metadata scan did not reach 8 MiB before completion" }
                NativeBridge.cancelHandle(handle) shouldBe 0
                worker.join(20_000)
                check(!worker.isAlive) { "JPEG metadata scan did not stop" }
                failure.get()?.let { throw it }
                result.get() shouldBe 4
                thumbnailResult.get() shouldBe false
                output.exists() shouldBe false
                work.listFiles()!!.map { it.name }.toSet() shouldBe setOf(input.name, spec.name)
            } finally {
                resume.countDown()
                NativeBridge.cancelHandle(handle)
                worker.join(20_000)
                check(!worker.isAlive) { "worker did not stop during cleanup" }
                NativeBridge.releaseCancelHandle(handle) shouldBe 0
                spec.delete() shouldBe true
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun cancelDuringWebpDecode() {
        val input = File(work, "noise.webp")
        val pixels = IntArray(1024 * 1024)
        var random = 0x12345678
        val shifts = intArrayOf(16, 8, 0)
        for (index in pixels.indices) {
            var color = -0x1000000
            for (shift in shifts) {
                random = random xor (random shl 13)
                random = random xor (random ushr 17)
                random = random xor (random shl 5)
                color = color or ((random and 255) shl shift)
            }
            pixels[index] = color
        }
        val bitmap = android.graphics.Bitmap.createBitmap(pixels, 1024, 1024, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            for (lossless in listOf(true, false)) {
                if (lossless && android.os.Build.VERSION.SDK_INT < 30) {
                    // API 29 and earlier have no lossless Bitmap WebP encoder.
                    val png = File(work, "noise-source.png")
                    png.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) shouldBe true }
                    val spec = File(work, "make-noise-webp.json").apply {
                        writeText(JSONObject().put("version", 1)
                            .put("output", JSONObject().put("filePath", input.absolutePath).put("format", "webp").put("quality", 100))
                            .put("workDir", work.absolutePath)
                            .put("drawCommands", JSONArray().put(JSONObject().put("type", "image").put("filePath", png.absolutePath)
                                .put("left", 0).put("top", 0).put("right", 1024).put("bottom", 1024))).toString())
                    }
                    val handle = NativeBridge.createCancelHandle()
                    try { NativeBridge.render(spec.absolutePath, handle, Events()) shouldBe 0 }
                    finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                    png.delete() shouldBe true
                    spec.delete() shouldBe true
                } else {
                    val format = if (android.os.Build.VERSION.SDK_INT >= 30) {
                        if (lossless) android.graphics.Bitmap.CompressFormat.WEBP_LOSSLESS
                        else android.graphics.Bitmap.CompressFormat.WEBP_LOSSY
                    } else android.graphics.Bitmap.CompressFormat.WEBP
                    input.outputStream().use { bitmap.compress(format, 100, it) shouldBe true }
                }
                check(input.length() > 1024 * 1024)
                val imageChunk = java.io.RandomAccessFile(input, "r").use { file ->
                    file.seek(12)
                    var found = ""
                    while (file.filePointer + 8 <= file.length()) {
                        val tag = ByteArray(4).also { file.readFully(it) }.toString(Charsets.US_ASCII)
                        val size = Integer.toUnsignedLong(Integer.reverseBytes(file.readInt()))
                        if (tag == "VP8L" || tag == "VP8 ") { found = tag; break }
                        val end = file.filePointer + size + (size and 1)
                        check(end <= file.length()) { "invalid WebP chunk" }
                        file.seek(end)
                    }
                    found
                }
                check(imageChunk == if (lossless) "VP8L" else "VP8 ") {
                    "unexpected WebP encoding for lossless=$lossless"
                }
                for (thumbnail in listOf(false, true)) {
                    val output = File(work, if (thumbnail) "cancel-decode.webp" else "cancel-decode.png")
                    val commands = JSONArray().put(JSONObject().put("type", "image").put("filePath", input.absolutePath)
                        .put("left", 0).put("top", 0).put("right", 1024).put("bottom", 1024))
                    val spec = if (thumbnail) File(work, "cancel-decode.json").apply {
                        writeText(JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                            .put("maxWidth", 64).put("maxHeight", 64).toString())
                    } else request(output, commands)
                    val handle = NativeBridge.createCancelHandle()
                    val started = java.util.concurrent.CountDownLatch(1)
                    val resume = java.util.concurrent.CountDownLatch(1)
                    val result = java.util.concurrent.atomic.AtomicInteger(-1)
                    val workerTid = java.util.concurrent.atomic.AtomicInteger(-1)
                    val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
                    val thumbnailResult = java.util.concurrent.atomic.AtomicBoolean(false)
                    val progress = java.util.concurrent.atomic.AtomicBoolean(false)
                    fun waitForController() {
                        started.countDown()
                        check(resume.await(10, java.util.concurrent.TimeUnit.SECONDS))
                    }
                    val events = object : NativeBridge.Events {
                        override fun onProgress(row: Long, total: Long) { progress.set(true) }
                        override fun onWarning(message: String) = Unit
                        override fun onError(message: String) = Unit
                        override fun onLog(message: String) = waitForController()
                    }
                    val thumbnailEvents = object : NativeBridge.ThumbnailEvents {
                        override fun onProgress(row: Long, total: Long) { progress.set(true) }
                        override fun onWarning(message: String) = Unit
                        override fun onError(message: String) = Unit
                        override fun onLog(message: String) = Unit
                        override fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long) {
                            thumbnailResult.set(true)
                        }
                    }
                    val worker = Thread {
                        workerTid.set(android.os.Process.myTid())
                        try {
                            if (thumbnail) waitForController()
                            result.set(if (thumbnail) NativeBridge.thumbnail(spec.absolutePath, handle, thumbnailEvents)
                                else NativeBridge.render(spec.absolutePath, handle, events))
                        } catch (error: Throwable) { failure.set(error) }
                    }.apply { start() }
                    fun readCharacters(): Long = File("/proc/self/task/${workerTid.get()}/io").readLines()
                        .first { it.startsWith("rchar:") }.substringAfter(':').trim().toLong()
                    try {
                        check(started.await(10, java.util.concurrent.TimeUnit.SECONDS)) { "renderer did not start" }
                        val baseline = readCharacters()
                        resume.countDown()
                        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20)
                        var observed = false
                        while (worker.isAlive && System.nanoTime() < deadline) {
                            if (readCharacters() - baseline >= 512L * 1024) { observed = true; break }
                            Thread.sleep(1)
                        }
                        check(observed) { "WebP input did not reach 512 KiB before completion" }
                        NativeBridge.cancelHandle(handle) shouldBe 0
                        worker.join(20_000)
                        check(!worker.isAlive) { "WebP decode did not stop" }
                        failure.get()?.let { throw it }
                        result.get() shouldBe 4
                        progress.get() shouldBe false
                        thumbnailResult.get() shouldBe false
                        output.exists() shouldBe false
                        work.listFiles()!!.map { it.name }.toSet() shouldBe setOf(input.name, spec.name)
                    } finally {
                        resume.countDown()
                        NativeBridge.cancelHandle(handle)
                        worker.join(20_000)
                        check(!worker.isAlive) { "worker did not stop during cleanup" }
                        NativeBridge.releaseCancelHandle(handle) shouldBe 0
                        spec.delete() shouldBe true
                    }
                }
            }
        } finally { bitmap.recycle() }
    }

    private fun invalidRequestReportsError() {
        val commands = JSONArray().put(JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
            .put("right", 3).put("bottom", 2).put("color", "bad"))
        val output = File(work, "invalid.png")
        val handle = NativeBridge.createCancelHandle()
        val events = Events()
        try {
            NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 1
            events.logs shouldBe listOf("Render started")
            events.errors.single().contains("#AARRGGBB") shouldBe true
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }

    private fun oversizedOutputWidthIsRejected() {
        val width = 1_048_576L + 1
        val commands = JSONArray().put(JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
            .put("right", width).put("bottom", 1).put("color", "#FF00FF00"))
        val output = File(work, "oversized-row.png")
        val handle = NativeBridge.createCancelHandle()
        val events = Events()
        try {
            NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 1
            events.errors.single().contains("invalid output dimensions") shouldBe true
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }

    private fun cancelAfterNativeFailure() {
        val commands = JSONArray().put(JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
            .put("right", 3).put("bottom", 2).put("color", "bad"))
        val output = File(work, "failure-cancel.png")
        val handle = NativeBridge.createCancelHandle()
        var detail = ""
        val events = object : NativeBridge.Events {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) = Unit
            override fun onLog(message: String) = Unit
            override fun onError(message: String) {
                detail = message
                NativeBridge.cancelHandle(handle) shouldBe 0
            }
        }
        try {
            val code = NativeBridge.render(request(output, commands).absolutePath, handle, events)
            code shouldBe 1
            detail.contains("#AARRGGBB") shouldBe true
            val failure = shouldThrow<java.io.IOException> { checkNativeSaveResult(code, true, detail) }
            isSaveCancellation(failure) shouldBe false
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }

    private fun unicodeErrorIsPreserved() {
        val commands = JSONArray().put(JSONObject().put("type", "不明😀"))
        val output = File(work, "unicode.png")
        val handle = NativeBridge.createCancelHandle()
        val events = Events()
        try {
            NativeBridge.render(request(output, commands).absolutePath, handle, events) shouldBe 1
            events.errors.single().contains("不明😀") shouldBe true
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }

    init {
        beforeEach {
            work = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "native-render-test-${System.nanoTime()}")
            work.mkdir() shouldBe true
        }
        afterEach { if (::work.isInitialized) work.deleteRecursively() shouldBe true }
        "サムネイルと元画像の寸法を返す" { thumbnail() }
        "サムネイルの色空間警告を受け取る" { thumbnailColorWarning() }
        "JPEG と WebP の sRGB ICC は警告しない" { thumbnailIccWarnings() }
        "各形式の ICC と色情報なしを分類する" { colorProfilePolicy() }
        "実 ICC の警告と画素を描画とサムネイルで確認する" { realColorProfiles() }
        "D2B の各中間次元を描画とサムネイルで確認する" { realColorProfiles("d2b-dimensions") }
        "LUT の微小差を許容し局所的な色変化を警告する" { colorLutVariants() }
        "WebP の XMP HDR は警告し sRGB ICC は警告しない" { webpXmpWarning() }
        "EXIF 色空間と ICC の警告を受け取る" { thumbnailExifColorWarnings() }
        "PNG の HDR 関連メタデータを警告する" { thumbnailHdrWarning() }
        "PNG の XMP gain map を描画とサムネイルで警告する" { pngXmpWarnings() }
        "JPEG の gain map 関連 XMP と ISO 識別子を警告する" { thumbnailJpegGainMapWarning() }
        "JPEG のスキャン後の拡張 XMP を警告する" { thumbnailExtendedXmpAfterScan() }
        "欠落した拡張 XMP 参照を描画とサムネイルで警告する" { missingExtendedXmpReference() }
        "JNI は JSON5 の描画とサムネイル要求を受け付ける" { json5Requests() }
        "矩形塗りの画素と行進捗を返す" { fillAndProgress() }
        "画像入力の画素を描画する" { imageInputAndPixels() }
        "３形式の Exif ８方向を描画とサムネイルに適用する" { exifOrientations() }
        "Adam7 PNG を JNI 経由で描画する" { adam7Image() }
        "JNI で文字を描画する" { textRendering() }
        "JNI で文字境界を取得する" { textBounds() }
        "複数画像を指定位置に配置し間隔を透明にする" { multipleImagesAndGap() }
        "中止とコールバック例外では出力を公開しない" { cancellationAndCallbackExceptionDoNotPublish() }
        "描画とサムネイルの進捗から中止できる" { cancelFromProgress() }
        "JPEG 追加走査の途中で描画とサムネイルを中止できる" { cancelDuringJpegMetadataScan() }
        "Progressive JPEG の係数退避中に描画とサムネイルを中止できる" { cancelDuringIntermediateDecode("progressive-cancel.jpg") }
        "Adam7 PNG の退避中に描画とサムネイルを中止できる" { cancelDuringIntermediateDecode("adam7-cancel.png") }
        "WebP デコード中に描画とサムネイルを中止できる" { cancelDuringWebpDecode() }
        "無効な入力の失敗理由を受け取る" { invalidRequestReportsError() }
        "出力幅上限を超える要求を公開前に拒否する" { oversizedOutputWidthIsRejected() }
        "JNI の失敗通知中に中止しても失敗として扱う" { cancelAfterNativeFailure() }
        "非ASCII文字を含む失敗理由を受け取る" { unicodeErrorIsPreserved() }
        "JPEG と WebP の形式と品質を JNI 経由で指定する" { outputFormats() }
        if (InstrumentationRegistry.getArguments().getString("pictsumuRealHdr") == "true") {
            "外部の実 HDR サンプルを描画とサムネイルで確認する" { externalRealHdr() }
        }
        if (InstrumentationRegistry.getArguments().getString("pictsumuRealPngGainmap") == "true") {
            "外部の PNG gain map を描画とサムネイルで確認する" { externalRealHdr(png = true) }
        }
    }
}
