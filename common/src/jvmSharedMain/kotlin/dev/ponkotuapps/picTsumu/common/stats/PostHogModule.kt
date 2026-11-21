package dev.ponkotuapps.picTsumu.common.stats

import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.TelemetryEventDao
import okhttp3.OkHttpClient
import org.koin.dsl.module
import org.koin.dsl.onClose
import java.io.File
import java.util.UUID

/** Application-owned persistent storage and the transport used by the telemetry abstraction. */
fun postHogModule(
    directory: File,
    database: () -> TelemetryDatabase,
    optOut: () -> Boolean,
    senderFactory: () -> PostHogSender = { PostHogSenderJvm() },
) = module {
    single { OkHttpClient() }
    single { PostHogApi(get()) }
    single { database() } onClose { it?.close() }
    single<TelemetryEventDao> { get<TelemetryDatabase>().events() }
    single<PostHogSender> { senderFactory() }
    single {
        directory.mkdirs()
        val identityFile = directory.resolve("installation-id")
        val identity = synchronized(installationIdLock) {
            if (!identityFile.exists()) identityFile.writeText(UUID.randomUUID().toString())
            identityFile.readText().trim().also { require(it.isNotEmpty()) }
        }
        PostHogEventQueue(
            distinctId = identity,
            dao = get(),
            notifyChannel = get<PostHogSender>().notifyChannel,
            uncaughtErrorFile = directory.resolve("uncaught.json"),
        )
    }
    single<Telemetry> { PostHogTelemetry(get(), get(), optOut) }
}

private val installationIdLock = Any()
