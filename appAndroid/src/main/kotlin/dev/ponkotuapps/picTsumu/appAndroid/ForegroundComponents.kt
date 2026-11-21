package dev.ponkotuapps.picTsumu.appAndroid

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Started activities and services that have successfully entered the foreground. */
@OptIn(FlowPreview::class)
internal class ForegroundComponents(
    scope: CoroutineScope,
    backgroundDelay: Duration = 1.seconds,
) {
    private val mutableActive = MutableStateFlow<Set<Any>>(emptySet())
    val active = mutableActive.asStateFlow()
    val foreground = active
        .map { it.isNotEmpty() }
        .distinctUntilChanged()
        .debounce { if (it) Duration.ZERO else backgroundDelay }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    fun add(component: Any) { mutableActive.update { it + component } }
    fun remove(component: Any) { mutableActive.update { it - component } }
}
