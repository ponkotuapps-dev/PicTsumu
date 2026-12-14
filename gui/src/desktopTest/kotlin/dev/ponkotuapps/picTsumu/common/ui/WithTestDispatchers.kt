@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.ponkotuapps.picTsumu.common.test.testDispatchers

/** Standalone UI fragments use explicit test dispatchers, not the application Koin context. */
@Composable
internal fun WithTestDispatchers(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDispatcherProvider provides testDispatchers, content = content)
}
