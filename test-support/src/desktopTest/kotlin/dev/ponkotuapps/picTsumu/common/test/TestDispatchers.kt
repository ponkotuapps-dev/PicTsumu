@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.test

import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import io.kotest.core.test.TestScope
import io.kotest.engine.coroutines.testScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/** Keep real concurrency without installing a process-global Koin instance in isolated tests. */
@Suppress("InjectDispatcher")
internal val testDispatchers: DispatcherProvider = object : DispatcherProvider {
    override val main get() = Dispatchers.Main
    override val mainImmediate get() = Dispatchers.Main.immediate
    override val io get() = Dispatchers.IO
    override val default get() = Dispatchers.Default
    override val unconfined get() = Dispatchers.Unconfined
}

/** Share one virtual clock across all injected dispatchers in a deterministic coroutine test. */
internal class CoroutineTestDispatcherProvider(scheduler: TestCoroutineScheduler) : DispatcherProvider {
    override val main = StandardTestDispatcher(scheduler, "test-main")

    // Test dispatchers have no actual EDT or Main.immediate distinction.
    override val mainImmediate = main
    override val io = StandardTestDispatcher(scheduler, "test-io")
    override val default = StandardTestDispatcher(scheduler, "test-default")

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val unconfined = UnconfinedTestDispatcher(scheduler, "test-unconfined")
}

/** Uses Kotest's per-test scheduler; requires coroutineTestScope = true. */
internal val TestScope.testDispatcherProvider: CoroutineTestDispatcherProvider
    get() = CoroutineTestDispatcherProvider(testScheduler)
