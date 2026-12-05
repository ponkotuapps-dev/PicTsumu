@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import android.util.Log
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec

internal class AndroidLogPrinterTest : FreeSpec({
    "各レベルとタグ、カテゴリ、例外を Logcat に渡す" {
        val entries = mutableListOf<Triple<Int, String, String>>()
        val printer = AndroidLogPrinter { priority, tag, text ->
            entries += Triple(priority, tag, text)
            0
        }
        val priorities = listOf(Log.ERROR, Log.WARN, Log.INFO, Log.DEBUG, Log.VERBOSE)
        LogTag.LogLv.entries.forEach { printer.log("app", "category", it, message = "hello") }
        entries.map { it.first } shouldBe priorities
        entries.forEach {
            it.second shouldBe "app"
            it.third shouldBe "category: hello"
        }
        printer.log("app", "category", LogTag.LogLv.Error, IllegalStateException("bad"))
        entries.any { it.third.contains("IllegalStateException: bad") } shouldBe true
        entries.any { it.third.contains("AndroidLogPrinterTest") } shouldBe true
    }
    "起動時の Koin が Android の Printer を供給する" {
        (koin.get<LogTag.Printer>() is AndroidLogPrinter) shouldBe true
    }
})
