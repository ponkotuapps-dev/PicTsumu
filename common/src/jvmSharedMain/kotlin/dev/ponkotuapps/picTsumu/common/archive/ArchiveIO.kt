package dev.ponkotuapps.picTsumu.common.archive

import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val ARCHIVE_IMAGE_NAME_DIGITS = 6
private const val COPY_BUFFER_BYTES = 64 * 1024

/** Android と JVM Desktop で共用する、逐次コピー方式の ZIP 入出力。 */
object ArchiveIO {
    private const val MANIFEST = "manifest.json"
    private const val MAX_MANIFEST_BYTES = 1024 * 1024
    private const val MAX_IMAGE_BYTES = 16L * 1024 * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 64L * 1024 * 1024 * 1024
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** ZIP を出力する。入力画像は変更せず、同じパスを参照するセルは同じデータを使う。 */
    fun export(output: OutputStream, table: ProjectTable, settings: ArchiveManifest.Settings) {
        val names = linkedMapOf<String, String>()
        val manifest = ArchiveManifest.fromTable(table, settings) { source ->
            names.getOrPut(source) { names.size.toString().padStart(ARCHIVE_IMAGE_NAME_DIGITS, '0') }
        }
        val encoded = json.encodeToString(ArchiveManifest.serializer(), manifest).toByteArray(Charsets.UTF_8)
        require(encoded.size <= MAX_MANIFEST_BYTES) { "Archive manifest is too large" }
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(encoded)
            zip.closeEntry()
            var total = 0L
            for ((source, name) in names) {
                zip.putNextEntry(ZipEntry("images/$name"))
                File(
                    source
                ).inputStream().use { total += copyBounded(it, zip, minOf(MAX_IMAGE_BYTES, MAX_TOTAL_BYTES - total)) }
                zip.closeEntry()
            }
        }
    }

    /** ZIP のエントリと表を検証し、空の作業ディレクトリへ画像を展開する。 */
    fun extract(input: File, directory: File): ArchiveManifest {
        require(directory.isDirectory && directory.list()?.isEmpty() == true) { "Extraction directory must be empty" }
        ZipFile(input).use { zip ->
            val entries = mutableMapOf<String, ZipEntry>()
            val iter = zip.entries()
            while (iter.hasMoreElements()) {
                val entry = iter.nextElement()
                require(
                    !entry.isDirectory && (entry.name == MANIFEST || entry.name.matches(Regex("images/[0-9]{6}")))
                ) {
                    "Invalid ZIP entry"
                }
                require(
                    entries.put(entry.name, entry) == null && entries.size <= ProjectTable.MAX_IMAGE_COUNT + 1
                ) { "Duplicate or excessive ZIP entries" }
            }
            val entry = requireNotNull(entries[MANIFEST]) { "Archive manifest is missing" }
            val bytes = zip.getInputStream(entry).use { readManifest(it) }
            verifyCrc(entry, bytes)
            val manifest = json.decodeFromString(ArchiveManifest.serializer(), decodeUtf8(bytes))
            manifest.validate()
            val names = manifest.cells.map { it.image }.toSet()
            require(
                entries.keys == names.map { "images/$it" }.toSet() + MANIFEST
            ) { "Archive image entries do not match manifest" }
            val imageDir = File(directory, "images")
            check(imageDir.mkdir()) { "Cannot create image directory" }
            var total = 0L
            for (name in names) {
                val imageEntry = entries.getValue("images/$name")
                val imageFile = File(imageDir, name)
                check(imageFile.createNewFile()) { "Duplicate output image" }
                val crc = CRC32()
                zip.getInputStream(imageEntry).use { source ->
                    imageFile.outputStream().use { dest ->
                        total += copyBounded(
                            source, dest,
                            minOf(
                                MAX_IMAGE_BYTES,
                                MAX_TOTAL_BYTES - total
                            ),
                            crc
                        )
                    }
                }
                require(imageEntry.crc == crc.value) { "Image CRC mismatch" }
            }
            File(directory, MANIFEST).writeBytes(bytes)
            return manifest
        }
    }

    /** 直接指定された展開先を検証する。リンク先をたどらず入力を変更しない。 */
    fun readDirectory(directory: File): ArchiveManifest {
        require(Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS)) { "Invalid archive directory" }
        val manifestFile = File(directory, MANIFEST)
        require(Files.isRegularFile(manifestFile.toPath(), LinkOption.NOFOLLOW_LINKS)) { "Archive manifest is missing" }
        val bytes = manifestFile.inputStream().use { readManifest(it) }
        val manifest = json.decodeFromString(ArchiveManifest.serializer(), decodeUtf8(bytes))
        manifest.validate()
        val imageDir = File(directory, "images")
        val names = manifest.cells.map { it.image }.toSet()
        if (names.isEmpty() && !Files.exists(imageDir.toPath(), LinkOption.NOFOLLOW_LINKS)) return manifest
        require(Files.isDirectory(imageDir.toPath(), LinkOption.NOFOLLOW_LINKS)) { "Image directory is missing" }
        require(imageDir.list()?.toSet() == names) { "Archive image entries do not match manifest" }
        var total = 0L
        for (name in names) {
            val path = File(imageDir, name).toPath()
            require(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) { "Archive image is missing" }
            val size = Files.size(path)
            require(size <= MAX_IMAGE_BYTES && size <= MAX_TOTAL_BYTES - total) { "Archive image size limit exceeded" }
            total += size
        }
        return manifest
    }

    private fun decodeUtf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()

    private fun readManifest(source: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        copyBounded(source, output, MAX_MANIFEST_BYTES.toLong())
        return output.toByteArray()
    }

    private fun verifyCrc(entry: ZipEntry, bytes: ByteArray) {
        val crc = CRC32().apply { update(bytes) }
        require(entry.crc == crc.value) { "Manifest CRC mismatch" }
    }

    private fun copyBounded(source: InputStream, dest: OutputStream, limit: Long, crc: CRC32? = null): Long {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var count = 0L
        while (true) {
            if (Thread.currentThread().isInterrupted) {
                throw java.io.InterruptedIOException(
                    "Archive operation interrupted"
                )
            }
            val read = source.read(buffer)
            if (read < 0) return count
            if (read == 0) continue
            require(read.toLong() <= limit - count) { "Archive image size limit exceeded" }
            dest.write(buffer, 0, read)
            crc?.update(buffer, 0, read)
            count += read
        }
    }
}
