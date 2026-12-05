@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec

internal class AndroidPrefStoreNameTest : FreeSpec({
    "ストア名を Android の設定ファイル名に変換する" {
        AndroidPrefStoreFactory.prefFileName("app") shouldBe "prefs-YXBw"
        shouldThrow<IllegalArgumentException> { AndroidPrefStoreFactory.prefFileName("") }
    }
})
