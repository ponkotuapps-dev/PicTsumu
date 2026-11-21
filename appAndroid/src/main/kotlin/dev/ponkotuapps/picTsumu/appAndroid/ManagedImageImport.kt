package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.io.InputStream
import dev.ponkotuapps.picTsumu.common.model.OutputName
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** Copies one selected stream to app-private persistent storage; caller owns the stream. */
internal object ManagedImageImport {
    data class Imported(val file: File, val width: Int, val height: Int, val mime: String, val bytes: Long)

    fun copy(source: InputStream, directory: File, maxBytes: Long,
        onBytesCopied: (Long) -> Unit = {}, onCleanupFailure: (File, Throwable) -> Unit = { _, _ -> },
        excludedNames: Set<String> = emptySet(), isCancelled: () -> Boolean = { false }): Imported {
        require(maxBytes > 0)
        fun checkCancelled() {
            if (Thread.currentThread().isInterrupted || isCancelled()) throw AndroidImportCancelledException()
        }
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create image directory")
        val temporary = File.createTempFile(".import-", ".tmp", directory)
        var published: File? = null
        try {
            var count = 0L
            temporary.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    checkCancelled()
                    val read = source.read(buffer)
                    if (read < 0) break
                    if (read == 0) throw IOException("Input stream made no progress")
                    if (count > maxBytes - read.toLong()) throw IOException("Image exceeds the size limit")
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
            if (options.outWidth <= 0 || options.outHeight <= 0 || mime !in setOf("image/png", "image/jpeg", "image/webp")) {
                throw IOException("Unsupported or invalid image")
            }
            val time = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            repeat(100_000) {
                val name = OutputName.candidate("\${date}-\${time}-\${serial}", time) { candidate ->
                    candidate in excludedNames || File(directory, candidate).exists() || File(directory, "$candidate.thum").exists()
                }
                val target = File(directory, name)
                if (!target.createNewFile()) return@repeat
                published = target
                // The reserved name is private to this import until publication to the table.
                if (!temporary.renameTo(target)) throw IOException("Cannot finalize image copy")
                return Imported(target, options.outWidth, options.outHeight, mime, count)
            }
            throw IOException("Cannot allocate a unique image name")
        } catch (error: Throwable) {
            published?.let { cleanupImportFile(it, onCleanupFailure) }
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
    } catch (failure: Exception) {
        onFailure(file, failure)
    }
}
