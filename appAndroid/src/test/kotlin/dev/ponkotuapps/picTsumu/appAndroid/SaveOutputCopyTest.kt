@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException

internal class SaveOutputCopyTest : FreeSpec({
    "copies complete input and detects a stalled stream" {
        val output = ByteArrayOutputStream()
        copySaveOutput(ByteArrayInputStream(byteArrayOf(1, 2, 3)), output) { false }
        output.toByteArray().toList() shouldBe listOf<Byte>(1, 2, 3)
        val stalled = object : InputStream() {
            override fun read(): Int = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
        }
        shouldThrow<IOException> { copySaveOutput(stalled, ByteArrayOutputStream()) { false } }
    }
    "cancellation stops copying between chunks" {
        val output = ByteArrayOutputStream()
        var checks = 0
        shouldThrow<CancellationException> {
            copySaveOutput(ByteArrayInputStream(ByteArray(128 * 1024)), output) { ++checks == 2 }
        }
        output.size() shouldBe 64 * 1024
    }
})
