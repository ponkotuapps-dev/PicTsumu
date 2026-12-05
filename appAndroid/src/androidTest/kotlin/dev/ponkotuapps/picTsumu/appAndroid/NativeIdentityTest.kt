@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import org.json.JSONObject
import java.io.File

internal class NativeIdentityTest : FreeSpec({
    "等倍サムネイルで透明画素の RGB を維持する" {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val work = File(instrumentation.targetContext.cacheDir, "native-identity-${System.nanoTime()}")
        work.mkdir() shouldBe true
        try {
            val input = File(work, "input.png")
            instrumentation.context.assets.open("identity-transparent-11.png").use { source ->
                input.outputStream().use { source.copyTo(it) }
            }
            val output = File(work, "output.webp")
            val request = File(work, "request.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                        .put("maxWidth", 11).put("maxHeight", 1).toString()
                )
            }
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
                ) = Unit
            }
            val handle = NativeBridge.createCancelHandle()
            try {
                NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 0
            } finally { NativeBridge.releaseCancelHandle(handle) shouldBe 0 }
            val options = BitmapFactory.Options().apply { inPremultiplied = false }
            val bitmap = requireNotNull(BitmapFactory.decodeFile(output.absolutePath, options))
            try { bitmap.getPixel(7, 0) shouldBe 0x000d255b } finally { bitmap.recycle() }
        } finally { work.deleteRecursively() shouldBe true }
    }
})
