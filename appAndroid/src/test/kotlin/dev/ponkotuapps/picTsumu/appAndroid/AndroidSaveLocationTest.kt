@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.IOException

internal class AndroidSaveLocationTest : FreeSpec({
    "公開前の保存先が違うと公開しない" {
        var published = false
        shouldThrow<IOException> {
            publishCheckedLocation("Pictures/Expected/", { "image.png" to "Pictures/Other/" }) { published = true }
        }
        published shouldBe false
    }
    "公開後に保存先が変わった場合も失敗にする" {
        var published = false
        shouldThrow<IOException> {
            publishCheckedLocation("Pictures/Expected/", {
                "image.png" to if (published) "Pictures/Other/" else "Pictures/Expected/"
            }) { published = true }
        }
        published shouldBe true
    }
    "公開後に変更された実名を返す" {
        var published = false
        val actual = publishCheckedLocation("Pictures/Expected/", {
            (if (published) "image (1).png" else "image.png") to "Pictures/Expected/"
        }) { published = true }
        actual shouldBe ("image (1).png" to "Pictures/Expected/")
    }
})
