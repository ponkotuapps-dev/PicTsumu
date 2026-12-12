package dev.ponkotuapps.picTsumu.appAndroid.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import java.util.concurrent.CancellationException

private val log = LogTag("UriUtils")

internal fun String.toUriOrNull() = runCatching { toUri() }.getOrNull()

/**
 * レシーバのURIを外部アプリで表示する。
 * 開けなかった場合トーストでエラー通知する。
 */
/** Delegate web navigation to the OS rather than choosing a browser package. */
internal fun Uri.openExternalBrowser(context: Context) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, this)
                .addCategory(Intent.CATEGORY_BROWSABLE),
        )
    } catch (ex: Throwable) {
        if (ex is CancellationException) throw ex
        log.e(ex)
        context.showToast(true, "can't open browser. uri=$this")
    }
}
