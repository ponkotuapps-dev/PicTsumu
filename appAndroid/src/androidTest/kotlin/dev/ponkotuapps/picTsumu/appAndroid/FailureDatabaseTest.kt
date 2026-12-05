@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.SaveFailure
import dev.ponkotuapps.picTsumu.common.util.koin
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import kotlinx.coroutines.runBlocking

internal class FailureDatabaseTest : FreeSpec({
    "failure database is supplied by Koin and supports persistence" {
        val db = koin.get<FailureDatabase>()
        (koin.get<FailureDatabase>() === db) shouldBe true
        runBlocking {
            val id = db.failures().insert(
                SaveFailure(timestampMillis = 123456789L, errorDetail = "Exception\n at test")
            )
            try {
                db.failures().list().any { it == SaveFailure(id, 123456789L, "Exception\n at test") } shouldBe true
            } finally {
                db.failures().delete(id)
            }
        }
    }
})
