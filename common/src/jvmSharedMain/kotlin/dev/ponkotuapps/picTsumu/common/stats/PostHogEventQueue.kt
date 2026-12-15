package dev.ponkotuapps.picTsumu.common.stats

import dev.ponkotuapps.picTsumu.common.db.TelemetryEventDao
import dev.ponkotuapps.picTsumu.common.db.TelemetryEventRow
import dev.ponkotuapps.picTsumu.common.util.EmptyScope
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import dev.ponkotuapps.picTsumu.common.util.encodeJson
import dev.ponkotuapps.picTsumu.common.util.jsonObject
import dev.ponkotuapps.picTsumu.common.util.string
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.util.*
import java.util.concurrent.CancellationException
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private const val MAX_EVENT_BYTES = 1024 * 1024
private const val EVENT_RETENTION_MS = 7L * 24 * 60 * 60 * 1000
private const val MAX_QUEUED_EVENTS = 2000

// Only releasePackage supplies this resource. Never infer a map from the current
// OS or version: two rebuilds can assign different names to the same method.
private val releaseSymbols = runCatching {
    PostHogEventQueue::class.java.getResourceAsStream("/pictsumu-build.properties")?.use { stream ->
        Properties().apply { load(stream) }
    }
}.getOrNull()

/**
 * log(...) や ex(...) でイベントを受取り、内部キュー(Channel)に蓄える。
 * - 送信は PostHogTransmitterJvm などが行う
 */
@OptIn(ExperimentalAtomicApi::class)
class PostHogEventQueue(
    private val distinctId: String,
    private val dao: TelemetryEventDao,
    private val sessionId: String? = null,
    private val windowId: String? = null,
    // イベント保存またはcloseで更新される
    private val notifyChannel: Channel<Unit>,
    // Uncaught例外を保存するファイル
    private val uncaughtErrorFile: File,
    private val symbols: Properties? = releaseSymbols,
) : AutoCloseable {
    companion object {
        private val log = LogTag("PostHogEventQueue")

        fun JsonObjectBuilder.putStringIfNotNull(key: String, value: String?) {
            put(key, JsonPrimitive(value ?: return))
        }

        // A unique ID for this event. Use a UUIDv7. See event UUIDs.
        private fun generateEventUUID(): String {
            return UUID.randomUUID().toString()
        }
    }

    private val mutex = Mutex()
    private val sendClosed = AtomicBoolean(false)
    private val pendingLock = Any()
    private val pendingWrites = mutableSetOf<CompletableDeferred<Unit>>()

    /** 同期的な AutoCloseable 境界からは保存済みになるまで待つ。 */
    override fun close() = runBlocking { closeSuspending() }

    /** 受付済みイベントの永続化を待ち、送信通知を閉じる。スレッドを占有しない。 */
    suspend fun closeSuspending() {
        val acceptedJobs = synchronized(pendingLock) {
            sendClosed.compareAndSet(
                expectedValue = false,
                newValue = true,
            )
            pendingWrites.toList()
        }
        try {
            acceptedJobs.joinAll()
            mutex.withLock {
                notifyChannel.close()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
            // Telemetry workers must isolate DAO/channel or callback failures after cancellation is handled.
            log.e(ex, "notifyChannel.close() failed.")
        }
    }

    private suspend fun enqueueSuspend(
        event: String,
        properties: JsonObject? = null,
        options: JsonObject? = null,
        timestamp: String = Instant.now().toString(),
        persisted: CompletableDeferred<Unit>,
    ) {
        try {
            val item = PostHogEvent(
                event = event,
                uuid = generateEventUUID(),
                distinctId = distinctId,
                sessionId = sessionId,
                windowId = windowId,
                options = options,
                timestamp = timestamp,
                properties = buildJsonObject {
                    properties?.entries?.forEach { (k, v) -> put(k, v) }
                    putStringIfNotNull($$"$session_id", sessionId)
                    putStringIfNotNull($$"$window_id", windowId)
                },
            )
            val json = item.encodeJson().encodeToByteArray()
            if (json.size > MAX_EVENT_BYTES) {
                log.w("Telemetry event exceeds size limit")
                return
            }
            withContext(dispatcherProvider.io) {
                mutex.withLock {
                    val now = System.currentTimeMillis()
                    dao.insertBounded(
                        TelemetryEventRow(
                            timestampMillis = now,
                            uuid = item.uuid,
                            json = json,
                        ),
                        now - EVENT_RETENTION_MS,
                        MAX_QUEUED_EVENTS,
                    )
                }
                persisted.complete(Unit)
                try {
                    notifyChannel.send(Unit)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                    // Telemetry workers must isolate DAO/channel or callback failures after cancellation is handled.
                    log.e(ex)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
            // Telemetry workers must isolate DAO/channel or callback failures after cancellation is handled.
            log.e(ex)
        } finally {
            persisted.complete(Unit)
        }
    }

    private fun enqueue(
        event: String,
        properties: JsonObject? = null,
        options: JsonObject? = null,
        timestamp: String = Instant.now().toString(),
    ): Job = synchronized(pendingLock) {
        if (sendClosed.load()) return@synchronized Job().apply { complete() }
        val persisted = CompletableDeferred<Unit>()
        val job = EmptyScope.launch(dispatcherProvider.io, start = CoroutineStart.LAZY) {
            enqueueSuspend(
                event = event,
                properties = properties,
                options = options,
                timestamp = timestamp,
                persisted = persisted,
            )
        }
        pendingWrites.add(persisted)
        persisted.invokeOnCompletion { synchronized(pendingLock) { pendingWrites.remove(persisted) } }
        job.invokeOnCompletion { persisted.complete(Unit) }
        job.start()
        job
    }

    // --------------------------------------------------------
    // イベントログ計測

    fun log(
        event: String,
        properties: JsonObject? = null,
        options: JsonObject? = null,
    ) = enqueue(
        event = event,
        properties = properties,
        options = options,
    )

    // --------------------------------------------------------
    // 例外計測

    /**
     * JsonArrayBuilder に StackTraceElement 1個の情報を追加する
     */
    private fun JsonArrayBuilder.addTraceElement(element: StackTraceElement) = add(
        buildJsonObject {
            put("platform", JsonPrimitive("java"))
            putStringIfNotNull("map_id", symbols?.getProperty("map_id"))
            putStringIfNotNull("filename", element.fileName)
            putStringIfNotNull("module", element.className)
            putStringIfNotNull("function", element.methodName)
            if (element.lineNumber >= 0) put("lineno", JsonPrimitive(element.lineNumber))
            // 難読化後はパッケージ名で判別できないため、外部ライブラリも含める。
            put("in_app", JsonPrimitive(true))
        },
    )

    /**
     *  Array<StackTraceElement> を "frames" 用のJsonArray にする
     */
    fun Array<out StackTraceElement>.toFrames(): JsonArray = buildJsonArray {
        for (element in this@toFrames.reversed()) {
            addTraceElement(element)
        }
    }

    /**
     * JsonArrayBuilder に Throuable 1個分の情報を追加する
     */
    fun JsonArrayBuilder.addThrowable(
        ex: Throwable,
        isCaught: Boolean?,
    ) = add(
        buildJsonObject {
            putStringIfNotNull("type", ex::class.qualifiedName ?: "Unknown")
            putStringIfNotNull("value", ex.message.orEmpty())
            put(
                "stacktrace",
                buildJsonObject {
                    put("type", JsonPrimitive("raw"))
                    put("frames", ex.stackTrace.orEmpty().toFrames())
                },
            )
            put(
                "mechanism",
                buildJsonObject {
                    put("type", JsonPrimitive(if (isCaught == null) "chained" else "generic"))
                    put("synthetic", JsonPrimitive(false))
                    if (isCaught != null) {
                        put("handled", JsonPrimitive(isCaught))
                    }
                },
            )
        },
    )

    /**
     * 例外自身とそのcauseを循環チェック付きで辿る
     */
    fun Throwable.causeSequence(): Sequence<Pair<Int, Throwable>> = sequence {
        val visited = Collections.newSetFromMap(
            // equals() ではなく参照同一性（===）で循環を検出
            IdentityHashMap<Throwable, Boolean>(),
        )
        var index = 0
        var current: Throwable? = this@causeSequence
        while (current != null && visited.add(current)) {
            yield(index to current)
            current = current.cause
            ++index
        }
    }

    /**
     * 例外をJsonObject に変換
     */
    fun Throwable.toProperties(
        // Uncaughtハンドラから呼ばれたらfalseを指定する
        isCaught: Boolean = true,
        extra: JsonObject? = null,
    ) = buildJsonObject {
        extra?.entries?.forEach { (k, v) -> put(k, v) }
        putStringIfNotNull("pictsumu_target", symbols?.getProperty("target"))
        put(
            $$"$exception_list",
            buildJsonArray {
                causeSequence().forEach { (i, cause) ->
                    addThrowable(
                        ex = cause,
                        isCaught = when (i) {
                            0 -> isCaught
                            // cause 部分はisCaughtを指定しない
                            else -> null
                        },
                    )
                }
            },
        )
    }

    /**
     * 例外をキューに追加する
     */
    fun ex(
        ex: Throwable,
        extra: JsonObject? = null,
        // Uncaughtハンドラから呼ばれたらfalseを指定する
        isCaught: Boolean = true,
    ) = enqueue(
        event = $$"$exception",
        properties = ex.toProperties(isCaught, extra),
    )

    /**
     * Uncaught例外をファイルに保存する
     */
    fun saveUncaught(
        ex: Throwable,
        file: File = uncaughtErrorFile,
        isCaught: Boolean = false,
        extra: JsonObject? = null,
    ) {
        val data = buildJsonObject {
            put(
                "timestamp",
                JsonPrimitive(Instant.now().toString()),
            )
            put(
                "properties",
                ex.toProperties(isCaught, extra),
            )
        }
        try {
            file.absoluteFile.parentFile?.mkdirs()
            FileOutputStream(file).use { output ->
                output.write(data.toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
        } catch (ex: java.io.IOException) {
            log.e(ex, "Failed to save uncaught exception")
        } catch (ex: SecurityException) {
            log.e(ex, "Failed to save uncaught exception")
        }
    }

    /**
     * ファイルから例外情報を読めたらキューに追加するの
     */
    private fun loadUncaught(
        file: File = uncaughtErrorFile,
    ) {
        val data = try {
            runCatching {
                Json.parseToJsonElement(file.readText()) as? JsonObject
            }.getOrNull()
        } finally {
            if (file.exists() && !file.delete()) log.w("Failed to delete uncaught exception file")
        }
        data?.let { eventData ->
            val timestamp = eventData.string("timestamp")
            val properties = eventData.jsonObject("properties")
            if (timestamp != null && properties != null) {
                enqueue(
                    event = $$"$exception",
                    properties = properties,
                    timestamp = timestamp,
                )
            }
        }
    }

    init {
        loadUncaught()
    }
}
