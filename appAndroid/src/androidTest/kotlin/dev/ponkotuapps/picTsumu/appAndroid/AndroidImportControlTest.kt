@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import org.json.JSONObject
import java.io.File
import java.io.InterruptedIOException

internal class AndroidImportControlTest : FreeSpec({
    "プロバイダーの open に中止を伝え、通知処理を UI で待たない" {
        val control = AndroidImportControl()
        val signal = android.os.CancellationSignal()
        val callbackStarted = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        signal.setOnCancelListener {
            callbackStarted.countDown()
            release.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }
        try {
            control.attachOpening(signal)
            control.cancel() shouldBe true
            callbackStarted.await(5, java.util.concurrent.TimeUnit.SECONDS) shouldBe true
            shouldThrow<InterruptedIOException> { control.checkCancelled() }
        } finally {
            release.countDown()
            control.detachOpening(signal)
        }
        val early = AndroidImportControl()
        early.cancel() shouldBe true
        val later = android.os.CancellationSignal()
        early.attachOpening(later)
        later.isCanceled shouldBe true
        early.detachOpening(later)
    }
    "サムネイル開始前と確定前の中止を直列化する" {
        val control = AndroidImportControl()
        control.cancel() shouldBe true
        var calls = 0
        control.attachThumbnail { calls++ }
        calls shouldBe 1
        shouldThrow<InterruptedIOException> { control.beginCommit() }
        control.detachThumbnail()
        control.cancel() shouldBe false
        val committed = AndroidImportControl()
        committed.beginCommit()
        committed.cancel() shouldBe false
    }
    "JNI サムネイル進捗中の中止を native ハンドルに伝える" {
        val context = InstrumentationRegistry.getInstrumentation()
        val directory = File(context.targetContext.cacheDir, "import-control-${System.nanoTime()}")
        check(directory.mkdir())
        try {
            val input = File(directory, "input.png")
            context.context.assets.open("input.png").use { source -> input.outputStream().use { source.copyTo(it) } }
            val output = File(directory, "thumb.webp")
            val request = File(directory, "request.json").apply {
                writeText(
                    JSONObject().put("inFile", input.absolutePath).put("outFile", output.absolutePath)
                        .put("maxWidth", 2).put("maxHeight", 2).toString()
                )
            }
            val control = AndroidImportControl()
            val handle = NativeBridge.createCancelHandle()
            check(handle > 0)
            val events = object : NativeBridge.ThumbnailEvents {
                override fun onProgress(row: Long, total: Long) { if (row == 1L) check(control.cancel()) }
                override fun onWarning(message: String) = Unit
                override fun onLog(message: String) = Unit
                override fun onError(message: String) = Unit
                override fun onThumbnailResult(
                    sourceWidth: Long,
                    sourceHeight: Long,
                    thumbnailWidth: Long,
                    thumbnailHeight: Long
                ) = error("unexpected result")
            }
            try {
                control.attachThumbnail { NativeBridge.cancelHandle(handle) }
                NativeBridge.thumbnail(request.absolutePath, handle, events) shouldBe 4
                output.exists() shouldBe false
                control.isCancelled() shouldBe true
            } finally {
                control.detachThumbnail()
                NativeBridge.releaseCancelHandle(handle) shouldBe 0
            }
        } finally { directory.deleteRecursively() }
    }
})
