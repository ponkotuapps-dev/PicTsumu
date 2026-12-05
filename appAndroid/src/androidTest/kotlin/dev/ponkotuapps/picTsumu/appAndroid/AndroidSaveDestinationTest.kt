@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException

internal class AndroidSaveDestinationTest : FreeSpec({
    "output folder is relative and cannot escape Pictures" {
        AndroidSaveDestination.validateFolder("")
        AndroidSaveDestination.validateFolder("PicTsumu/Test")
        for (bad in listOf("/outside", "../outside", "a//b", "a/", "C:folder", "a\\b")) {
            shouldThrow<IllegalArgumentException> { AndroidSaveDestination.validateFolder(bad) }
        }
    }
    "pending image is published and cancellation removes incomplete image" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val destination = AndroidSaveDestination(context)
        val name = "pictsumu-test-${System.nanoTime()}.png"
        val bytes = byteArrayOf(1, 2, 3, 4)
        val output = destination.publish(ByteArrayInputStream(bytes), name, "image/png", "PicTsumuTest", { false })
        try {
            output.relativePath shouldBe "Pictures/PicTsumuTest/"
            resolver.openInputStream(output.uri)!!.use { it.readBytes().toList() } shouldBe bytes.toList()
            resolver.query(output.uri, arrayOf(MediaStore.Images.Media.IS_PENDING), null, null, null)!!.use {
                it.moveToFirst() shouldBe true
                it.getInt(0) shouldBe 0
            }
            val second = destination.publish(
                ByteArrayInputStream(byteArrayOf(9)),
                name,
                "image/png",
                "PicTsumuTest",
                { false }
            )
            try {
                (second.uri != output.uri) shouldBe true
                (second.displayName != output.displayName) shouldBe true
                resolver.openInputStream(output.uri)!!.use { it.readBytes().toList() } shouldBe bytes.toList()
            } finally { resolver.delete(second.uri, null, null) }
        } finally { resolver.delete(output.uri, null, null) }
        val canceledName = "cancel-${System.nanoTime()}.png"
        shouldThrow<CancellationException> {
            destination.publish(
                ByteArrayInputStream(bytes),
                canceledName,
                "image/png",
                "PicTsumuTest",
                { true }
            )
        }
        resolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID),
            "${MediaStore.Images.Media.DISPLAY_NAME} = ?",
            arrayOf(canceledName),
            null
        )!!.use { it.count shouldBe 0 }
    }
    "途中の読取り失敗と中止は pending 画像を残さない" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val destination = AndroidSaveDestination(context)

        @Suppress("DEPRECATION")
        val includingPending = MediaStore.setIncludePending(MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        fun assertAbsent(name: String) {
            resolver.query(
                includingPending,
                arrayOf(MediaStore.Images.Media._ID),
                "${MediaStore.Images.Media.DISPLAY_NAME} = ?",
                arrayOf(name),
                null
            )!!.use { it.count shouldBe 0 }
        }
        val failedName = "read-failure-${System.nanoTime()}.png"
        val failing = object : InputStream() {
            var first = true
            override fun read(): Int = throw UnsupportedOperationException()
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (!first) throw IOException("source failed after first chunk")
                first = false
                buffer[offset] = 1
                return 1
            }
        }
        shouldThrow<IOException> { destination.publish(failing, failedName, "image/png", "PicTsumuTest") { false } }
        assertAbsent(failedName)
        val stalledName = "stalled-${System.nanoTime()}.png"
        val stalled = object : InputStream() {
            override fun read(): Int = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
        }
        shouldThrow<IOException> { destination.publish(stalled, stalledName, "image/png", "PicTsumuTest") { false } }
        assertAbsent(stalledName)
        val canceledName = "cancel-after-write-${System.nanoTime()}.png"
        var checks = 0
        shouldThrow<CancellationException> {
            destination.publish(
                ByteArrayInputStream(ByteArray(128 * 1024)),
                canceledName,
                "image/png",
                "PicTsumuTest"
            ) { ++checks >= 2 }
        }
        assertAbsent(canceledName)
    }
})
