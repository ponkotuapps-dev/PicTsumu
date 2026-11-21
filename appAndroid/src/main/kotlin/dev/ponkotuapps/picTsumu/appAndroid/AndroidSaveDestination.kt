package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

/** A published output and the actual location reported by the platform. */
internal data class PublishedImage(val uri: Uri, val displayName: String, val relativePath: String)

/** 公開前の画像を回収できなかったことと、元の処理失敗を保持する。 */
internal class IncompleteImageCleanupException(location: String, failure: Throwable, cleanup: Throwable) :
    IOException("Could not remove incomplete image: $location", failure) {
    init { addSuppressed(cleanup) }
}

/** 保存失敗時の回収を試み、失敗した場合は削除対象と原因を報告する。 */
internal fun saveCleanupFailure(location: String, failure: Throwable, remove: () -> Int): Throwable {
    val cleanupFailure = try {
        if (remove() == 1) null else IOException("The incomplete image was not removed")
    } catch (cleanup: Exception) {
        cleanup
    }
    return if (cleanupFailure == null) failure else IncompleteImageCleanupException(location, failure, cleanupFailure)
}

/** 公開前後の保存先を確認し、公開後の実名を返す。 */
internal fun publishCheckedLocation(
    expected: String,
    query: () -> Pair<String, String?>,
    publish: () -> Unit,
): Pair<String, String> {
    fun checked(): Pair<String, String> {
        val (name, path) = query()
        if (path != expected) throw IOException("Unexpected output location: $path")
        return name to path
    }
    checked()
    publish()
    return checked()
}

internal val dev.ponkotuapps.picTsumu.common.ui.SavedOutput.uri: Uri get() = Uri.parse(location)

/** Publishes a completed internal file without replacing an existing image. */
internal class AndroidSaveDestination(
    private val context: Context,
) {

    companion object {
        fun validateFolder(folder: String) {
            require(validAndroidOutputFolder(folder)) { "Invalid output folder" }
        }

        private fun checkCancelled(cancelled: () -> Boolean) {
            if (cancelled()) throw java.util.concurrent.CancellationException("Cancelled")
        }

    }
    fun publish(
        input: InputStream,
        name: String,
        mime: String,
        folder: String,
        cancelled: () -> Boolean,
    ): PublishedImage {
        validateFolder(folder)
        require(
            name.isNotBlank() &&
                name.none { it == '/' || it == '\\' || it.code < 32 },
        )
        if (Build.VERSION.SDK_INT < 29) return publishLegacy(input, name, mime, folder, cancelled)
        val relative = when {
            folder.isEmpty() -> "${Environment.DIRECTORY_PICTURES}/"
            else -> "${Environment.DIRECTORY_PICTURES}/$folder/"
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, relative)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Cannot create image")
        try {
            resolver.openOutputStream(uri, "w")?.use { output ->
                copySaveOutput(input, output, cancelled)
            } ?: throw IOException("openOutputStream returns null. uri=$uri")
            checkCancelled(cancelled)
            val reported = publishCheckedLocation(relative, query = {
                resolver.query(
                    uri,
                    arrayOf(MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.RELATIVE_PATH),
                    null, null, null,
                )?.use { cursor ->
                    if (!cursor.moveToFirst()) throw IOException("Empty image query: $uri")
                    val actualName = cursor.getString(0) ?: throw IOException("Missing image name: $uri")
                    actualName to cursor.getString(1)
                } ?: throw IOException("resolver.query returns null. uri=$uri")
            }, publish = {
                checkCancelled(cancelled)
                val updated = resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null, null,
                )
                if (updated != 1) throw IOException("Cannot publish image")
            })
            return PublishedImage(uri, reported.first, reported.second)
        } catch (failure: Throwable) {
            throw saveCleanupFailure(uri.toString(), failure) { resolver.delete(uri, null, null) }
        }
    }

    @Suppress("DEPRECATION")
    private fun publishLegacy(
        input: InputStream,
        name: String,
        mime: String,
        folder: String,
        cancelled: () -> Boolean,
    ): PublishedImage {
        val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).canonicalFile
        val directory = if (folder.isEmpty()) pictures else File(pictures, folder).canonicalFile
        require(directory == pictures || directory.path.startsWith(pictures.path + File.separator))
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create output folder")
        val file = writeLegacyImage(directory, name, input, cancelled)
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
        return PublishedImage(Uri.fromFile(file), file.name, directory.absolutePath)
    }
}
