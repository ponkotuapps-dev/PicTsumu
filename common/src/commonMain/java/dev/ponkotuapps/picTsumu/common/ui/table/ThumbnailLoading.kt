package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.ui.LocalDispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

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
} catch (@Suppress("TooGenericExceptionCaught") failure: Exception) {
    // The platform-supplied image loader can throw decoding or I/O failures.
    runCatching { report(failure) }
    null
}

/** ファイル名をキーにサムネイルを非同期読み込みする。 */
@Composable
internal fun rememberThumbnail(imageFile: String, loader: (String) -> ImageBitmap?): ImageBitmap? {
    val ioDispatcher = LocalDispatcherProvider.current.io
    val currentLoader by rememberUpdatedState(loader)
    val bitmap by produceState<ImageBitmap?>(null, imageFile, ioDispatcher) {
        value = withContext(ioDispatcher) { loadThumbnailSafely(load = { currentLoader(imageFile) }) }
    }
    return bitmap
}
