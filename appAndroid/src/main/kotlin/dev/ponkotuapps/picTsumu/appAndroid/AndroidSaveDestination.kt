package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import dev.ponkotuapps.picTsumu.common.model.validAndroidOutputFolder
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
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
    } catch (@Suppress("TooGenericExceptionCaught") cleanup: Exception) {
        // Preserve the original error if the cleanup callback fails.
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
                name.none { it == '/' || it == '\\' || it < ' ' },
        )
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
        val uri = checkIoNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)) {
            "Cannot create image"
        }
        try {
            checkIoNotNull(resolver.openOutputStream(uri, "w")) {
                "openOutputStream returns null. uri=$uri"
            }.use { output -> copySaveOutput(input, output, cancelled) }
            checkCancelled(cancelled)
            val reported = publishCheckedLocation(relative, query = {
                checkIoNotNull(
                    resolver.query(
                        uri,
                        arrayOf(MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.RELATIVE_PATH),
                        null,
                        null,
                        null,
                    )
                ) { "resolver.query returns null. uri=$uri" }.use { cursor ->
                    checkIo(cursor.moveToFirst()) { "Empty image query: $uri" }
                    val actualName = checkIoNotNull(cursor.getString(0)) { "Missing image name: $uri" }
                    actualName to cursor.getString(1)
                }
            }, publish = {
                checkCancelled(cancelled)
                val updated = resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null,
                )
                checkIo(updated == 1) { "Cannot publish image" }
            })
            return PublishedImage(uri, reported.first, reported.second)
        } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
            // The pending image must be removed for any publication failure.
            throw saveCleanupFailure(uri.toString(), failure) { resolver.delete(uri, null, null) }
        }
    }
}
