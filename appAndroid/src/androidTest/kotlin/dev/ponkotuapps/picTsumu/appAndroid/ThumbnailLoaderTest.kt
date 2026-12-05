@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File
import java.io.IOException

/** Android のサムネイル読込みで不在と破損を区別する。 */
internal class ThumbnailLoaderTest : FreeSpec({
    "サムネイルの不在・破損・正常な画像を区別する" {
        val root =
            File(
                InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
                "thumbnail-loader-${System.nanoTime()}"
            )
        check(root.mkdir())
        try {
            val image = File(root, "source")
            val thumbnail = File("${image.path}.thum")
            loadAndroidThumbnail(image.path) shouldBe null
            thumbnail.writeText("invalid thumbnail")
            shouldThrow<IOException> { loadAndroidThumbnail(image.path) }
            val bitmap = Bitmap.createBitmap(2, 3, Bitmap.Config.ARGB_8888)
            try {
                thumbnail.outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { bitmap.recycle() }
            val decoded = checkNotNull(loadAndroidThumbnail(image.path))
            decoded.width shouldBe 2
            decoded.height shouldBe 3
        } finally {
            root.deleteRecursively()
        }
    }
})
