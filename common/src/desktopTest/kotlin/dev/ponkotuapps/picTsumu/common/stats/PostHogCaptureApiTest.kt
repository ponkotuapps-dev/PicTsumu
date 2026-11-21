package dev.ponkotuapps.picTsumu.common.stats

import com.sun.net.httpserver.HttpServer
import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.db.TelemetryEventRow
import dev.ponkotuapps.picTsumu.common.db.TelemetryEventDao
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import java.nio.file.Files
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import io.kotest.core.spec.style.FreeSpec
import io.mockk.mockk
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds

private fun startTestKoin() = startKoin { modules(module { single<DispatcherProvider> { object : DispatcherProvider {
    override val main = Dispatchers.IO
    override val mainImmediate = Dispatchers.IO
    override val io = Dispatchers.IO
} } }) }

class PostHogCaptureApiTest : FreeSpec({
    "closing does not wait for a receiver after persistence" {
        val root = Files.createTempDirectory("telemetry-close-channel").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        val notification = Channel<Unit>()
        startTestKoin()
        try {
            val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = notification, uncaughtErrorFile = root.resolve("crash.json"))
            val job = queue.log("pending-notification")
            withTimeout(5.seconds) { while (db.events().oldest(1).isEmpty()) delay(10.milliseconds) }
            withTimeout(5.seconds) { async(Dispatchers.IO) { queue.close() }.await() }
            notification.cancel()
            job.cancelAndJoin()
        } finally {
            notification.cancel()
            stopKoin()
            db.close()
            root.deleteRecursively()
        }
    }
    "closing the queue sends a recently queued event without the lazy delay" {
        val root = Files.createTempDirectory("telemetry-close-flush").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        val emptyChecked = CompletableDeferred<Unit>()
        val received = CompletableDeferred<Unit>()
        val dao = object : TelemetryEventDao by db.events() {
            override suspend fun oldest(limit: Int): List<TelemetryEventRow> =
                db.events().oldest(limit).also { if (it.isEmpty()) emptyChecked.complete(Unit) }
        }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            val event = Json.parseToJsonElement(request.requestBody.bufferedReader().readText())
                .jsonObject.getValue("batch").jsonArray.single().jsonObject
            val id = event.getValue("uuid").jsonPrimitive.content
            val bytes = """{"results":{"$id":{"result":"ok"}}}""".toByteArray()
            request.sendResponseHeaders(200, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
            received.complete(Unit)
        }
        server.start()
        startTestKoin()
        try {
            val sender = PostHogSenderJvm(
                params = PostHogSenderParams(apiCallInterval = 0.seconds, lazyDuration = 30.seconds),
                api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}"),
                dao = dao,
            )
            try {
                withTimeout(5.seconds) { emptyChecked.await() }
                val queue = PostHogEventQueue("test-id", dao, notifyChannel = sender.notifyChannel, uncaughtErrorFile = root.resolve("crash.json"))
                queue.log("last-event")
                queue.close()
                withTimeout(5.seconds) { received.await(); sender.senderJob.join() }
                db.events().oldest(10).size shouldBe 0
            } finally {
                sender.notifyChannel.close()
                sender.senderJob.cancelAndJoin()
            }
        } finally {
            stopKoin()
            server.stop(0)
            db.close()
            root.deleteRecursively()
        }
    }
    "closing waits for an event accepted before its coroutine starts" {
        val root = Files.createTempDirectory("telemetry-close").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        val io = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val blocked = CountDownLatch(1)
        val release = CountDownLatch(1)
        startKoin { modules(module { single<DispatcherProvider> { object : DispatcherProvider {
            override val main = Dispatchers.IO
            override val mainImmediate = Dispatchers.IO
            override val io = io
        } } }) }
        try {
            val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = Channel(Channel.CONFLATED), uncaughtErrorFile = root.resolve("crash.json"))
            io.dispatch(EmptyCoroutineContext, Runnable { blocked.countDown(); release.await() })
            blocked.await()
            val job = queue.log("before-close")
            val close = async(Dispatchers.Default) { queue.close() }
            delay(100.milliseconds)
            release.countDown()
            withTimeout(5.seconds) { close.await(); job.join() }
            val rows = db.events().oldest(10)
            rows.size shouldBe 1
            rows.single().json.decodeToString().contains("before-close") shouldBe true
        } finally {
            release.countDown()
            stopKoin()
            io.close()
            db.close()
            root.deleteRecursively()
        }
    }
    "sender waits for permission before sending and resumes when permitted" {
        val root = Files.createTempDirectory("telemetry-gate").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        val waiting = CompletableDeferred<Unit>()
        val allowed = CompletableDeferred<Unit>()
        val dbReads = AtomicInteger()
        val senderDao = object : TelemetryEventDao by db.events() {
            override suspend fun oldest(limit: Int): List<TelemetryEventRow> {
                dbReads.incrementAndGet()
                return db.events().oldest(limit)
            }
        }
        val received = CompletableDeferred<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            val event = Json.parseToJsonElement(request.requestBody.bufferedReader().readText())
                .jsonObject.getValue("batch").jsonArray.single().jsonObject
            val id = event.getValue("uuid").jsonPrimitive.content
            received.complete(event.getValue("distinct_id").jsonPrimitive.content)
            val bytes = """{"results":{"$id":{"result":"ok"}}}""".toByteArray()
            request.sendResponseHeaders(200, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
        }
        server.start()
        startTestKoin()
        try {
            val event = PostHogEvent("test", UUID.randomUUID().toString(), "installation-id")
            db.events().insert(TelemetryEventRow(timestampMillis = System.currentTimeMillis(), uuid = event.uuid,
                json = Json.encodeToString(event).encodeToByteArray()))
            val sender = PostHogSenderJvm(
                params = PostHogSenderParams(apiCallInterval = 0.seconds),
                api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}"),
                dao = senderDao,
                awaitSend = { waiting.complete(Unit); allowed.await() },
            )
            try {
                withTimeout(5.seconds) { waiting.await() }
                sender.notifyChannel.trySend(Unit)
                delay(100.milliseconds)
                received.isCompleted shouldBe false
                dbReads.get() shouldBe 0
                db.events().oldest(10).size shouldBe 1
                allowed.complete(Unit)
                withTimeout(5.seconds) { received.await() } shouldBe "installation-id"
                withTimeout(5.seconds) { while (db.events().oldest(1).isNotEmpty()) delay(10.milliseconds) }
            } finally {
                sender.notifyChannel.close()
                sender.senderJob.cancelAndJoin()
            }
        } finally {
            stopKoin()
            server.stop(0)
            db.close()
            root.deleteRecursively()
        }
    }
    "sender rejects a lazy threshold at or above the fetch limit" {
        val root = Files.createTempDirectory("telemetry-config").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        startTestKoin()
        try {
            val api = mockk<PostHogApi>()
            val sender = PostHogSenderJvm(PostHogSenderParams(maxQueueFetch = 100, lazyThreshold = 100), api, db.events())
            try {
                withTimeout(5.seconds) { sender.senderJob.join() }
            } finally { sender.notifyChannel.close() }
        } finally { stopKoin(); db.close(); root.deleteRecursively() }
    }
    "lazy threshold uses fetched count before byte limit" {
        val root = Files.createTempDirectory("telemetry-lazy").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        val emptyChecked = CompletableDeferred<Unit>()
        val received = CompletableDeferred<Unit>()
        val dao = object : TelemetryEventDao by db.events() {
            override suspend fun oldest(limit: Int): List<TelemetryEventRow> =
                db.events().oldest(limit).also { if (it.isEmpty()) emptyChecked.complete(Unit) }
        }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            val batch = Json.parseToJsonElement(request.requestBody.bufferedReader().readText()).jsonObject.getValue("batch").jsonArray
            val id = batch.single().jsonObject.getValue("uuid").jsonPrimitive.content
            val bytes = """{"results":{"$id":{"result":"ok"}}}""".toByteArray()
            request.sendResponseHeaders(200, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
            received.complete(Unit)
        }
        server.start()
        startTestKoin()
        try {
            val api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}")
            val sender = PostHogSenderJvm(PostHogSenderParams(maxQueueFetch = 2, lazyThreshold = 1, maxJsonBytesPerRequest = 1), api, dao)
            try {
                withTimeout(5.seconds) { emptyChecked.await() }
                val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = sender.notifyChannel, uncaughtErrorFile = root.resolve("crash.json"))
                // Persist both before the sender sees a notification.
                val events = List(2) { PostHogEvent("test", UUID.randomUUID().toString(), "test-id") }
                for (event in events) {
                    dao.insert(TelemetryEventRow(timestampMillis = System.currentTimeMillis(), uuid = event.uuid,
                        json = Json.encodeToString(event).encodeToByteArray()))
                }
                sender.notifyChannel.send(Unit)
                withTimeout(5.seconds) { received.await() }
                queue.close()
            } finally {
                sender.notifyChannel.close()
                sender.senderJob.cancelAndJoin()
            }
        } finally { stopKoin(); server.stop(0); db.close(); root.deleteRecursively() }
    }
    "loading an uncaught exception deletes its file" {
        val root = Files.createTempDirectory("telemetry-load").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        startTestKoin()
        try {
            val file = root.resolve("crash.json")
            val writer = PostHogEventQueue("test-id", db.events(), notifyChannel = Channel(Channel.CONFLATED), uncaughtErrorFile = root.resolve("unused.json"))
            writer.saveUncaught(IllegalStateException("saved crash"), file = file)
            val timestamp = Json.parseToJsonElement(file.readText()).jsonObject.getValue("timestamp").jsonPrimitive.content
            writer.close()
            val reader = PostHogEventQueue("test-id", db.events(), notifyChannel = Channel(Channel.CONFLATED), uncaughtErrorFile = file)
            file.exists() shouldBe false
            withTimeout(5.seconds) {
                while (db.events().oldest(10).isEmpty()) delay(10.milliseconds)
            }
            val event = Json.parseToJsonElement(db.events().oldest(10).single().json.decodeToString()).jsonObject
            event.getValue("timestamp").jsonPrimitive.content shouldBe timestamp
            reader.close()
        } finally { stopKoin(); db.close(); root.deleteRecursively() }
    }
    "uncaught exception is written as JSON to the requested file" {
        val root = Files.createTempDirectory("telemetry-uncaught").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        startTestKoin()
        try {
            val defaultFile = root.resolve("default.json")
            val destination = root.resolve("nested/crash.json")
            val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = Channel(Channel.CONFLATED), uncaughtErrorFile = defaultFile)
            queue.saveUncaught(IllegalStateException("first"), file = destination, isCaught = false)
            queue.saveUncaught(IllegalArgumentException("second"), file = destination, isCaught = false)
            val saved = Json.parseToJsonElement(destination.readText()).jsonObject
            java.time.Instant.parse(saved.getValue("timestamp").jsonPrimitive.content)
            val exception = saved.getValue("properties").jsonObject.getValue("\$exception_list").jsonArray.single().jsonObject
            exception.getValue("value").jsonPrimitive.content shouldBe "second"
            exception.getValue("mechanism").jsonObject.getValue("handled").jsonPrimitive.content shouldBe "false"
            defaultFile.exists() shouldBe false
            destination.parentFile.listFiles()!!.map { it.name } shouldBe listOf("crash.json")
            queue.close()
        } finally { stopKoin(); db.close(); root.deleteRecursively() }
    }
    "large exceptions are stored and oversized events are rejected" {
        val root = Files.createTempDirectory("telemetry-size").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        startTestKoin()
        try {
            val notification = Channel<Unit>(Channel.CONFLATED)
            val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = notification, uncaughtErrorFile = root.resolve("crash.json"))
            queue.ex(IllegalStateException("x".repeat(80 * 1024))).join()
            queue.ex(IllegalStateException("x".repeat(1025 * 1024))).join()
            queue.close()
            val rows = db.events().oldest(10)
            rows.size shouldBe 1
            (rows.single().json.size > 64 * 1024) shouldBe true
        } finally { stopKoin(); db.close(); root.deleteRecursively() }
    }
    "stored JSON byte limit discards oldest rows" {
        val root = Files.createTempDirectory("telemetry-bytes").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        try {
            val dao = db.events()
            val now = System.currentTimeMillis()
            val first = TelemetryEventRow(timestampMillis = now, uuid = UUID.randomUUID().toString(), json = "あいう".encodeToByteArray())
            val second = TelemetryEventRow(timestampMillis = now, uuid = UUID.randomUUID().toString(), json = "えお".encodeToByteArray())
            dao.insertBounded(first, 0, 10, 10)
            dao.insertBounded(second, 0, 10, 10)
            dao.oldest(10).map { it.uuid } shouldBe listOf(second.uuid)
            dao.totalBytes() shouldBe 6L
        } finally { db.close(); root.deleteRecursively() }
    }
    "returns terminal UUIDs including dropped and exhausted events" {
        val ids = List(4) { UUID.randomUUID().toString() }
        var attempts = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            request.requestBody.close()
            attempts++
            if (attempts == 1) {
                val results = mapOf(ids[0] to mapOf("result" to "ok"), ids[1] to mapOf("result" to "warning"),
                    ids[2] to mapOf("result" to "drop"), ids[3] to mapOf("result" to "retry"))
                val body = Json.encodeToString(mapOf("results" to results)).toByteArray()
                request.sendResponseHeaders(200, body.size.toLong())
                request.responseBody.use { it.write(body) }
            } else {
                request.responseHeaders.add("Retry-After", "0")
                request.sendResponseHeaders(503, -1)
                request.close()
            }
        }
        server.start()
        try {
            val api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}")
            val result = api.capture(events = ids.map { PostHogEvent("test", it, "test-id") })
            result.toSet() shouldBe ids.toSet()
            attempts shouldBe 4
        } finally { server.stop(0) }
    }
    "stored events survive database reopen" {
        val root = Files.createTempDirectory("telemetry-reopen").toFile()
        val path = root.resolve("events.db").absolutePath
        startTestKoin()
        try {
            val first = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(path))
            val queue = PostHogEventQueue("test-id", first.events(), notifyChannel = Channel(Channel.CONFLATED), uncaughtErrorFile = java.io.File(path).parentFile.resolve("crash.json"))
            queue.log("reopen-event").join()
            queue.close()
            first.close()
            val second = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(path))
            try {
                val rows = second.events().oldest(10)
                rows.size shouldBe 1
                Json.parseToJsonElement(rows.single().json.decodeToString()).jsonObject.getValue("event").jsonPrimitive.content shouldBe "reopen-event"
            } finally { second.close() }
        } finally { stopKoin(); root.deleteRecursively() }
    }
    "bounded insertion and deletion retain newer rows" {
        val root = Files.createTempDirectory("telemetry-limits").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        try {
            val dao = db.events()
            val now = System.currentTimeMillis()
            fun row(time: Long) = TelemetryEventRow(timestampMillis = time, uuid = UUID.randomUUID().toString(), json = "{}".encodeToByteArray())
            dao.insertBounded(row(now - 100), now - 50, 3)
            repeat(4) { dao.insertBounded(row(now), now - 50, 3) }
            val batch = dao.oldest(2)
            batch.size shouldBe 2
            dao.oldest(10).size shouldBe 3
            val newestId = dao.insert(row(now - 10))
            dao.deleteThrough(batch.last().id)
            val remaining = dao.oldest(10)
            remaining.size shouldBe 2
            remaining.last().id shouldBe newestId
        } finally { db.close(); root.deleteRecursively() }
    }
    "sender transmits a backlog using the event limit" {
        val root = Files.createTempDirectory("telemetry-backlog").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        val batches = java.util.concurrent.atomic.AtomicInteger()
        val batchSizes = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            val batch = Json.parseToJsonElement(request.requestBody.bufferedReader().readText()).jsonObject.getValue("batch").jsonArray
            batchSizes.add(batch.size)
            val results = batch.associate { it.jsonObject.getValue("uuid").jsonPrimitive.content to mapOf("result" to "ok") }
            batches.incrementAndGet()
            val body = Json.encodeToString(mapOf("results" to results)).toByteArray()
            request.sendResponseHeaders(200, body.size.toLong())
            request.responseBody.use { it.write(body) }
        }
        server.start()
        startTestKoin()
        try {
            val notification = Channel<Unit>(Channel.CONFLATED)
            val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = notification, uncaughtErrorFile = root.resolve("crash.json"))
            repeat(81) { queue.log("event-$it").join() }
            queue.close()
            val api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}")
            val sender = PostHogSenderJvm(PostHogSenderParams(apiCallInterval = 0.seconds, maxQueueFetch = 8, lazyThreshold = 0), api, db.events())
            withTimeout(15.seconds) { while (db.events().oldest(1).isNotEmpty()) delay(10.milliseconds) }
            batches.get() shouldBe 11
            batchSizes.toList() shouldBe List(10) { 8 } + 1
            db.events().oldest(10).size shouldBe 0
            sender.notifyChannel.close()
            sender.senderJob.cancelAndJoin()
        } finally { stopKoin(); server.stop(0); db.close(); root.deleteRecursively() }
    }
    "sender transmits newly notified event" {
        var sent = false
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            val batch = Json.parseToJsonElement(request.requestBody.bufferedReader().readText()).jsonObject.getValue("batch").jsonArray
            val id = batch.single().jsonObject.getValue("uuid").jsonPrimitive.content
            val bytes = """{"results":{"$id":{"result":"ok"}}}""".toByteArray()
            sent = true
            request.sendResponseHeaders(200, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
        }
        server.start()
        startTestKoin()
        val root = Files.createTempDirectory("telemetry-test").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        try {
            val api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}")
            val sender = PostHogSenderJvm(PostHogSenderParams(apiCallInterval = 0.seconds, lazyDuration = 0.seconds), api, db.events())
            val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = sender.notifyChannel, uncaughtErrorFile = root.resolve("crash.json"))
            queue.log("test").join()
            withTimeout(10.seconds) { while (db.events().oldest(1).isNotEmpty()) delay(10.milliseconds) }
            sent shouldBe true
            queue.close()
            sender.senderJob.cancelAndJoin()
        } finally { db.close(); root.deleteRecursively(); stopKoin(); server.stop(0) }
    }
    "retries stop after the configured limit" {
        var attempts = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            attempts++
            request.responseHeaders.add("Retry-After", "0")
            request.sendResponseHeaders(503, -1)
            request.close()
        }
        server.start()
        try {
            val api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}")
            runBlocking { api.capture(events = listOf(PostHogEvent("test", UUID.randomUUID().toString(), "test-id"))) }
            attempts shouldBe 4
        } finally { server.stop(0) }
    }
    "queue closes after retaining the event and its cause once" {
        startTestKoin()
        val root = Files.createTempDirectory("telemetry-test").toFile()
        val db = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(root.resolve("events.db").absolutePath))
        try {
        val notification = Channel<Unit>(Channel.CONFLATED)
            val queue = PostHogEventQueue("test-id", db.events(), notifyChannel = notification, uncaughtErrorFile = root.resolve("crash.json"))
        val cause = IllegalArgumentException("cause")
        queue.ex(IllegalStateException("outer", cause)).join()
        queue.close()
        val event = Json.parseToJsonElement(db.events().oldest(10).single().json.decodeToString()).jsonObject
        event.getValue("event").jsonPrimitive.content shouldBe "\$exception"
        val exceptions = event.getValue("properties").jsonObject.getValue("\$exception_list").jsonArray
        exceptions.size shouldBe 2
        exceptions[0].jsonObject.getValue("value").jsonPrimitive.content shouldBe "outer"
        exceptions[1].jsonObject.getValue("value").jsonPrimitive.content shouldBe "cause"
        notification.receiveCatching()
        notification.receiveCatching().isClosed shouldBe true
        } finally { db.close(); root.deleteRecursively(); stopKoin() }
    }
    "capture v1 retries only the event requested by the server" {
        val bodies = mutableListOf<String>()
        val ids = mutableListOf<String>()
        val attempts = mutableListOf<String>()
        val headers = mutableListOf<String?>()
        val requestTimes = mutableListOf<Long>()
        val first = UUID.randomUUID().toString()
        val second = UUID.randomUUID().toString()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/i/v1/analytics/events") { request ->
            requestTimes.add(System.nanoTime())
            bodies.add(request.requestBody.bufferedReader().readText())
            ids.add(request.requestHeaders.getFirst("PostHog-Request-Id"))
            attempts.add(request.requestHeaders.getFirst("PostHog-Attempt"))
            headers.add(request.requestHeaders.getFirst("PostHog-Sdk-Info"))
            val body = if (bodies.size == 1) """{"results":{"$first":{"result":"ok"},"$second":{"result":"retry"}}}"""
                else """{"results":{"$second":{"result":"ok"}}}"""
            val bytes = body.toByteArray()
            if (bodies.size == 1) request.responseHeaders.add("Retry-After", "1")
            request.sendResponseHeaders(200, bytes.size.toLong())
            request.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val api = PostHogApi(OkHttpClient(), "phc_test", "http://127.0.0.1:${server.address.port}")
            val accepted = runBlocking { api.capture(events = listOf(
                PostHogEvent("first", first, "test-id"), PostHogEvent("second", second, "test-id"),
            )) }
            accepted.toSet() shouldBe setOf(first, second)
            bodies.size shouldBe 2
            ids.distinct().size shouldBe 1
            attempts shouldBe listOf("1", "2")
            headers shouldBe listOf("pictsumu/1", "pictsumu/1")
            (requestTimes[1] - requestTimes[0] >= 950_000_000L) shouldBe true
            val batch = Json.parseToJsonElement(bodies[1]).jsonObject.getValue("batch").jsonArray
            batch.size shouldBe 1
            batch[0].jsonObject.getValue("uuid").jsonPrimitive.content shouldBe second
        } finally { server.stop(0) }
    }
})
