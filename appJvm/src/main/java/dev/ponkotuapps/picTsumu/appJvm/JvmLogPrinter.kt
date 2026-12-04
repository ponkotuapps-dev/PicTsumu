package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import java.io.PrintStream
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder

/** Writes each log entry atomically to the desktop console. */
internal class JvmLogPrinter(
    private val output: PrintStream = System.err,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val formatter: DateTimeFormatter = DateTimeFormatterBuilder()
        .append(DateTimeFormatter.ISO_LOCAL_DATE)
        .appendLiteral('T')
        .appendPattern("HH:mm:ss.SSS")
        .appendOffsetId()
        .toFormatter(),
) : LogTag.Printer {
    override fun log(
        tag: String,
        category: String,
        lv: LogTag.LogLv,
        ex: Throwable?,
        message: String?,
    ) {
        val level = when (lv) {
            LogTag.LogLv.Error -> 'E'
            LogTag.LogLv.Warn -> 'W'
            LogTag.LogLv.Info -> 'I'
            LogTag.LogLv.Debug -> 'D'
            LogTag.LogLv.Verbose -> 'V'
        }
        val time = formatter.format(ZonedDateTime.now(clock))
        synchronized(output) {
            output.println("$time $level $tag/$category${message?.let { ": $it" } ?: ""}")
            ex?.printStackTrace(output)
        }
    }
}
