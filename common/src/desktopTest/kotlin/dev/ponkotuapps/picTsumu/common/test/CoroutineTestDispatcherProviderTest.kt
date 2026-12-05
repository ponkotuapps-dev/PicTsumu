@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.test

import io.kotest.core.spec.style.FreeSpec
import io.kotest.engine.coroutines.testScheduler
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
internal class CoroutineTestDispatcherProviderTest : FreeSpec({
    coroutineTestScope = true

    "全ディスパッチャーがKotestの仮想時計を共有する" {
        val provider = testDispatcherProvider
        val start = testScheduler.currentTime
        val dispatchers = listOf(
            provider.main,
            provider.mainImmediate,
            provider.io,
            provider.default,
            provider.unconfined,
        )
        for (dispatcher in dispatchers) {
            dispatcher.scheduler shouldBe testScheduler
            withContext(dispatcher) { delay(1.hours) }
        }
        (testScheduler.currentTime - start) shouldBe 5.hours.inWholeMilliseconds
    }
})
