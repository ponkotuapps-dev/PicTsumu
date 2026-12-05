package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import java.nio.file.Path

/** Virtual-time dispatchers for test control, with real IO for actual child processes and pipes. */
@Suppress("InjectDispatcher")
internal class RendererTestDispatcherProvider(scheduler: TestCoroutineScheduler) : DispatcherProvider {
    override val main = StandardTestDispatcher(scheduler, "renderer-test-main")
    override val mainImmediate = main
    override val default = StandardTestDispatcher(scheduler, "renderer-test-default")

    // Process.waitFor and pipe reads can block; a single virtual worker cannot service both.
    override val io = Dispatchers.IO

    @OptIn(ExperimentalCoroutinesApi::class)
    override val unconfined = UnconfinedTestDispatcher(scheduler, "renderer-test-unconfined")
}

/** Standalone process integration fixture: no global DI or production default provider. */
internal fun testDesktopRender(
    executable: Path,
    windows: Boolean = System.getProperty("os.name").startsWith("Windows"),
    scheduler: TestCoroutineScheduler = TestCoroutineScheduler(),
): DesktopRender = DesktopRender(executable, windows, dispatchers = RendererTestDispatcherProvider(scheduler))
