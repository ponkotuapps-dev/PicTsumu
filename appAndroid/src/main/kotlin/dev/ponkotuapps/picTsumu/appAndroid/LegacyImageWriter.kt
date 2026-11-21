package dev.ponkotuapps.picTsumu.appAndroid

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.concurrent.CancellationException

/** 既存ファイルを上書きせず最終名で書き、失敗・中止時は未完成ファイルを削除する。 */
internal fun writeLegacyImage(directory: File, name: String, input: InputStream, cancelled: () -> Boolean): File {
    val extension = name.substringAfterLast('.', "")
    val base = if (extension.isEmpty()) name else name.dropLast(extension.length + 1)
    for (index in 0..100_000) {
        if (cancelled()) throw CancellationException("Cancelled")
        val candidate = base + (if (index == 0) "" else " ($index)") + (if (extension.isEmpty()) "" else ".$extension")
        val file = File(directory, candidate)
        val stream = try {
            Files.newOutputStream(file.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        } catch (_: FileAlreadyExistsException) {
            continue
        }
        try {
            stream.use { copySaveOutput(input, it, cancelled) }
            if (cancelled()) throw CancellationException("Cancelled")
            return file
        } catch (failure: Throwable) {
            throw saveCleanupFailure(file.absolutePath, failure) {
                if (Files.deleteIfExists(file.toPath())) 1 else 0
            }
        }
    }
    throw IOException("No available output filename")
}
