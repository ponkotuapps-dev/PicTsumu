@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.db.TelemetryEventDao
import dev.ponkotuapps.picTsumu.common.pref.appPref
import dev.ponkotuapps.picTsumu.common.stats.Telemetry
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Only runs when a synthetic probe ID is explicitly supplied. */
internal class TelemetryLiveProbeTest : FreeSpec({
    "send synthetic event and exception through application DI" {
        val probeId = InstrumentationRegistry.getArguments().getString("pictsumuPosthogProbe")
        if (!probeId.isNullOrBlank()) {
            val previous = appPref.sendUsageStatistics.value
            try {
                appPref.sendUsageStatistics.set(true)
                ActivityScenario.launch(MainActivity::class.java).use {
                    val telemetry = koin.get<Telemetry>()
                    val dao = koin.get<TelemetryEventDao>()
                    telemetry.log("pictsumu_p5_probe", buildJsonObject { put("probe_id", probeId) })
                    telemetry.e(IllegalStateException("pictsumu_p5_exception_android_$probeId"))
                    withTimeout(15.seconds) {
                        while (dao.oldest(2000).count { row -> row.json.decodeToString().contains(probeId) } < 2) {
                            delay(50.milliseconds)
                        }
                    }
                    withTimeout(60.seconds) {
                        while (dao.oldest(2000).any { row -> row.json.decodeToString().contains(probeId) }) {
                            delay(100.milliseconds)
                        }
                    }
                }
            } finally {
                appPref.sendUsageStatistics.set(previous)
            }
        }
    }
})
