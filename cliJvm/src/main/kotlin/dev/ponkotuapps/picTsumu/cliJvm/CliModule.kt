package dev.ponkotuapps.picTsumu.cliJvm

import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.TelemetryEventDao
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.stats.PostHogApi
import dev.ponkotuapps.picTsumu.common.stats.PostHogEventQueue
import dev.ponkotuapps.picTsumu.common.stats.PostHogSender
import dev.ponkotuapps.picTsumu.common.stats.PostHogSenderJvm
import dev.ponkotuapps.picTsumu.common.stats.PostHogTelemetry
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.util.DispatcherProvider
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import org.koin.dsl.module
import org.koin.dsl.onClose
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.UUID

private fun cliDataDirectory(): Path {
    val windows = System.getProperty("os.name").startsWith("Windows")
    val base = if (windows) {
        System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
            ?: Path.of(System.getProperty("user.home"), "AppData", "Local").toString()
    } else {
        System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
            ?: Path.of(System.getProperty("user.home"), ".local", "share").toString()
    }
    return Path.of(base, "PicTsumu", "cli")
}

private fun installationId(directory: Path): String {
    Files.createDirectories(directory)
    val file = directory.resolve("installation-id")
    try {
        Files.writeString(file, UUID.randomUUID().toString(), StandardOpenOption.CREATE_NEW)
    } catch (_: FileAlreadyExistsException) {
    }
    return Files.readString(file).trim().also { require(it.isNotEmpty()) }
}

// Note: cliJvm ではメインスレッドはイベントループを持っていないので
// main, mainImmediate へのアクセスは失敗するだろう
@Suppress("InjectDispatcher")
class DispatcherProviderCli : DispatcherProvider {
    override val main get() = error("main thread has no event loop.")
    override val mainImmediate get() = error("main thread has no event loop.")
    override val io get() = Dispatchers.IO
    override val default get() = Dispatchers.Default
    override val unconfined get() = Dispatchers.Unconfined
}

internal fun cliModule(
    optOut: () -> Boolean,
    directory: Path = cliDataDirectory(),
) = module {
    single<DispatcherProvider> { DispatcherProviderCli() }
    single { OkHttpClient() } onClose { client ->
        client?.connectionPool?.evictAll()
        client?.dispatcher?.executorService?.shutdown()
    }
    single { PostHogApi(get()) }
    single<TelemetryDatabase> {
        Files.createDirectories(directory)
        buildTelemetryDatabase(
            Room.databaseBuilder<TelemetryDatabase>(
                directory.resolve("telemetry.db")
                    .toAbsolutePath().toString(),
            ),
            dispatchers = get(),
        )
    } onClose { it?.close() }
    single<TelemetryEventDao> { get<TelemetryDatabase>().events() }
    single<PostHogSender> { PostHogSenderJvm() }
    single {
        PostHogEventQueue(
            distinctId = installationId(directory),
            dao = get(),
            notifyChannel = get<PostHogSender>().notifyChannel,
            uncaughtErrorFile = directory.resolve("uncaught.json").toFile(),
        )
    }
    single<Telemetry> {
        PostHogTelemetry(
            sender = get(),
            queue = get(),
            optOut = optOut,
        )
    }
}
