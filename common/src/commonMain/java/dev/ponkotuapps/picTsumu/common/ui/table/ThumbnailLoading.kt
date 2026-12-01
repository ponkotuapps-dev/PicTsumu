package dev.ponkotuapps.picTsumu.common.ui.table

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import kotlinx.coroutines.CancellationException

private val thumbnailLog = LogTag("ThumbnailLoading")

/** 読込み失敗を記録して代替表示を使い、中止は呼び出し側に伝える。 */
internal fun <T> loadThumbnailSafely(
    load: () -> T?,
    report: (Throwable) -> Unit = { failure ->
        thumbnailLog.e(failure)
        runCatching { telemetry.e(failure) }
    },
): T? = try {
    load()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    runCatching { report(failure) }
    null
}
