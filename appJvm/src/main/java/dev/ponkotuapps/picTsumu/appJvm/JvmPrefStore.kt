package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.pref.PrefStore
import dev.ponkotuapps.picTsumu.common.pref.PrefStoreFactory
import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.EmptyScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import kotlin.coroutines.cancellation.CancellationException

private const val MAX_PREFERENCE_NAME_BYTES = 180

typealias StoreMap = Map<String, String?>

internal class JvmPrefStore(
    private val file: Path,
    dispatcherProvider: DispatcherProvider,
) : PrefStore {
    companion object {
        private val log = LogTag("JvmPrefStore")

        /** 設定の保存処理の失敗を記録し、計測処理自体の失敗は無視する。 */
        private fun reportFailure(failure: Throwable) {
            log.e(failure)
            runCatching { telemetry.e(failure) }
        }
    }

    private data class SaveRequest(val map: StoreMap, val completion: CompletableFuture<Unit>? = null)

    private val lock = Any()

    private val state = MutableStateFlow(
        if (Files.exists(file)) {
            Json.decodeFromString<StoreMap>(Files.readString(file))
        } else {
            emptyMap()
        },
    )
    private val saveChannel = Channel<SaveRequest>(Channel.UNLIMITED)

    /** Called under lock so the channel preserves the same order as state changes. */
    private fun enqueue(map: Map<String, String?>, completion: CompletableFuture<Unit>? = null) {
        check(saveChannel.trySend(SaveRequest(map, completion)).isSuccess) { "Preference writer is unavailable" }
    }

    override fun update(
        block: PrefStore.PrefUpdater.() -> Unit,
    ) = synchronized(lock) {
        val next = state.value.toMutableMap()
        val updater = object : PrefStore.PrefUpdater {
            override fun set(key: String, value: String?) {
                if (value == null) next.remove(key) else next[key] = value
            }
        }
        updater.block()
        state.value = next.toMap().also { enqueue(it) }
    }

    override fun updateDurably(block: PrefStore.PrefUpdater.() -> Unit) = synchronized(lock) {
        val next = state.value.toMutableMap()
        block.invoke(
            object : PrefStore.PrefUpdater {
                override fun set(key: String, value: String?) {
                    if (value == null) next.remove(key) else next[key] = value
                }
            },
        )
        val snapshot = next.toMap()
        val completion = CompletableFuture<Unit>()
        enqueue(snapshot, completion)
        try {
            completion.get()
        } catch (failure: ExecutionException) {
            throw failure.cause ?: failure
        }
        state.value = snapshot
    }

    override fun clear() = synchronized(lock) {
        state.value = emptyMap<String, String?>().also { enqueue(it) }
    }

    override fun all(): StateFlow<Map<String, String?>> = state.asStateFlow()

    init {
        EmptyScope.launch(dispatcherProvider.io) {
            while (isActive) {
                val request: SaveRequest = try {
                    saveChannel.receive()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: ClosedReceiveChannelException) {
                    return@launch
                } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                    // A channel failure other than closure/cancellation is reported before trying again.
                    reportFailure(ex)
                    continue
                }
                try {
                    Files.createDirectories(file.parent)
                    val bytes = Json.encodeToString(request.map).encodeToByteArray()
                    val temporary = Files.createTempFile(file.parent, ".prefs-", ".tmp")
                    try {
                        FileChannel.open(temporary, StandardOpenOption.WRITE).use { channel ->
                            val buffer = ByteBuffer.wrap(bytes)
                            while (buffer.hasRemaining()) channel.write(buffer)
                            channel.force(true)
                        }
                        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    } finally {
                        Files.deleteIfExists(temporary)
                    }
                    request.completion?.complete(Unit)
                } catch (cancelled: CancellationException) {
                    request.completion?.completeExceptionally(cancelled)
                    throw cancelled
                } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                    // Complete the failed write without abandoning subsequent requests.
                    request.completion?.completeExceptionally(ex)
                    reportFailure(ex)
                }
            }
        }
    }
}

internal class JvmPrefStoreFactory(
    private val root: Path,
    private val dispatcherProvider: DispatcherProvider,
) : PrefStoreFactory {
    companion object {
        internal fun prefFileName(name: String): String {
            val bytes = name.toByteArray(Charsets.UTF_8)
            require(
                bytes.isNotEmpty() && bytes.size <= MAX_PREFERENCE_NAME_BYTES && bytes.toString(Charsets.UTF_8) == name,
            ) { "Invalid preference store name" }
            return "prefs-" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) + ".json"
        }
    }

    private val lock = Any()
    private val stores = mutableMapOf<Path, PrefStore>()
    override fun prefStore(storeName: String): PrefStore {
        val path = root.resolve(prefFileName(storeName))
        return synchronized(lock) {
            stores[path]
                ?: JvmPrefStore(path, dispatcherProvider).also { stores[path] = it }
        }
    }
}
