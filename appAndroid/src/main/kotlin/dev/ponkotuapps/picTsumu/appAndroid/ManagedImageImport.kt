package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.time.Clock

private const val COPY_BUFFER_BYTES = 64 * 1024
private const val MAX_NAME_ATTEMPTS = 100_000

/** Copies one selected stream to app-private persistent storage; caller owns the stream. */
internal object ManagedImageImport {
    data class Imported(val file: File, val width: Int, val height: Int, val mime: String, val bytes: Long)

    fun copy(
        source: InputStream,
        directory: File,
        maxBytes: Long,
        onBytesCopied: (Long) -> Unit = {},
        onCleanupFailure: (File, Throwable) -> Unit = { _, _ -> },
        excludedNames: Set<String> = emptySet(),
        isCancelled: () -> Boolean = { false }
    ): Imported {
        require(maxBytes > 0)
        fun checkCancelled() {
            if (Thread.currentThread().isInterrupted || isCancelled()) throw AndroidImportCancelledException()
        }
        checkIo(directory.isDirectory || directory.mkdirs()) { "Cannot create image directory" }
        val temporary = File.createTempFile(".import-", ".tmp", directory)
        var published: File? = null
        try {
            var count = 0L
            temporary.outputStream().use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    checkCancelled()
                    val read = source.read(buffer)
                    if (read < 0) break
                    checkIo(read != 0) { "Input stream made no progress" }
                    checkIo(count <= maxBytes - read.toLong()) { "Image exceeds the size limit" }
                    output.write(buffer, 0, read)
                    count += read
                    onBytesCopied(count)
                }
                output.fd.sync()
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temporary.absolutePath, options)
            val mime = options.outMimeType
            checkCancelled()
            checkIo(
                options.outWidth > 0 && options.outHeight > 0 && mime in setOf("image/png", "image/jpeg", "image/webp")
            ) { "Unsupported or invalid image" }
            val time = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            repeat(MAX_NAME_ATTEMPTS) {
                val name = OutputName.candidate("\${date}-\${time}-\${serial}", time) { candidate ->
                    candidate in excludedNames || File(directory, candidate).exists() || File(
                        directory,
                        "$candidate.thum"
                    ).exists()
                }
                val target = File(directory, name)
                if (!target.createNewFile()) return@repeat
                published = target
                // The reserved name is private to this import until publication to the table.
                checkIo(temporary.renameTo(target)) { "Cannot finalize image copy" }
                return Imported(target, options.outWidth, options.outHeight, mime, count)
            }
            throw IOException("Cannot allocate a unique image name")
        } catch (@Suppress("TooGenericExceptionCaught") error: Throwable) {
            // The import owns the staged file until publication, including callback failures.
            error.addCleanupFailure { published?.let { cleanupImportFile(it, onCleanupFailure) } }
            throw error
        } finally {
            cleanupImportFile(temporary, onCleanupFailure)
        }
    }
}

/** 不要になった取込みファイルの削除失敗を呼出し元へ知らせる。 */
internal fun cleanupImportFile(file: File, onFailure: (File, Throwable) -> Unit) {
    try {
        if (file.exists() && !file.delete()) throw IOException("Cannot remove ${file.name}")
    } catch (failure: IOException) {
        onFailure(file, failure)
    } catch (failure: SecurityException) {
        onFailure(file, failure)
    }
}
