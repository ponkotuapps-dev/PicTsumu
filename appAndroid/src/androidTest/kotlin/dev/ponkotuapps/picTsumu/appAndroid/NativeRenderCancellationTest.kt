@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Device tests use the target application's private storage and actual JNI library. */
internal class NativeRenderCancellationTest : FreeSpec({
    val renderFixture = NativeRenderFixture()
    beforeEach { renderFixture.open() }
    afterEach { renderFixture.close() }

    "中止とコールバック例外では出力を公開しない" {
        val work = renderFixture.work
        val cancelled = File(work, "cancelled.png")
        val handle = NativeBridge.createCancelHandle()
        NativeBridge.cancelHandle(handle) shouldBe 0
        NativeBridge.render(
            renderFixture.request(cancelled, renderFixture.fill()).absolutePath,
            handle,
            NativeRenderEvents(),
        ) shouldBe 4
        cancelled.exists() shouldBe false
        NativeBridge.releaseCancelHandle(handle) shouldBe 0
        val failed = File(work, "failed.png")
        val second = NativeBridge.createCancelHandle()
        val error = shouldThrow<IllegalStateException> {
            NativeBridge.render(
                renderFixture.request(failed, renderFixture.fill()).absolutePath,
                second,
                NativeRenderEvents { _, _ -> error("callback") }
            )
        }
        error.message shouldBe "callback"
        failed.exists() shouldBe false
        NativeBridge.releaseCancelHandle(second) shouldBe 0
    }

    "描画とサムネイルの進捗から中止できる" {
        val work = renderFixture.work
        val renderOutput = File(work, "cancel-progress.png")
        val renderHandle = NativeBridge.createCancelHandle()
        val renderEvents = NativeRenderEvents { row, _ ->
            if (row == 1L) NativeBridge.cancelHandle(renderHandle) shouldBe 0
        }
        try {
            NativeBridge.render(
                renderFixture.request(renderOutput, renderFixture.fill()).absolutePath,
                renderHandle,
                renderEvents,
            ) shouldBe 4
            renderOutput.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(renderHandle) shouldBe 0 }

        for (format in listOf("png", "jpeg", "webp")) {
            val finalOutput = File(work, "cancel-final.$format")
            val finalRequest = renderFixture.request(finalOutput, renderFixture.fill())
            val json = JSONObject(finalRequest.readText())
            json.getJSONObject("output").put("format", format)
            finalRequest.writeText(json.toString())
            val finalHandle = NativeBridge.createCancelHandle()
            val finalEvents = NativeRenderEvents { row, total ->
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
            writeText(
                JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                    .put("maxWidth", 2).put("maxHeight", 2).toString()
            )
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
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) {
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
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) {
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

    "JPEG 追加走査の途中で描画とサムネイルを中止できる" {
        val work = renderFixture.work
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
            val commands = JSONArray().put(
                JSONObject().put("type", "image").put("filePath", input.absolutePath)
                    .put("left", 0).put("top", 0).put("right", 2).put("bottom", 2)
            )
            val spec = if (thumbnail) {
                File(work, "cancel-scan-thumb.json").apply {
                    writeText(
                        JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                            .put("maxWidth", 2).put("maxHeight", 2).toString()
                    )
                }
            } else {
                renderFixture.request(output, commands)
            }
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
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) {
                    thumbnailResult.set(true)
                }
            }
            val worker = Thread {
                workerTid.set(android.os.Process.myTid())
                try {
                    if (thumbnail) waitForController()
                    result.set(
                        if (thumbnail) {
                            NativeBridge.thumbnail(spec.absolutePath, handle, thumbnailEvents)
                        } else {
                            NativeBridge.render(spec.absolutePath, handle, events)
                        }
                    )
                } catch (error: Throwable) { failure.set(error) }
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
                    if (readCharacters() - baseline >= 8L * 1024 * 1024) {
                        observed = true
                        break
                    }
                    pauseNativeWorkerPoll()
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

    for ((testName, assetName) in listOf(
        "Progressive JPEG の係数退避中に描画とサムネイルを中止できる" to "progressive-cancel.jpg",
        "Adam7 PNG の退避中に描画とサムネイルを中止できる" to "adam7-cancel.png",
    )) {
        testName {
            val work = renderFixture.work
            val input = File(work, assetName)
            InstrumentationRegistry.getInstrumentation().context.assets.open(assetName).use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            for (thumbnail in listOf(false, true)) {
                val output = File(work, if (thumbnail) "cancel-coeff.webp" else "cancel-coeff.png")
                val commands = JSONArray().put(
                    JSONObject().put("type", "image").put("filePath", input.absolutePath)
                        .put("left", 0).put("top", 0).put("right", 4096).put("bottom", 4096)
                )
                val spec = if (thumbnail) {
                    File(work, "cancel-coeff.json").apply {
                        writeText(
                            JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                                .put("maxWidth", 64).put("maxHeight", 64).toString()
                        )
                    }
                } else {
                    renderFixture.request(output, commands)
                }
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
                    override fun onThumbnailResult(
                        sourceWidth: Long,
                        sourceHeight: Long,
                        thumbnailWidth: Long,
                        thumbnailHeight: Long
                    ) {
                        thumbnailResult.set(true)
                    }
                }
                val worker = Thread {
                    try {
                        result.set(
                            if (thumbnail) {
                                NativeBridge.thumbnail(spec.absolutePath, handle, thumbnailEvents)
                            } else {
                                NativeBridge.render(spec.absolutePath, handle, events)
                            }
                        )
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
                        pauseNativeWorkerPoll()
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
    }

    "WebP デコード中に描画とサムネイルを中止できる" {
        val work = renderFixture.work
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
                    png.outputStream().use {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) shouldBe
                            true
                    }
                    val spec = File(work, "make-noise-webp.json").apply {
                        writeText(
                            JSONObject().put("version", 1)
                                .put(
                                    "output",
                                    JSONObject().put(
                                        "filePath",
                                        input.absolutePath
                                    ).put("format", "webp").put("quality", 100)
                                )
                                .put("workDir", work.absolutePath)
                                .put(
                                    "drawCommands",
                                    JSONArray().put(
                                        JSONObject().put(
                                            "type",
                                            "image"
                                        ).put("filePath", png.absolutePath)
                                            .put("left", 0).put("top", 0).put("right", 1024).put("bottom", 1024)
                                    )
                                ).toString()
                        )
                    }
                    val handle = NativeBridge.createCancelHandle()
                    try {
                        NativeBridge.render(spec.absolutePath, handle, NativeRenderEvents()) shouldBe 0
                    } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
                    png.delete() shouldBe true
                    spec.delete() shouldBe true
                } else {
                    val format = if (android.os.Build.VERSION.SDK_INT >= 30) {
                        if (lossless) {
                            android.graphics.Bitmap.CompressFormat.WEBP_LOSSLESS
                        } else {
                            android.graphics.Bitmap.CompressFormat.WEBP_LOSSY
                        }
                    } else {
                        android.graphics.Bitmap.CompressFormat.WEBP
                    }
                    input.outputStream().use { bitmap.compress(format, 100, it) shouldBe true }
                }
                check(input.length() > 1024 * 1024)
                val imageChunk = java.io.RandomAccessFile(input, "r").use { file ->
                    file.seek(12)
                    var found = ""
                    while (file.filePointer + 8 <= file.length()) {
                        val tag = ByteArray(4).also { file.readFully(it) }.toString(Charsets.US_ASCII)
                        val size = Integer.toUnsignedLong(Integer.reverseBytes(file.readInt()))
                        if (tag == "VP8L" || tag == "VP8 ") {
                            found = tag
                            break
                        }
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
                    val commands = JSONArray().put(
                        JSONObject().put("type", "image").put("filePath", input.absolutePath)
                            .put("left", 0).put("top", 0).put("right", 1024).put("bottom", 1024)
                    )
                    val spec = if (thumbnail) {
                        File(work, "cancel-decode.json").apply {
                            writeText(
                                JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                                    .put("maxWidth", 64).put("maxHeight", 64).toString()
                            )
                        }
                    } else {
                        renderFixture.request(output, commands)
                    }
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
                        override fun onThumbnailResult(
                            sourceWidth: Long,
                            sourceHeight: Long,
                            thumbnailWidth: Long,
                            thumbnailHeight: Long
                        ) {
                            thumbnailResult.set(true)
                        }
                    }
                    val worker = Thread {
                        workerTid.set(android.os.Process.myTid())
                        try {
                            if (thumbnail) waitForController()
                            result.set(
                                if (thumbnail) {
                                    NativeBridge.thumbnail(spec.absolutePath, handle, thumbnailEvents)
                                } else {
                                    NativeBridge.render(spec.absolutePath, handle, events)
                                }
                            )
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
                            if (readCharacters() - baseline >= 512L * 1024) {
                                observed = true
                                break
                            }
                            pauseNativeWorkerPoll()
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

    "無効な入力の失敗理由を受け取る" {
        val work = renderFixture.work
        val commands = JSONArray().put(
            JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
                .put("right", 3).put("bottom", 2).put("color", "bad")
        )
        val output = File(work, "invalid.png")
        val handle = NativeBridge.createCancelHandle()
        val events = NativeRenderEvents()
        try {
            NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events) shouldBe 1
            events.logs shouldBe listOf("Render started")
            events.errors.single().contains("#AARRGGBB") shouldBe true
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }

    "出力幅上限を超える要求を公開前に拒否する" {
        val work = renderFixture.work
        val width = 1_048_576L + 1
        val commands = JSONArray().put(
            JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
                .put("right", width).put("bottom", 1).put("color", "#FF00FF00")
        )
        val output = File(work, "oversized-row.png")
        val handle = NativeBridge.createCancelHandle()
        val events = NativeRenderEvents()
        try {
            NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events) shouldBe 1
            events.errors.single().contains("invalid output dimensions") shouldBe true
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }

    "JNI の失敗通知中に中止しても失敗として扱う" {
        val work = renderFixture.work
        val commands = JSONArray().put(
            JSONObject().put("type", "rectFill").put("left", 0).put("top", 0)
                .put("right", 3).put("bottom", 2).put("color", "bad")
        )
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
            val code = NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events)
            code shouldBe 1
            detail.contains("#AARRGGBB") shouldBe true
            val failure = shouldThrow<java.io.IOException> { checkNativeSaveResult(code, true, detail) }
            isSaveCancellation(failure) shouldBe false
            output.exists() shouldBe false
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }

    "非ASCII文字を含む失敗理由を受け取る" {
        val work = renderFixture.work
        val commands = JSONArray().put(JSONObject().put("type", "不明😀"))
        val output = File(work, "unicode.png")
        val handle = NativeBridge.createCancelHandle()
        val events = NativeRenderEvents()
        try {
            NativeBridge.render(renderFixture.request(output, commands).absolutePath, handle, events) shouldBe 1
            events.errors.single().contains("不明😀") shouldBe true
        } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
    }
})
