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
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.Deflater

private data class Quadruple(val name: String, val width: Int, val height: Int, val warning: Boolean)

/** Device tests use the target application's private storage and actual JNI library. */
internal class NativeRenderColorTest : FreeSpec({
    val renderFixture = NativeRenderFixture()
    beforeEach { renderFixture.open() }
    afterEach { renderFixture.close() }

    "サムネイルの色空間警告を受け取る" {
        val work = renderFixture.work
        val input = File(work, "gamma.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input-gamma.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "gamma.thum")
        val request = File(work, "gamma.json").apply {
            writeText(
                JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString()
            )
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings shouldBe listOf("PNG has an unsupported color profile; RGB values are unchanged")
        output.exists() shouldBe true
        output.delete() shouldBe true
        val failing = object : NativeBridge.ThumbnailEvents by events {
            override fun onWarning(message: String) { error("warning callback") }
        }
        val second = NativeBridge.createCancelHandle()
        try {
            shouldThrow<IllegalStateException> {
                NativeBridge.thumbnail(request.absolutePath, second, failing)
            }.message shouldBe "warning callback"
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(second) shouldBe 0 }
    }

    "JPEG と WebP の sRGB ICC は警告しない" {
        val work = renderFixture.work
        for (name in listOf("tile-icc.jpg", "tile-icc.webp")) {
            val input = File(work, name)
            InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            val output = File(work, "$name.thum")
            val request = File(work, "$name.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                        .put("maxWidth", 2).put("maxHeight", 2).toString()
                )
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings shouldBe emptyList()
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
            try {
                bitmap.width shouldBe 2
                bitmap.height shouldBe 2
            } finally { bitmap.recycle() }
        }
    }

    "各形式の ICC と色情報なしを分類する" {
        val work = renderFixture.work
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
            val commands = JSONArray().put(
                JSONObject().put("type", "image").put("filePath", input.absolutePath)
                    .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
            )
            val renderEvents = NativeRenderEvents()
            val renderHandle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(
                    renderFixture.request(renderOutput, commands).absolutePath,
                    renderHandle,
                    renderEvents,
                ) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(renderHandle) shouldBe 0 }
            renderEvents.errors shouldBe emptyList()
            renderEvents.warnings.isNotEmpty() shouldBe expectWarning
            if (name.startsWith("icc-") && !name.startsWith("icc-cicp-") &&
                !(name.startsWith("icc-v4-appearance.") && !name.endsWith(".png"))
            ) {
                val bitmap = requireNotNull(BitmapFactory.decodeFile(renderOutput.absolutePath))
                val expected = intArrayOf(
                    android.graphics.Color.rgb(245, 0, 0),
                    android.graphics.Color.rgb(0, 245, 0),
                    android.graphics.Color.rgb(0, 0, 245),
                    android.graphics.Color.rgb(180, 180, 180),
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
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", thumbOutput.absolutePath)
                        .put("maxWidth", 2).put("maxHeight", 2).toString()
                )
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.thumbnail(thumbRequest.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings.isNotEmpty() shouldBe expectWarning
            if (name.startsWith("icc-overlap-")) {
                val bitmap = requireNotNull(BitmapFactory.decodeFile(thumbOutput.absolutePath))
                try {
                    bitmap.width shouldBe 2
                    bitmap.height shouldBe 2
                    val expected =
                        intArrayOf(
                            android.graphics.Color.rgb(245, 0, 0),
                            android.graphics.Color.rgb(0, 245, 0),
                            android.graphics.Color.rgb(0, 0, 245),
                            android.graphics.Color.rgb(180, 180, 180)
                        )
                    for (index in expected.indices) {
                        val actual = bitmap.getPixel(index % 2, index / 2)
                        for (shift in listOf(0, 8, 16, 24)) {
                            check(
                                kotlin.math.abs(
                                    ((actual ushr shift) and 255) - ((expected[index] ushr shift) and 255)
                                ) <=
                                    2
                            )
                        }
                    }
                } finally { bitmap.recycle() }
            }
        }
    }

    for ((testName, directory) in listOf(
        "実 ICC の警告と画素を描画とサムネイルで確認する" to "real-icc",
        "D2B の各中間次元を描画とサムネイルで確認する" to "d2b-dimensions",
    )) {
        testName {
            val work = renderFixture.work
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
                                writeText(
                                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                                        .put("maxWidth", 2).put("maxHeight", 2).toString()
                                )
                            }
                            val events = object : NativeBridge.ThumbnailEvents {
                                override fun onProgress(row: Long, total: Long) = Unit
                                override fun onWarning(message: String) { warnings.add(message) }
                                override fun onLog(message: String) = Unit
                                override fun onError(message: String) { error(message) }
                                override fun onThumbnailResult(
                                    sourceWidth: Long,
                                    sourceHeight: Long,
                                    thumbnailWidth: Long,
                                    thumbnailHeight: Long
                                ) {
                                    resultReceived = true
                                    listOf(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight) shouldBe listOf(
                                        2L,
                                        2L, 2L, 2L
                                    )
                                }
                            }
                            NativeBridge.thumbnail(spec.absolutePath, handle, events) shouldBe 0
                            resultReceived shouldBe true
                        } else {
                            val commands = JSONArray().put(
                                JSONObject().put(
                                    "type",
                                    "image"
                                ).put("filePath", input.absolutePath)
                                    .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
                            )
                            val events = NativeRenderEvents()
                            NativeBridge.render(
                                renderFixture.request(output, commands).absolutePath,
                                handle,
                                events,
                            ) shouldBe 0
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
                                    "$name thumbnail=$thumbnail pixel=$pixel component=$component " +
                                        "expected=$reference actual=$value"
                                }
                            }
                        }
                    } finally { bitmap.recycle() }
                    output.delete() shouldBe true
                }
            }
        }
    }

    "LUT の微小差を許容し局所的な色変化を警告する" {
        val work = renderFixture.work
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
            Triple("near", 1, false),
            Triple("different", 0x40, true),
        )) {
            val input = File(work, "lut-$name.jpg")
            val bytes = asset.copyOf().also { it[center] = (it[center].toInt() xor change).toByte() }
            input.writeBytes(bytes)
            val output = File(work, "lut-$name.png")
            val commands = JSONArray().put(
                JSONObject().put("type", "image").put("filePath", input.absolutePath)
                    .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
            )
            val events = NativeRenderEvents()
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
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
        val commands = JSONArray().put(
            JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
        )
        val events = NativeRenderEvents()
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        events.errors shouldBe emptyList()
        events.warnings shouldBe emptyList()
    }

    "WebP の XMP HDR は警告し sRGB ICC は警告しない" {
        val work = renderFixture.work
        for (identifier in listOf(
            "http://ns.adobe.com/hdr-gain-map/1.0/",
            "urn:com:apple:photo:2020:aux:hdrgainmap",
            "http://ns.apple.com/HDRGainMap/1.0/"
        )) {
            val original = InstrumentationRegistry.getInstrumentation().context.assets.open(
                "tile-icc.webp"
            ).use { it.readBytes() }
            original[20] = (original[20].toInt() or 4).toByte()
            val xmp = ByteArray(16 * 1024 - 8) { 32 } + identifier.toByteArray()
            fun little(value: Int) = byteArrayOf(
                value.toByte(),
                (value shr 8).toByte(),
                (value shr 16).toByte(),
                (value shr 24).toByte()
            )
            val bytes = original + "XMP ".toByteArray() + little(xmp.size) + xmp + ByteArray(xmp.size % 2)
            little(bytes.size - 8).copyInto(bytes, 4)
            val input = File(work, "hdr-xmp.webp").apply { writeBytes(bytes) }
            val output = File(work, "hdr-xmp.thum")
            val request = File(work, "hdr-xmp.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                        .put("maxWidth", 2).put("maxHeight", 2).toString()
                )
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings.contains(
                "Embedded ICC profile is unsupported or cannot be verified; RGB values are unchanged"
            ) shouldBe
                false
            warnings.contains("WebP XMP may describe an HDR gain map; HDR is not reproduced") shouldBe true
            output.exists() shouldBe true
            output.delete() shouldBe true
        }
    }

    "EXIF 色空間と ICC の警告を受け取る" {
        val work = renderFixture.work
        for (ext in listOf("png", "jpg", "webp")) {
            val name = "color-exif-le.$ext"
            val input = File(work, name)
            InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            val output = File(work, "$name.thum")
            val request = File(work, "$name.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                        .put("maxWidth", 2).put("maxHeight", 2).toString()
                )
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings.contains("EXIF color space is not sRGB; RGB values are unchanged") shouldBe true
            if (ext != "png") {
                warnings.contains(
                    "Embedded ICC profile is unsupported or cannot be verified; RGB values are unchanged"
                ) shouldBe false
            }
            output.exists() shouldBe true
        }
    }

    "PNG の HDR 関連メタデータを警告する" {
        val work = renderFixture.work
        val input = File(work, "hdr.png")
        InstrumentationRegistry.getInstrumentation().context.assets.open("input-hdr.png").use { source ->
            input.outputStream().use { source.copyTo(it) }
        }
        val output = File(work, "hdr.thum")
        val request = File(work, "hdr.json").apply {
            writeText(
                JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString()
            )
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings shouldBe listOf("PNG has HDR-related metadata; HDR is not reproduced and RGB values are unchanged")
        output.exists() shouldBe true
    }

    "PNG の XMP gain map を描画とサムネイルで警告する" {
        val work = renderFixture.work
        val original = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "input.png"
        ).use { it.readBytes() }
        fun intBytes(value: Int) = ByteBuffer.allocate(4).putInt(value).array()
        fun checkXmp(
            payload: ByteArray,
            after: Boolean,
            badCrc: Boolean,
            expectedWarnings: List<String>,
            source: ByteArray = original,
            includeGain: Boolean = false,
            expectedPixels: List<Int> =
                listOf(0xffff0000.toInt(), 0xff00ff00.toInt(), 0xff0000ff.toInt(), 0xffffff00.toInt())
        ) {
            val contents = "iTXt".toByteArray() + payload
            val crc = CRC32().apply { update(contents) }.value.toInt() xor if (badCrc) 1 else 0
            val chunk = intBytes(payload.size) + contents + intBytes(crc)
            val marker = (if (after) "IEND" else "IDAT").toByteArray()
            val position = (4..source.size - 4).first { source.copyOfRange(it, it + 4).contentEquals(marker) } - 4
            val gainType = "gmAP".toByteArray()
            val gainChunk = if (includeGain) {
                intBytes(0) + gainType + intBytes(
                    CRC32().apply {
                        update(gainType)
                    }.value.toInt()
                )
            } else {
                byteArrayOf()
            }
            val input = File(
                work,
                "xmp.png"
            ).apply {
                writeBytes(
                    source.copyOfRange(0, position) + gainChunk + chunk + source.copyOfRange(position, source.size)
                )
            }
            for (thumbnail in listOf(false, true)) {
                val output = File(work, "xmp-output.png")
                val warnings = mutableListOf<String>()
                val handle = NativeBridge.createCancelHandle()
                try {
                    if (thumbnail) {
                        val spec = File(
                            work,
                            "xmp.json"
                        ).apply {
                            writeText(
                                JSONObject().put("inFile", input.absolutePath)
                                    .put(
                                        "outFile",
                                        output.absolutePath
                                    ).put("maxWidth", 2).put("maxHeight", 2).toString()
                            )
                        }
                        val events = object : NativeBridge.ThumbnailEvents {
                            override fun onProgress(row: Long, total: Long) = Unit
                            override fun onWarning(message: String) { warnings.add(message) }
                            override fun onLog(message: String) = Unit
                            override fun onError(message: String) { error(message) }
                            override fun onThumbnailResult(
                                sourceWidth: Long,
                                sourceHeight: Long,
                                thumbnailWidth: Long,
                                thumbnailHeight: Long
                            ) = Unit
                        }
                        NativeBridge.thumbnail(spec.absolutePath, handle, events) shouldBe 0
                    } else {
                        val commands = JSONArray().put(
                            JSONObject().put(
                                "type",
                                "image"
                            ).put("filePath", input.absolutePath)
                                .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
                        )
                        val events = NativeRenderEvents()
                        NativeBridge.render(
                            renderFixture.request(output, commands).absolutePath,
                            handle,
                            events,
                        ) shouldBe 0
                        warnings.addAll(events.warnings)
                    }
                } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                warnings shouldBe expectedWarnings
                val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath))
                try {
                    bitmap.width shouldBe 2
                    bitmap.height shouldBe 2
                    listOf(
                        bitmap.getPixel(0, 0), bitmap.getPixel(1, 0), bitmap.getPixel(0, 1), bitmap.getPixel(1, 1)
                    ) shouldBe
                        expectedPixels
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
            checkXmp(
                payload(if (compressed) compress(text) else text, compressed),
                after,
                false,
                if (gain) listOf(hdr) else emptyList()
            )
        }
        checkXmp(payload("invalid".toByteArray(), false), false, true, listOf(unknown))
        checkXmp(payload("invalid".toByteArray(), true), false, false, listOf(unknown))
        checkXmp(
            payload(compress(ByteArray(4 * 1024 * 1024 + 1) { 'x'.code.toByte() }), true),
            false,
            false,
            listOf(unknown)
        )
        val icc = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "icc-nonsrgb.png"
        ).use { it.readBytes() }
        checkXmp(
            payload("invalid".toByteArray(), true),
            false,
            false,
            listOf("PNG has an unsupported color profile; RGB values are unchanged", hdr, unknown),
            icc,
            true,
            listOf(0xfff50000.toInt(), 0xff00f500.toInt(), 0xff0000f5.toInt(), 0xffb4b4b4.toInt())
        )
        val gamma = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "input-gamma.png"
        ).use { it.readBytes() }
        checkXmp(
            payload("ordinary metadata".toByteArray(), false),
            false,
            false,
            listOf("PNG has an unsupported color profile; RGB values are unchanged", hdr),
            gamma,
            true
        )
    }

    "JPEG の gain map 関連 XMP と ISO 識別子を警告する" {
        val work = renderFixture.work
        for (name in listOf("tile-gainmap-xmp.jpg", "tile-gainmap-iso.jpg")) {
            val input = File(work, name)
            InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            val output = File(work, "$name.thum")
            val request = File(work, "$name.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                        .put("maxWidth", 2).put("maxHeight", 2).toString()
                )
            }
            val warnings = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) { warnings.add(message) }
                override fun onLog(message: String) = Unit
                override fun onError(message: String) { error(message) }
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            warnings.contains("JPEG may contain an HDR gain map; HDR is not reproduced") shouldBe true
            warnings.contains(
                "Embedded ICC profile is unsupported or cannot be verified; RGB values are unchanged"
            ) shouldBe
                false
            warnings.contains("EXIF color space is not sRGB; RGB values are unchanged") shouldBe true
            output.exists() shouldBe true
        }
    }

    "JPEG のスキャン後の拡張 XMP を警告する" {
        val work = renderFixture.work
        val original = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "tile-icc.jpg"
        ).use { it.readBytes() }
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
                out.writeByte(
                    0xff
                )
                out.writeByte(0xe1)
                out.writeShort(packet.size() + 2)
                out.write(packet.toByteArray())
            }
            return result.toByteArray()
        }
        val input = File(work, "extended-after-scan.jpg")
        input.writeBytes(
            original.copyOfRange(0, original.size - 2) + segment(12, namespace.copyOfRange(12, namespace.size)) +
                segment(0, namespace.copyOfRange(0, 12)) + byteArrayOf(0xff.toByte(), 0xd9.toByte())
        )
        val output = File(work, "extended.webp")
        val request = File(work, "extended.json").apply {
            writeText(
                JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString()
            )
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings.contains("JPEG may contain an HDR gain map; HDR is not reproduced") shouldBe true
    }

    "欠落した拡張 XMP 参照を描画とサムネイルで警告する" {
        val work = renderFixture.work
        val source = InstrumentationRegistry.getInstrumentation().context.assets.open(
            "icc-absent.jpg"
        ).use { it.readBytes() }
        val payload = (
            "http://ns.adobe.com/xap/1.0/\u0000" +
                "<rdf:Description xmpNote:HasExtendedXMP=\"0123456789ABCDEF0123456789ABCDEF\"/>"
            ).toByteArray()
        val length = payload.size + 2
        val input = File(work, "missing-xmp.jpg").apply {
            writeBytes(
                source.copyOfRange(0, 2) + byteArrayOf(
                    0xff.toByte(), 0xe1.toByte(),
                    (length ushr 8).toByte(), length.toByte()
                ) + payload + source.copyOfRange(2, source.size)
            )
        }
        val warning = "JPEG extended XMP cannot be fully inspected; HDR may not be reproduced"
        val output = File(work, "missing-xmp.png")
        val commands = JSONArray().put(
            JSONObject().put("type", "image").put("filePath", input.absolutePath)
                .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
        )
        val renderEvents = NativeRenderEvents()
        val renderHandle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.render(
                renderFixture.request(output, commands).absolutePath,
                renderHandle,
                renderEvents,
            ) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(renderHandle) shouldBe 0 }
        renderEvents.warnings.contains(warning) shouldBe true
        output.delete() shouldBe true
        val thumbRequest = File(work, "missing-xmp-thumb.json").apply {
            writeText(
                JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString()
            )
        }
        val warnings = mutableListOf<String>()
        val events = object : NativeBridge.ThumbnailEvents {
            override fun onProgress(row: Long, total: Long) = Unit
            override fun onWarning(message: String) { warnings.add(message) }
            override fun onLog(message: String) = Unit
            override fun onError(message: String) { error(message) }
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) = Unit
        }
        val handle = NativeBridge.createCancelHandle()
        try {
            NativeBridge.thumbnail(thumbRequest.absolutePath, handle, events) shouldBe 0
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
        warnings.contains(warning) shouldBe true
    }

    for ((testName, argument, png) in listOf(
        Triple("外部の実 HDR サンプルを描画とサムネイルで確認する", "pictsumuRealHdr", false),
        Triple("外部の PNG gain map を描画とサムネイルで確認する", "pictsumuRealPngGainmap", true),
    )) {
        if (InstrumentationRegistry.getArguments().getString(argument) == "true") {
            testName {
                val work = renderFixture.work
                val fixtures = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "real-hdr")
                val cases = if (png) {
                    listOf(Quadruple("skia", 128, 128, true))
                } else {
                    listOf(
                        Quadruple("ultrahdr", 600, 600, true),
                        Quadruple("apple", 525, 361, false),
                    )
                }
                for (case in cases) {
                    val name = case.name
                    val expectedWidth = case.width
                    val expectedHeight = case.height
                    val expectWarning = case.warning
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
                                    writeText(
                                        JSONObject().put("inFile", input.absolutePath)
                                            .put("outFile", output.absolutePath)
                                            .put("maxWidth", 32).put("maxHeight", 32).toString()
                                    )
                                }
                                val events = object : NativeBridge.ThumbnailEvents {
                                    override fun onProgress(row: Long, total: Long) = Unit
                                    override fun onWarning(message: String) { warnings.add(message) }
                                    override fun onLog(message: String) = Unit
                                    override fun onError(message: String) { error(message) }
                                    override fun onThumbnailResult(
                                        sourceWidth: Long,
                                        sourceHeight: Long,
                                        thumbnailWidth: Long,
                                        thumbnailHeight: Long
                                    ) {
                                        resultReceived = true
                                        sourceWidth shouldBe expectedWidth.toLong()
                                        sourceHeight shouldBe expectedHeight.toLong()
                                        check(thumbnailWidth in 1L..32L && thumbnailHeight in 1L..32L)
                                    }
                                }
                                NativeBridge.thumbnail(spec.absolutePath, handle, events) shouldBe 0
                                resultReceived shouldBe true
                            } else {
                                val commands = JSONArray().put(
                                    JSONObject().put(
                                        "type",
                                        "image"
                                    ).put("filePath", input.absolutePath)
                                        .put("left", 0).put("top", 0)
                                        .put("right", expectedWidth).put("bottom", expectedHeight)
                                )
                                val events = NativeRenderEvents()
                                NativeBridge.render(
                                    renderFixture.request(output, commands).absolutePath,
                                    handle,
                                    events,
                                ) shouldBe 0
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
                                            check(
                                                kotlin.math.abs(actual - reference) <= 2
                                            ) { "$name x=$x y=$y component=$component" }
                                        }
                                    }
                                } finally { bitmap.recycle() }
                            }
                        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                        warnings.any { it.contains("HDR gain map") || it.contains("HDR-related metadata") } shouldBe
                            expectWarning
                        output.delete() shouldBe true
                    }
                }
            }
        }
    }
})
