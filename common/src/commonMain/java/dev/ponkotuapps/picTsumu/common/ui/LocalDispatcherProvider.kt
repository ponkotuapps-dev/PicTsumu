package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.runtime.staticCompositionLocalOf
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider

/** Compose uses the application's Koin binding; isolated UI tests can explicitly provide their own. */
val LocalDispatcherProvider = staticCompositionLocalOf<DispatcherProvider> { dispatcherProvider }
