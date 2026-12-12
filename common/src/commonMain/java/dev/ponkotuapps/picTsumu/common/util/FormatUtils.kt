package dev.ponkotuapps.picTsumu.common.util

/** Format a signed integer with a comma every three digits, independent of locale. */
fun Long.toCommaString(): String {
    val source = toString()
    val start = if (source.startsWith('-')) 1 else 0
    return buildString {
        if (start == 1) append('-')
        for (i in start until source.length) {
            if (i > start && (source.length - i) % 3 == 0) append(',')
            append(source[i])
        }
    }
}

fun Int.toCommaString(): String = toLong().toCommaString()
