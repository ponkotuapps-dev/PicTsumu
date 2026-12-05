package dev.ponkotuapps.picTsumu.appAndroid

import android.graphics.BitmapFactory
import dev.ponkotuapps.picTsumu.common.repository.copyManagedImage
import dev.ponkotuapps.picTsumu.common.repository.reserveManagedImageName
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import java.io.File
import java.io.IOException
import java.io.InputStream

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
            val count = temporary.outputStream().use { output ->
                copyManagedImage(source, output, maxBytes, ::checkCancelled, onBytesCopied)
                    .also { output.fd.sync() }
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temporary.absolutePath, options)
            val mime = options.outMimeType
            checkCancelled()
            checkIo(
                options.outWidth > 0 && options.outHeight > 0 && mime in setOf("image/png", "image/jpeg", "image/webp")
            ) { "Unsupported or invalid image" }
            val target = reserveManagedImageName(
                excludedNames,
                exists = { File(directory, it).exists() },
                reserve = { name -> File(directory, name).takeIf { it.createNewFile() } },
            )
            published = target
            // The reserved name is private to this import until publication to the table.
            checkIo(temporary.renameTo(target)) { "Cannot finalize image copy" }
            return Imported(target, options.outWidth, options.outHeight, mime, count)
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
