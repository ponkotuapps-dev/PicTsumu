@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.koin.dsl.koinApplication
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

internal class JvmLogPrinterTest : FreeSpec({
    "日時、各レベル、タグ、カテゴリと例外を出力する" {
        val bytes = ByteArrayOutputStream()
        val clock = Clock.fixed(Instant.parse("2026-01-02T03:04:05Z"), ZoneOffset.UTC)
        val printer = JvmLogPrinter(PrintStream(bytes, true, Charsets.UTF_8), clock)
        LogTag.LogLv.entries.forEach { printer.log("app", "category", it, message = "hello") }
        printer.log("app", "category", LogTag.LogLv.Error, IllegalStateException("bad"))
        val lines = bytes.toString(Charsets.UTF_8).lines()
        listOf('E', 'W', 'I', 'D', 'V').forEachIndexed { index, level ->
            lines[index] shouldBe "2026-01-02T03:04:05.000Z $level app/category: hello"
        }
        lines[5] shouldBe "2026-01-02T03:04:05.000Z E app/category"
        lines[6].contains("IllegalStateException: bad") shouldBe true
        lines.any { it.contains("JvmLogPrinterTest") } shouldBe true
    }
    "起動モジュールが Desktop の Printer を供給する" {
        val app = koinApplication { modules(desktopPrefModule(Path.of("unused"), JvmLogPrinter())) }
        try { (app.koin.get<LogTag.Printer>() is JvmLogPrinter) shouldBe true } finally { app.close() }
    }
})
