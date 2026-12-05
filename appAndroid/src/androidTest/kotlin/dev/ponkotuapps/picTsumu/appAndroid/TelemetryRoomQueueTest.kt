@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import dev.ponkotuapps.picTsumu.common.db.TelemetryDatabase
import dev.ponkotuapps.picTsumu.common.db.buildTelemetryDatabase
import dev.ponkotuapps.picTsumu.common.stats.PostHogEventQueue
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.channels.Channel
import java.util.UUID

internal class TelemetryRoomQueueTest : FreeSpec({
    "events persist across database reopen" {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "telemetry-test-${UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name).absolutePath
        try {
            val first = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(context, path))
            try {
                val queue = PostHogEventQueue(
                    "android-test",
                    first.events(),
                    notifyChannel = Channel(Channel.CONFLATED),
                    uncaughtErrorFile = context.cacheDir.resolve("$name.json")
                )
                queue.log("android-reopen").join()
                queue.close()
            } finally { first.close() }
            val second = buildTelemetryDatabase(Room.databaseBuilder<TelemetryDatabase>(context, path))
            try {
                val rows = second.events().oldest(10)
                rows.size shouldBe 1
                rows.single().json.decodeToString().contains("android-reopen") shouldBe true
            } finally { second.close() }
        } finally { context.deleteDatabase(name) }
    }
})
