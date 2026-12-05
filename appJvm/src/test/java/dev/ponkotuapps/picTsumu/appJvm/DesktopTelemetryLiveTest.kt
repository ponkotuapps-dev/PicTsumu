@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import androidx.room.Room
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.stats.PostHogTelemetry
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.stats.postHogModule
import io.kotest.core.spec.style.FreeSpec
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

/** Sends synthetic telemetry only when a probe ID is explicitly supplied. */
internal class DesktopTelemetryLiveTest : FreeSpec({
    "send synthetic event and exception through desktop DI" {
        val probeId = System.getenv("PICTSUMU_POSTHOG_PROBE")
        if (!probeId.isNullOrBlank()) {
            val root = Files.createTempDirectory("pictsumu-desktop-probe-")
            val data = root.resolve("telemetry")
            val app = startKoin {
                modules(
                    desktopPrefModule(root.resolve("preferences"), JvmLogPrinter()),
                    postHogModule(data.toFile(), {
                        Files.createDirectories(data)
                        buildTelemetryDatabase(
                            Room.databaseBuilder<TelemetryDatabase>(data.resolve("events.db").toString())
                        )
                    }, { !appPref.sendUsageStatistics.value }),
                )
            }
            try {
                val telemetry = app.koin.get<Telemetry>() as PostHogTelemetry
                telemetry.log("pictsumu_p5_probe", buildJsonObject { put("probe_id", probeId) })
                telemetry.e(IllegalStateException("pictsumu_p5_exception_desktop_$probeId"))
                telemetry.close()
                withTimeout(20.seconds) { telemetry.sender.senderJob.join() }
                println("P5 desktop probe distinct_id=${Files.readString(data.resolve("installation-id")).trim()}")
            } finally {
                stopKoin()
                root.toFile().deleteRecursively()
            }
        }
    }
})
