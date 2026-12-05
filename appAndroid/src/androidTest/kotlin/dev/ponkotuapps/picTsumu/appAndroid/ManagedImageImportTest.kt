@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

internal class ManagedImageImportTest : FreeSpec({
    lateinit var directory: File
    beforeEach {
        directory = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "import-test-${System.nanoTime()}"
        )
        directory.mkdir() shouldBe true
    }
    afterEach { directory.deleteRecursively() shouldBe true }

    "画像を逐次コピーし異なる名前で保持する" {
        val asset = InstrumentationRegistry.getInstrumentation().context.assets.open("input.png").use { it.readBytes() }
        val first = ManagedImageImport.copy(ByteArrayInputStream(asset), directory, 10000)
        val second = ManagedImageImport.copy(ByteArrayInputStream(asset), directory, 10000)
        (first.file != second.file) shouldBe true
        first.file.readBytes().toList() shouldBe asset.toList()
        first.width shouldBe 2
        first.height shouldBe 2
        first.mime shouldBe "image/png"
        directory.listFiles()!!.size shouldBe 2
    }
    "サイズ超過と不正画像は一時ファイルを残さない" {
        shouldThrow<IOException> { ManagedImageImport.copy(ByteArrayInputStream(ByteArray(100)), directory, 20) }
        shouldThrow<IOException> {
            ManagedImageImport.copy(
                ByteArrayInputStream("invalid".toByteArray()),
                directory,
                100
            )
        }
        directory.listFiles()!!.size shouldBe 0
    }
    "読込み途中の失敗でも一時ファイルを残さない" {
        val failing = object : InputStream() {
            var readOnce = false
            override fun read(): Int = throw IOException("read failed")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (readOnce) throw IOException("read failed")
                readOnce = true
                buffer[offset] = 1
                return 1
            }
        }
        shouldThrow<IOException> { ManagedImageImport.copy(failing, directory, 100) }
        directory.listFiles()!!.size shouldBe 0
    }
    "中止済みのコピーは一時ファイルを残さない" {
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable>()
        val thread = Thread {
            Thread.currentThread().interrupt()
            try {
                ManagedImageImport.copy(
                    ByteArrayInputStream(byteArrayOf(1)),
                    directory,
                    100
                )
            } catch (error: Throwable) { failure.set(error) }
        }
        thread.start()
        thread.join()
        (failure.get() is java.io.InterruptedIOException) shouldBe true
        directory.listFiles()!!.size shouldBe 0
    }
    "コピー済みバイト数を通知し途中中止で一時ファイルを回収する" {
        val progress = mutableListOf<Long>()
        var cancelled = false
        shouldThrow<java.io.InterruptedIOException> {
            ManagedImageImport.copy(
                ByteArrayInputStream(ByteArray(128 * 1024)),
                directory,
                200_000,
                onBytesCopied = {
                    progress.add(it)
                    cancelled = true
                },
                isCancelled = { cancelled }
            )
        }
        progress shouldBe listOf(65536L)
        directory.listFiles()!!.size shouldBe 0
    }
})
