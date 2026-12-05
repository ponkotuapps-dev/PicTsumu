package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing

/** Desktop の UI ディスパッチャーを Swing EDT に明示的に固定する。 */
@Suppress("InjectDispatcher")
internal class SwingDispatcherProvider : DispatcherProvider {
    override val main get() = Dispatchers.Swing
    override val mainImmediate get() = Dispatchers.Swing.immediate
    override val io: CoroutineDispatcher get() = Dispatchers.IO
    override val default: CoroutineDispatcher get() = Dispatchers.Default
    override val unconfined: CoroutineDispatcher get() = Dispatchers.Unconfined
}
