package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry

private val log = LogTag("MainViewModel")

/** 操作の例外をログと例外計測に渡す。 */
internal fun recordEx(ex: Throwable, message: String? = null) {
    log.e(ex, message)
    runCatching { telemetry.e(ex) }
}
