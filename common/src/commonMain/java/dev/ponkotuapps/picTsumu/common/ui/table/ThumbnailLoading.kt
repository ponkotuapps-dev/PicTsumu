package dev.ponkotuapps.picTsumu.common.ui.table

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** ファイル名をキーにサムネイルを非同期読み込みする。 */
@Composable
internal fun rememberThumbnail(imageFile: String, loader: (String) -> ImageBitmap?): ImageBitmap? {
    val currentLoader by rememberUpdatedState(loader)
    val bitmap by produceState<ImageBitmap?>(null, imageFile) {
        value = withContext(Dispatchers.IO) { loadThumbnailSafely(load = { currentLoader(imageFile) }) }
    }
    return bitmap
}
