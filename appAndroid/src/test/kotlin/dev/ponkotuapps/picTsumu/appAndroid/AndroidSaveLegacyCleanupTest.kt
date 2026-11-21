package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.CancellationException

/** 旧 Android の排他的な保存と中止・失敗時の回収を確認する。 */
class AndroidSaveLegacyCleanupTest : FreeSpec({
    "同名画像を保持し別名で保存する" {
        val root = Files.createTempDirectory("legacy-save").toFile()
        try {
            root.resolve("image.png").writeBytes(byteArrayOf(8))
            val result = writeLegacyImage(root, "image.png", ByteArrayInputStream(byteArrayOf(1, 2))) { false }
            result.name shouldBe "image (1).png"
            result.readBytes().toList() shouldBe listOf<Byte>(1, 2)
            root.resolve("image.png").readBytes().toList() shouldBe listOf<Byte>(8)
        } finally { root.deleteRecursively() }
    }
    "書込み途中の中止と読取り失敗で未完成画像を削除する" {
        val root = Files.createTempDirectory("legacy-save").toFile()
        try {
            var checks = 0
            shouldThrow<CancellationException> {
                writeLegacyImage(root, "cancel.png", ByteArrayInputStream(ByteArray(128 * 1024))) { ++checks >= 3 }
            }
            val broken = object : InputStream() {
                var first = true
                override fun read(): Int = throw UnsupportedOperationException()
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (!first) throw IOException("read failed")
                    first = false
                    buffer[offset] = 1
                    return 1
                }
            }
            shouldThrow<IOException> { writeLegacyImage(root, "failed.png", broken) { false } }
            root.listFiles()!!.toList() shouldBe emptyList()
        } finally { root.deleteRecursively() }
    }
})
