package dev.ponkotuapps.picTsumu.appAndroid

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.pref.AppPref
import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** Downloads に ZIP を書き、失敗した未完成ファイルを削除する。 */
internal fun exportAndroidArchive(context: Context, table: ProjectTable, preferences: AppPref): String {
    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    val basename = OutputName.candidate("PicTsumu-\${date}-\${time}", now, ".zip") { false }
    if (Build.VERSION.SDK_INT >= 29) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, basename)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Cannot create download")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("Cannot open download")
            output.use { ArchiveIO.export(it, table, preferences.archiveSettings()) }
            val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            check(resolver.update(uri, published, null, null) == 1) { "Cannot publish download" }
            return uri.toString()
        } catch (failure: Throwable) {
            try { if (resolver.delete(uri, null, null) != 1) throw IOException("Cannot delete incomplete download: $uri") } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
    @Suppress("DEPRECATION")
    val directory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    require(directory.isDirectory) { "Downloads directory does not exist" }
    for (attempt in 0 until 100_000) {
        val name = OutputName.candidate("PicTsumu-\${date}-\${time}", now, ".zip") { File(directory, it).exists() }
        val file = File(directory, name)
        val output = try { Files.newOutputStream(file.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE) }
        catch (_: FileAlreadyExistsException) { continue }
        try {
            output.use { ArchiveIO.export(it, table, preferences.archiveSettings()) }
            return file.absolutePath
        } catch (failure: Throwable) {
            try { Files.deleteIfExists(file.toPath()) } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }
    throw IOException("Cannot allocate archive name")
}

/** 保存先 URI から利用者向けの名前を取得する。取得できない場合は URI を返す。 */
internal fun androidArchiveDisplayLocation(context: Context, location: String): String {
    if (!location.startsWith("content://")) return location
    return try {
        context.contentResolver.query(android.net.Uri.parse(location), arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.let { "${Environment.DIRECTORY_DOWNLOADS}/$it" } else null
            } ?: location
    } catch (_: Exception) { location }
}
