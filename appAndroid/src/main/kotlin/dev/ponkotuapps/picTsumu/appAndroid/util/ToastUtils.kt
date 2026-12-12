package dev.ponkotuapps.picTsumu.appAndroid.util

import android.content.Context
import android.widget.Toast
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.util.EmptyScope
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.launch

private val log = LogTag("ShowToast")

fun Context.showToast(
    bLong: Boolean,
    message: CharSequence,
) = EmptyScope.launch(dispatcherProvider.mainImmediate) {
    try {
        Toast.makeText(
            this@showToast,
            message,
            when {
                bLong -> Toast.LENGTH_LONG
                else -> Toast.LENGTH_SHORT
            },
        ).show()
    } catch (ex: Throwable) {
        log.e(ex, "showToast failed. message=$message")
    }
}
