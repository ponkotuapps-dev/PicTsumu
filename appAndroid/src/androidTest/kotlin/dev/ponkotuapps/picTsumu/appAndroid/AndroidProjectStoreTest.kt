@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.appAndroid

import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.runner.junit4.FreeSpec
import java.io.File
import java.io.IOException
import dev.ponkotuapps.picTsumu.common.model.ProjectTable as Table

internal class AndroidProjectStoreTest : FreeSpec({
    lateinit var directory: File
    beforeEach {
        directory = File(
            InstrumentationRegistry.getInstrumentation().targetContext.filesDir,
            "project-test-${System.nanoTime()}"
        )
        directory.mkdir() shouldBe true
    }
    afterEach { directory.deleteRecursively() shouldBe true }

    "表と全設定を保存し新しいストアから復元する" {
        val file = File(directory, "project.json")
        val store = AndroidProjectStore(file)
        store.load() shouldBe null
        val settings = Table.ImageSettings(
            quarterTurns = 1,
            flipHorizontal = true,
            crop = Table.Crop(0, 0, 4, 5),
            horizontalAlign = 1,
            verticalAlign = 2,
            scaleRatio = 3,
            backgroundArgb = 0x80112233,
            allowDownscale = false
        )
        val output = Table.OutputSettings(
            outer = Table.Padding(4, 3, 2, 1),
            horizontalGap = 5,
            verticalGap = 6,
            backgroundArgb = 0xff556677,
            sizeLimit = Table.SizeLimit(Table.LimitMode.AREA_FIXED, 1000),
            format = Table.OutputFormat.JPEG,
            jpegQuality = 81,
            nameTemplate = "画像_\${date}"
        )
        val table =
            Table(
                7,
                2,
                1,
                listOf(Table.Cell(0, 0, File(directory, "images/image-1").absolutePath, settings)),
                listOf(Table.Merge(0, 0, 1, 0, Table.Point(0, 0))),
                output
            )
        store.save(table)
        AndroidProjectStore(file).load() shouldBe table
        val updated = table.copy(revision = 8, output = output.copy(jpegQuality = 90))
        store.save(updated)
        AndroidProjectStore(file).load() shouldBe updated
        shouldThrow<IllegalArgumentException> { store.save(updated.copy(columns = 0)) }
        AndroidProjectStore(file).load() shouldBe updated
    }
    "旧画像 ID を安全なアプリ内絶対パスに読み替える" {
        val file = File(directory, "project.json")
        file.writeText(
            """{"version":1,"table":{"revision":0,"columns":1,"rows":1,"cells":[{"x":0,"y":0,""" +
                """"sourceId":"old-1"}],"merges":[]}}"""
        )
        val loaded = requireNotNull(AndroidProjectStore(file).load())
        loaded.cells.single().imageFile shouldBe File(directory, "images/old-1").absolutePath
        file.writeText(file.readText().replace("old-1", "../escape"))
        shouldThrow<IOException> { AndroidProjectStore(file).load() }
    }
    "未知フィールドは無視し既知フィールドの不正値は拒否する" {
        val file = File(directory, "project.json")
        file.writeText(
            """{"version":1,"futureRoot":true,"table":{"revision":0,"columns":1,"rows":1,"cells":[],""" +
                """"merges":[],"futureTable":123,"output":{"format":"WEBP","webpLossless":true,"webpQuality":85,""" +
                """"futureOption":"ignored"}}}"""
        )
        val store = AndroidProjectStore(file)
        store.load()?.output?.webpQuality shouldBe 85
        file.writeText(file.readText().replace("\"webpQuality\":85", "\"webpQuality\":101"))
        shouldThrow<IOException> { store.load() }
    }
    "破損・未知バージョン・サイズ超過を空表扱いしない" {
        val file = File(directory, "project.json")
        val store = AndroidProjectStore(file)
        file.writeText("{invalid")
        shouldThrow<IOException> { store.load() }
        file.writeText("{\"version\":2,\"table\":{}}")
        shouldThrow<IOException> { store.load() }
        file.outputStream().use { it.write(ByteArray(1024 * 1024 + 1)) }
        shouldThrow<IOException> { store.load() }
    }
})
