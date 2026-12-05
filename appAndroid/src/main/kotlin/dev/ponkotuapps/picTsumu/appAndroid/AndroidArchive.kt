package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import dev.ponkotuapps.picTsumu.common.util.addCleanupFailure
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** Downloads に ZIP を書き、失敗した未完成ファイルを削除する。 */
internal fun exportAndroidArchive(context: Context, table: ProjectTable, preferences: AppPref): String {
    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    val basename = OutputName.candidate("PicTsumu-\${date}-\${time}", now, ".zip") { false }
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, basename)
        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = checkIoNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) {
        "Cannot create download"
    }
    try {
        val output = checkIoNotNull(resolver.openOutputStream(uri)) { "Cannot open download" }
        output.use { ArchiveIO.export(it, table, preferences.archiveSettings()) }
        val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        check(resolver.update(uri, published, null, null) == 1) { "Cannot publish download" }
        return uri.toString()
    } catch (@Suppress("TooGenericExceptionCaught") failure: Throwable) {
        // Publication must roll back the pending MediaStore entry on every failure.
        failure.addCleanupFailure {
            checkIo(resolver.delete(uri, null, null) == 1) { "Cannot delete incomplete download: $uri" }
        }
        throw failure
    }
}

/** 保存先 URI から利用者向けの名前を取得する。取得できない場合は URI を返す。 */
internal fun androidArchiveDisplayLocation(context: Context, location: String): String {
    if (!location.startsWith("content://")) return location
    return try {
        context.contentResolver.query(
            android.net.Uri.parse(location), arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null, null, null
        )
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.let {
                        "${Environment.DIRECTORY_DOWNLOADS}/$it"
                    }
                } else {
                    null
                }
            } ?: location
    } catch (_: Exception) { location }
}
