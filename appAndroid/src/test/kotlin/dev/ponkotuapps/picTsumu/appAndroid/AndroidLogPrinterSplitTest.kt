@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec

/** 長いログと複数行を省略せず Logcat の複数エントリーに分ける。 */
internal class AndroidLogPrinterSplitTest : FreeSpec({
    "長い日本語と絵文字を境界で壊さず分割する" {
        val entries = mutableListOf<String>()
        val printer = AndroidLogPrinter { _, _, text ->
            entries.add(text)
            0
        }
        val message = "あ".repeat(1265) + "😀" + "xyz".repeat(1800)
        printer.log("app", "category", LogTag.LogLv.Error, null, message)
        entries.joinToString("") shouldBe "category: $message"
        entries.all { it.toByteArray(Charsets.UTF_8).size <= 3800 } shouldBe true
        entries.none { it.isNotEmpty() && (it.first().isLowSurrogate() || it.last().isHighSurrogate()) } shouldBe true
    }
    "複数行と例外スタックトレースを改行ごとに出力する" {
        val entries = mutableListOf<String>()
        val printer = AndroidLogPrinter { _, _, text ->
            entries.add(text)
            0
        }
        val failure = IllegalStateException("failure")
        printer.log("app", "category", LogTag.LogLv.Error, failure, "first\n\nthird")
        entries.joinToString("\n") shouldBe "category: first\n\nthird ${failure.stackTraceToString()}".trimEnd('\n')
    }
})
