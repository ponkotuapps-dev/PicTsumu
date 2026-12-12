@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.archive

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** アーカイブのポータビリティと不正な ZIP の拒否を確認する。 */
internal class ArchiveIOTest : FreeSpec({
    "表の画像とレイアウトを持ち運び、出力設定は持ち込まない" {
        val root = Files.createTempDirectory("pictsumu-archive-test-").toFile()
        try {
            val image = root.resolve("image.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val output = ProjectTable.OutputSettings(
                nameTemplate = "private-name",
                format = ProjectTable.OutputFormat.JPEG,
                jpegQuality = 17,
                horizontalGap = 8
            )
            val table = ProjectTable(
                1,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        image.absolutePath,
                        sourceSize = ProjectTable.SourceSize(2, 3)
                    )
                ),
                emptyList(),
                output
            )
            val settings = ArchiveManifest.Settings(12, 13)
            val zip = root.resolve("table.zip")
            zip.outputStream().use { ArchiveIO.export(it, table, settings) }
            val expanded = root.resolve("unpacked").apply { mkdir() }
            val manifest = ArchiveIO.extract(zip, expanded)
            ArchiveIO.readDirectory(expanded) shouldBe manifest
            expanded.resolve("images/000000").readBytes().toList() shouldBe listOf<Byte>(1, 2, 3)
            val raw = expanded.resolve("manifest.json").readText()
            check(!raw.contains("private-name") && !raw.contains("jpegQuality"))
            val archivedSettings = kotlinx.serialization.json.Json.parseToJsonElement(raw)
                .let { it as kotlinx.serialization.json.JsonObject }.getValue(
                    "settings"
                ) as kotlinx.serialization.json.JsonObject
            archivedSettings.keys shouldBe setOf("emptyRowHeight", "emptyColumnWidth")
            val legacy = raw.replace(
                "\"settings\":{",
                "\"settings\":{\"language\":\"Japanese\",\"theme\":\"Dark\",\"sendUsageStatistics\":true," +
                    "\"defaultImage\":{},"
            )
            check(legacy != raw)
            expanded.resolve("manifest.json").writeText(legacy)
            ArchiveIO.readDirectory(expanded).settings shouldBe settings
            val destination = ProjectTable.OutputSettings(nameTemplate = "keep", jpegQuality = 88)
            val restored = manifest.toTable(destination) { expanded.resolve("images/$it").absolutePath }
            restored.validate()
            restored.output.nameTemplate shouldBe "keep"
            restored.output.jpegQuality shouldBe 88
            restored.output.horizontalGap shouldBe 8
            image.readBytes().toList() shouldBe listOf<Byte>(1, 2, 3)
        } finally { root.deleteRecursively() }
    }
    "画像のない ZIP を通常の解凍で展開しても読み込める" {
        val root = Files.createTempDirectory("pictsumu-empty-archive-").toFile()
        try {
            val settings = ArchiveManifest.Settings(0, 0)
            val zip = root.resolve("empty.zip")
            zip.outputStream().use { ArchiveIO.export(it, ProjectTable(0, 1, 1, emptyList(), emptyList()), settings) }
            val dir = root.resolve("standard-unzip").apply { mkdir() }
            java.util.zip.ZipFile(zip).use { archive ->
                archive.getInputStream(archive.getEntry("manifest.json")).use { input ->
                    dir.resolve("manifest.json").outputStream().use { input.copyTo(it) }
                }
            }
            ArchiveIO.readDirectory(dir).cells.isEmpty() shouldBe true
        } finally { root.deleteRecursively() }
    }
    "ZIP の不正なパスを拒否する" {
        val root = Files.createTempDirectory("pictsumu-archive-invalid-").toFile()
        try {
            val zip = root.resolve("invalid.zip")
            ZipOutputStream(zip.outputStream()).use { stream ->
                stream.putNextEntry(ZipEntry("../escape"))
                stream.write(1)
                stream.closeEntry()
            }
            val expanded = root.resolve("unpacked").apply { mkdir() }
            shouldThrowAny { ArchiveIO.extract(zip, expanded) }
            root.resolve("escape").exists() shouldBe false
        } finally { root.deleteRecursively() }
    }
    "画像欠落と不正な manifest を拒否する" {
        val root = Files.createTempDirectory("pictsumu-archive-limits-").toFile()
        try {
            val source = root.resolve("image").apply { writeText("image") }
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        source.absolutePath,
                        sourceSize = ProjectTable.SourceSize(1, 1)
                    )
                ),
                emptyList()
            )
            val settings = ArchiveManifest.Settings(0, 0)
            val zip = root.resolve("valid.zip")
            zip.outputStream().use { ArchiveIO.export(it, table, settings) }
            val dir = root.resolve("directory").apply { mkdir() }
            ArchiveIO.extract(zip, dir)
            check(dir.resolve("images/000000").delete())
            shouldThrowAny { ArchiveIO.readDirectory(dir) }
            val oversized = root.resolve("oversized.zip")
            ZipOutputStream(oversized.outputStream()).use { stream ->
                stream.putNextEntry(ZipEntry("manifest.json"))
                stream.write(ByteArray(1024 * 1024 + 1) { 32 })
                stream.closeEntry()
            }
            shouldThrowAny { ArchiveIO.extract(oversized, root.resolve("oversized").apply { mkdir() }) }
        } finally { root.deleteRecursively() }
    }
    "1 MiBを超えるmanifestと1000件を超える画像を往復する" {
        val root = Files.createTempDirectory("pictsumu-archive-large-").toFile()
        try {
            val count = 1100
            val cells = List(count) { i ->
                val source = root.resolve("image-$i").apply { writeText("image") }
                ProjectTable.Cell(0, i, source.absolutePath, warnings = listOf("a".repeat(1000)))
            }
            val table = ProjectTable(0, 1, count, cells, emptyList())
            val zip = root.resolve("large.zip")
            zip.outputStream().use { ArchiveIO.export(it, table, ArchiveManifest.Settings(0, 0)) }
            val dir = root.resolve("expanded").apply { mkdir() }
            val manifest = ArchiveIO.extract(zip, dir)
            (dir.resolve("manifest.json").length() > 1024 * 1024) shouldBe true
            manifest.rows shouldBe count
            manifest.cells.size shouldBe count
            dir.resolve("images").listFiles()?.size shouldBe count
            ArchiveIO.readDirectory(dir) shouldBe manifest
        } finally { root.deleteRecursively() }
    }
    "ZIP の重複エントリと CRC 不一致を拒否する" {
        val root = Files.createTempDirectory("pictsumu-archive-corrupt-").toFile()
        try {
            val source = root.resolve("image").apply { writeText("unique-image-bytes") }
            val table = ProjectTable(
                0,
                1,
                1,
                listOf(
                    ProjectTable.Cell(
                        0,
                        0,
                        source.absolutePath,
                        sourceSize = ProjectTable.SourceSize(1, 1)
                    )
                ),
                emptyList()
            )
            val settings = ArchiveManifest.Settings(0, 0)
            val original = root.resolve("original.zip")
            original.outputStream().use { ArchiveIO.export(it, table, settings) }
            val manifest = java.util.zip.ZipFile(
                original
            ).use { zip -> zip.getInputStream(zip.getEntry("manifest.json")).readBytes() }
            fun archive(file: java.io.File, extra: Boolean) {
                ZipOutputStream(file.outputStream()).use { stream ->
                    stream.putNextEntry(ZipEntry("manifest.json"))
                    stream.write(manifest)
                    stream.closeEntry()
                    val bytes = source.readBytes()
                    val crc = java.util.zip.CRC32().apply { update(bytes) }
                    val image = ZipEntry(
                        "images/000000"
                    ).apply {
                        method = ZipEntry.STORED
                        size = bytes.size.toLong()
                        this.crc = crc.value
                    }
                    stream.putNextEntry(image)
                    stream.write(bytes)
                    stream.closeEntry()
                    if (extra) {
                        stream.putNextEntry(
                            ZipEntry("images/000001")
                        )
                        stream.write(bytes)
                        stream.closeEntry()
                    }
                }
            }
            val corrupt = root.resolve("corrupt.zip")
            archive(corrupt, false)
            val originalBytes = corrupt.readBytes()
            val sequence = source.readBytes()
            val offset = originalBytes.indices.first { index ->
                index + sequence.size <= originalBytes.size &&
                    originalBytes.copyOfRange(index, index + sequence.size).contentEquals(sequence)
            }
            originalBytes[offset] = (originalBytes[offset].toInt() xor 1).toByte()
            corrupt.writeBytes(originalBytes)
            shouldThrowAny { ArchiveIO.extract(corrupt, root.resolve("crc").apply { mkdir() }) }
            val duplicate = root.resolve("duplicate.zip")
            archive(duplicate, true)
            val replaced = duplicate.readBytes().toString(Charsets.ISO_8859_1)
                .replace("images/000001", "images/000000").toByteArray(Charsets.ISO_8859_1)
            duplicate.writeBytes(replaced)
            shouldThrowAny { ArchiveIO.extract(duplicate, root.resolve("duplicate").apply { mkdir() }) }
        } finally { root.deleteRecursively() }
    }
})
