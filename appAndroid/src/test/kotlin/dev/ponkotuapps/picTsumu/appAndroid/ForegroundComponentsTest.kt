@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal class ForegroundComponentsTest : FreeSpec({
    "activities and services keep the process foreground while active" {
        val scope = CoroutineScope(SupervisorJob() + AndroidDispatcherProvider().default)
        try {
            val components = ForegroundComponents(scope, backgroundDelay = 200.milliseconds)
            val activity = Any()
            val replacement = Any()
            val service = Any()
            components.add(activity)
            withTimeout(2.seconds) { components.foreground.first { it } }
            components.add(activity)
            components.active.value.size shouldBe 1
            components.remove(activity)
            delay(30.milliseconds)
            components.add(replacement)
            delay(250.milliseconds)
            components.foreground.value shouldBe true
            components.add(service)
            components.remove(replacement)
            delay(250.milliseconds)
            components.foreground.value shouldBe true
            components.remove(service)
            withTimeout(2.seconds) { components.foreground.first { !it } }
            components.active.value shouldBe emptySet()
        } finally { scope.cancel() }
    }
})
