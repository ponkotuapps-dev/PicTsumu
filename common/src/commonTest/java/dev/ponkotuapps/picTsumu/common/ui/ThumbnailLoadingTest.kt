@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.ui.table.loadThumbnailSafely
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException

/** サムネイル読込み失敗とコルーチン中止を区別する。 */
internal class ThumbnailLoadingTest : FreeSpec({
    "読込み失敗を通知し計測失敗時も代替表示を返す" {
        val failure = IllegalStateException("thumbnail failed")
        var recorded: Throwable? = null
        val result = loadThumbnailSafely<String>(load = { throw failure }, report = {
            recorded = it
            error("report failed")
        })
        result shouldBe null
        recorded shouldBe failure
    }
    "中止は記録せず呼び出し側へ伝える" {
        var recorded = false
        shouldThrow<CancellationException> {
            loadThumbnailSafely<String>(
                load = { throw CancellationException("cancelled") },
                report = { recorded = true }
            )
        }
        recorded shouldBe false
    }
    "正常値と欠落はそのまま返す" {
        loadThumbnailSafely(load = { "image" }, report = { error("unexpected") }) shouldBe "image"
        loadThumbnailSafely<String>(load = { null }, report = { error("unexpected") }) shouldBe null
    }
})
