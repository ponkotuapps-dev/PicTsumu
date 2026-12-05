package dev.ponkotuapps.picTsumu.common.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

fun Color.enableAlpha(enabled:Boolean) =
    if(enabled) this else copy(alpha=0.3f)

internal fun parseArgb(value: String): Color? = value.takeIf {
    it.length == 8 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
}?.toLongOrNull(16)?.let { Color(it.toInt()) }

internal fun Color.argbHex(): String = (toArgb().toLong() and 0xffffffffL).toString(16).uppercase().padStart(8, '0')
