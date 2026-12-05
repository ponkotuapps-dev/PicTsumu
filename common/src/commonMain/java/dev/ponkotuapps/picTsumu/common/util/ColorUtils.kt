package dev.ponkotuapps.picTsumu.common.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

fun Color.enableAlpha(enabled: Boolean) =
    if (enabled) this else copy(alpha = 0.3f)

private const val ARGB_DIGITS = 8
private const val HEX_RADIX = 16
private const val ARGB_MASK = 0xffffffffL

internal fun parseArgbValue(value: String): Long? = value.takeIf {
    it.length == ARGB_DIGITS && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }
}?.toLongOrNull(HEX_RADIX)

internal fun parseArgb(value: String): Color? = parseArgbValue(value)?.let { Color(it.toInt()) }

internal fun Long.argbHex(): String = toString(HEX_RADIX).uppercase().padStart(ARGB_DIGITS, '0')

internal fun Color.argbHex(): String = (toArgb().toLong() and ARGB_MASK).argbHex()
