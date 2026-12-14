package dev.ponkotuapps.picTsumu.common.util

import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

fun StringResource.resolve(vararg args: Any): String =
    runBlocking(dispatcherProvider.io) {
        getString(this@resolve, *args)
    }
