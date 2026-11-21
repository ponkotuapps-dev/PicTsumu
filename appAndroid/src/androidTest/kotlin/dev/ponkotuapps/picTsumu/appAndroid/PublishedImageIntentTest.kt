package dev.ponkotuapps.picTsumu.appAndroid

import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.runner.junit4.FreeSpec
import io.kotest.matchers.shouldBe
import java.io.File

class PublishedImageIntentTest : FreeSpec({
    "公開画像を開く・共有する Intent に対象 URI と読取権限を付ける" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val uri = Uri.parse("content://media/external/images/media/123")
        val image = PublishedImage(uri, "output.webp", "Pictures/")
        val view = publishedImageIntent(context, image, false)
        view.action shouldBe Intent.ACTION_VIEW
        view.type shouldBe "image/webp"
        view.data shouldBe uri
        view.clipData!!.getItemAt(0).uri shouldBe uri
        (view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) shouldBe Intent.FLAG_GRANT_READ_URI_PERMISSION
        val send = publishedImageIntent(context, image, true)
        send.action shouldBe Intent.ACTION_SEND
        send.type shouldBe "image/webp"
        @Suppress("DEPRECATION")
        send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) shouldBe uri
        send.clipData!!.getItemAt(0).uri shouldBe uri
        (send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) shouldBe Intent.FLAG_GRANT_READ_URI_PERMISSION
    }
    "旧 Android の公開ファイルも外部へ content URI で渡す" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        @Suppress("DEPRECATION")
        val file = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "legacy.jpg")
        val view = publishedImageIntent(context, PublishedImage(Uri.fromFile(file), file.name, "Pictures/"), false)
        view.data!!.scheme shouldBe "content"
        view.data!!.authority shouldBe "${context.packageName}.saved-images"
        view.type shouldBe "image/jpeg"
    }
})
