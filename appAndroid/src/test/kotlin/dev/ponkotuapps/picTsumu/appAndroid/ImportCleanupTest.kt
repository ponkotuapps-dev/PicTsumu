@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.nio.file.Files

internal class ImportCleanupTest : FreeSpec({
    "回収できたファイルと存在しないファイルは警告しない" {
        val directory = Files.createTempDirectory("import-cleanup").toFile()
        try {
            val file = directory.resolve("image").apply { writeText("test") }
            var failures = 0
            cleanupImportFile(file) { _, _ -> failures++ }
            cleanupImportFile(file) { _, _ -> failures++ }
            file.exists() shouldBe false
            failures shouldBe 0
        } finally {
            directory.deleteRecursively()
        }
    }
    "削除に失敗した対象と原因を知らせる" {
        val directory = Files.createTempDirectory("import-cleanup").toFile()
        try {
            val blocked = directory.resolve("blocked").apply {
                mkdir()
                resolve("child").writeText("test")
            }
            var reported: Pair<String, String?>? = null
            cleanupImportFile(blocked) { file, error -> reported = file.path to error.message }
            reported?.first shouldBe blocked.path
            reported?.second shouldBe "Cannot remove blocked"
            blocked.exists() shouldBe true
        } finally {
            directory.deleteRecursively()
        }
    }
})
