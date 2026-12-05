@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** JNI のコーデック診断が処理ログとして通知されることを確認する。 */
internal class CodecDiagnosticTest : FreeSpec({
    "破損 PNG のデコード診断をログで受け取る" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dir = File(instrumentation.targetContext.cacheDir, "codec-diagnostic-${System.nanoTime()}")
        check(dir.mkdir())
        try {
            val input = File(dir, "invalid.png")
            instrumentation.context.assets.open("invalid-codec-data.png").use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            val output = File(dir, "output.webp")
            val request = File(dir, "request.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                        .put("maxWidth", 1).put("maxHeight", 1).toString()
                )
            }
            val logs = mutableListOf<String>()
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) = Unit
                override fun onWarning(message: String) = Unit
                override fun onLog(message: String) { logs.add(message) }
                override fun onError(message: String) = Unit
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                check(NativeBridge.thumbnail(request.absolutePath, handle, events) != 0)
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            check(logs.any { it.contains("IDAT:") }) { "missing codec diagnostic: $logs" }
            output.exists() shouldBe false

            logs.clear()
            val rendered = File(dir, "rendered.png")
            request.writeText(
                JSONObject().put("version", 1)
                    .put("workDir", dir.absolutePath)
                    .put("output", JSONObject().put("filePath", rendered.absolutePath).put("format", "png"))
                    .put(
                        "drawCommands",
                        JSONArray().put(
                            JSONObject().put("type", "image")
                                .put(
                                    "filePath",
                                    input.absolutePath
                                ).put("left", 0).put("top", 0).put("right", 1).put("bottom", 1)
                        )
                    )
                    .toString()
            )
            val renderHandle = NativeBridge.createCancelHandle()
            try {
                check(NativeBridge.render(request.absolutePath, renderHandle, events) != 0)
            } finally { NativeBridge.releaseCancelHandle(renderHandle) shouldBe 0 }
            check(logs.any { it.contains("IDAT:") }) { "missing render codec diagnostic: $logs" }
            rendered.exists() shouldBe false
        } finally { dir.deleteRecursively() }
    }
})
