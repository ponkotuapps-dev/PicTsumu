package dev.ponkotuapps.picTsumu.appAndroid

import android.util.Log
import dev.ponkotuapps.picTsumu.common.stats.LogTag

private const val MODIFIED_UTF8_SURROGATE_PAIR_BYTES = 6
private const val MODIFIED_UTF8_THREE_BYTE_CHAR = 3

/** Logcat supplies the timestamp; the application tag remains the Android log tag. */
internal class AndroidLogPrinter(
    private val print: (Int, String, String) -> Int = Log::println,
) : LogTag.Printer {
    companion object {
        /** Logcat の１エントリーに収める本文の上限（バイト）。 */
        private const val MAX_LOG_BYTES = 3800
    }

    override fun log(
        tag: String,
        category: String,
        lv: LogTag.LogLv,
        ex: Throwable?,
        message: String?,
    ) {
        val priority = when (lv) {
            LogTag.LogLv.Error -> Log.ERROR
            LogTag.LogLv.Warn -> Log.WARN
            LogTag.LogLv.Info -> Log.INFO
            LogTag.LogLv.Debug -> Log.DEBUG
            LogTag.LogLv.Verbose -> Log.VERBOSE
        }
        val body = listOfNotNull(
            message,
            ex?.stackTraceToString()
        ).joinToString(" ")
        if (body.isBlank()) return
        val text = "$category: $body"
        var start = 0
        while (start < text.length) {
            val newline = text.indexOf('\n', start).let { if (it < 0) text.length else it }
            var end = start
            var bytes = 0
            do {
                while (end < newline) {
                    val c = text[end]
                    val pair = c.isHighSurrogate() && end + 1 < newline && text[end + 1].isLowSurrogate()
                    // JNI の modified UTF-8 では NUL は２バイト、サロゲート対は６バイト。
                    val size = when {
                        pair -> MODIFIED_UTF8_SURROGATE_PAIR_BYTES
                        c == '\u0000' -> 2
                        c <= '\u007f' -> 1
                        c <= '\u07ff' -> 2
                        else -> MODIFIED_UTF8_THREE_BYTE_CHAR
                    }
                    if (bytes + size > MAX_LOG_BYTES) break
                    bytes += size
                    end += if (pair) 2 else 1
                }
                print(priority, tag, text.substring(start, end))
                start = end
                bytes = 0
            } while (start < newline)
            start = newline + 1
        }
    }
}
