package dev.ponkotuapps.picTsumu.appAndroid.engine

/** Synchronous calls must run off the Android main thread. */
object NativeBridge {

    interface Events {
        fun onProgress(row: Long, total: Long)
        fun onWarning(message: String)
        fun onLog(message: String)
        fun onError(message: String)
    }

    interface ThumbnailEvents : Events {
        fun onThumbnailResult(sourceWidth: Long, sourceHeight: Long, thumbnailWidth: Long, thumbnailHeight: Long)
    }

    interface TextBoundsEvents : Events {
        fun onTextBoundsResult(
            left: Long,
            top: Long,
            right: Long,
            bottom: Long,
            lineHeight: Long,
            lastBaseLine: Long,
            lineStarts: IntArray,
            lineEnds: LongArray
        )
    }

    @JvmStatic external fun textBounds(requestPath: String, handle: Long, events: TextBoundsEvents): Int

    /** Recover abandoned renderer work, retaining active and unrecognized stores. */
    @JvmStatic external fun recoverWork(directory: String): Int

    @JvmStatic external fun thumbnail(requestPath: String, handle: Long, events: ThumbnailEvents): Int

    @JvmStatic external fun createCancelHandle(): Long

    @JvmStatic external fun cancelHandle(handle: Long): Int

    @JvmStatic external fun releaseCancelHandle(handle: Long): Int

    @JvmStatic external fun render(requestPath: String, handle: Long, events: Events): Int
    init { System.loadLibrary("pictsumu_jni") }
}
