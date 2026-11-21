package dev.ponkotuapps.picTsumu.appAndroid.util

import androidx.core.net.toUri

fun String.toUriOrNull() = runCatching { toUri() }.getOrNull()
