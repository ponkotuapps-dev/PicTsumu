package dev.ponkotuapps.picTsumu.appAndroid.engine

import dev.ponkotuapps.picTsumu.appAndroid.AndroidImportCancelledException
import dev.ponkotuapps.picTsumu.common.model.RENDERER_CANCELLED
import dev.ponkotuapps.picTsumu.common.model.ThumbnailResult
import dev.ponkotuapps.picTsumu.common.util.checkIo
import java.io.IOException

/** Synchronous JNI adapter; caller must execute it off the main thread. */
object AndroidThumbnail {
    fun generate(requestPath: String, handle: Long, events: NativeBridge.Events): ThumbnailResult {
        var result: ThumbnailResult? = null
        val callback = object : NativeBridge.ThumbnailEvents, NativeBridge.Events by events {
            override fun onThumbnailResult(
                sourceWidth: Long,
                sourceHeight: Long,
                thumbnailWidth: Long,
                thumbnailHeight: Long
            ) {
                check(result == null) { "duplicate thumbnail result" }
                result = ThumbnailResult(sourceWidth, sourceHeight, thumbnailWidth, thumbnailHeight)
            }
        }
        require(handle > 0) { "Invalid cancellation handle" }
        val status = NativeBridge.thumbnail(requestPath, handle, callback)
        if (status == RENDERER_CANCELLED) throw AndroidImportCancelledException()
        checkIo(status == 0) { "Thumbnail generation failed ($status)" }
        return result ?: throw IOException("Missing thumbnail result")
    }
}
