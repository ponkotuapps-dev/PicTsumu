package dev.ponkotuapps.picTsumu.common.util

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

interface DispatcherProvider {
    val main: CoroutineDispatcher
    val mainImmediate: CoroutineDispatcher
    val io: CoroutineDispatcher
}

class DispatcherProviderImpl : DispatcherProvider {
    // Note: cliJvm ではメインスレッドはイベントループを持っていないので
    // main, mainImmediate へのアクセスは失敗するだろう
    override val main = Dispatchers.Main
    override val mainImmediate = Dispatchers.Main.immediate
    override val io = Dispatchers.IO
}

val dispatcherProvider: DispatcherProvider
    get() = koin.get()
