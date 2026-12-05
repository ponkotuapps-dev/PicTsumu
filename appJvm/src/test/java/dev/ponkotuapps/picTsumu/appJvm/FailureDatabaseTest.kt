@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appJvm

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.db.SaveFailure
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import org.koin.dsl.koinApplication
import java.nio.file.Files

internal class FailureDatabaseTest : FreeSpec({
    "failure history survives reopening and can be deleted" {
        val root = Files.createTempDirectory("pictsumu-failures-")
        try {
            val first = koinApplication { modules(desktopPrefModule(root, JvmLogPrinter())) }
            val db = first.koin.get<FailureDatabase>()
            (first.koin.get<FailureDatabase>() === db) shouldBe true
            val id = db.failures().insert(
                SaveFailure(timestampMillis = 123456789L, errorDetail = "Exception\n at test")
            )
            (id > 0L) shouldBe true
            db.close()
            first.close()

            val second = koinApplication { modules(desktopPrefModule(root, JvmLogPrinter())) }
            try {
                val reopened = second.koin.get<FailureDatabase>()
                reopened.failures().list() shouldBe listOf(SaveFailure(id, 123456789L, "Exception\n at test"))
                reopened.failures().delete(id)
                reopened.failures().list() shouldBe emptyList()
                reopened.close()
            } finally {
                second.close()
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }
})
