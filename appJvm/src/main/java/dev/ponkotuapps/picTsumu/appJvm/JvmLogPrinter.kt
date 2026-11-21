package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import java.io.PrintStream
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Writes each log entry atomically to the desktop console. */
internal class JvmLogPrinter(
    private val output: PrintStream = System.err,
    private val clock: Clock = Clock.systemDefaultZone(),
) : LogTag.Printer {
    override fun log(tag: String, category: String, lv: LogTag.LogLv, ex: Throwable?, message: String?) {
        val level = when (lv) {
            LogTag.LogLv.Error -> 'E'
            LogTag.LogLv.Warn -> 'W'
            LogTag.LogLv.Info -> 'I'
            LogTag.LogLv.Debug -> 'D'
            LogTag.LogLv.Verbose -> 'V'
        }
        val time = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(ZonedDateTime.now(clock))
        synchronized(output) {
            output.println("$time $level $tag/$category${message?.let { ": $it" } ?: ""}")
            ex?.printStackTrace(output)
        }
    }
}
