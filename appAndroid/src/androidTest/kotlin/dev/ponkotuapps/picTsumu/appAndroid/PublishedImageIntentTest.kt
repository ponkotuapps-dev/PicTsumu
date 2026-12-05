@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.content.Intent
import android.net.Uri
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec

internal class PublishedImageIntentTest : FreeSpec({
    "公開画像を開く・共有する Intent に対象 URI と読取権限を付ける" {
        val uri = Uri.parse("content://media/external/images/media/123")
        val image = PublishedImage(uri, "output.webp", "Pictures/")
        val view = publishedImageIntent(image, false)
        view.action shouldBe Intent.ACTION_VIEW
        view.type shouldBe "image/webp"
        view.data shouldBe uri
        view.clipData!!.getItemAt(0).uri shouldBe uri
        (view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) shouldBe Intent.FLAG_GRANT_READ_URI_PERMISSION
        val send = publishedImageIntent(image, true)
        send.action shouldBe Intent.ACTION_SEND
        send.type shouldBe "image/webp"
        @Suppress("DEPRECATION")
        send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) shouldBe uri
        send.clipData!!.getItemAt(0).uri shouldBe uri
        (send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) shouldBe Intent.FLAG_GRANT_READ_URI_PERMISSION
    }
})
