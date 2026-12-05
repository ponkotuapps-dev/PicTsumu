@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import io.kotest.matchers.shouldBe
import dev.ponkotuapps.picTsumu.common.test.PlatformFreeSpec as FreeSpec

/** 通知の短縮と Unicode 境界を確認する。 */
internal class SnackbarMessageTest : FreeSpec() {
    init {
        "短い通知は変更しない" {
            shortSnackbarMessage("画像😀") shouldBe "画像😀"
            shortSnackbarMessage("x".repeat(160)) shouldBe "x".repeat(160)
        }
        "短縮位置がサロゲートペアの間でも分断しない" {
            shortSnackbarMessage("x".repeat(156) + "😀" + "y".repeat(10)) shouldBe "x".repeat(156) + "…"
            shortSnackbarMessage("x".repeat(155) + "😀" + "y".repeat(10)) shouldBe "x".repeat(155) + "😀…"
        }
    }
}
