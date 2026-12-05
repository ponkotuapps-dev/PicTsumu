package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.common.stats.LogTag
import dev.ponkotuapps.picTsumu.common.stats.telemetry
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

private val recoveryLog = LogTag("AndroidCleanup")

/** 回収失敗をログと例外計測に渡し、UI に表示する対象と理由を返す。 */
internal fun recoveryWarning(file: File, failure: Throwable): Pair<String, String> {
    recoveryLog.e(failure)
    runCatching { telemetry.e(failure) }
    return file.path to (failure.message ?: failure.toString())
}

/** 画像領域の不存在は許容するが、リンク先を回収対象にはしない。 */
internal fun imageRecoveryDirectoryExists(images: File): Boolean {
    val path = images.toPath()
    if (Files.isSymbolicLink(path)) throw IOException("Image directory is a symbolic link")
    return !Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
}

/** アプリが作成した保存・プレビュー用の作業領域だけを回収し、失敗した対象と理由を返す。 */
internal fun recoverInterruptedWorkDirectories(cacheDir: File): List<Pair<String, String>> {
    val warnings = mutableListOf<Pair<String, String>>()
    val workName = Regex("(save|preview)-[0-9]+")
    val files = try {
        checkIoNotNull(cacheDir.listFiles()) { "Cannot list work directory" }
    } catch (failure: SecurityException) {
        warnings.add(recoveryWarning(cacheDir, failure))
        emptyArray()
    } catch (failure: IOException) {
        warnings.add(recoveryWarning(cacheDir, failure))
        emptyArray()
    }
    for (file in files) {
        if (!workName.matches(file.name) || !Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS)) continue
        try {
            Files.walkFileTree(
                file.toPath(),
                object : SimpleFileVisitor<Path>() {
                    override fun visitFile(path: Path, attrs: BasicFileAttributes): FileVisitResult {
                        Files.delete(path)
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(path: Path, error: IOException?): FileVisitResult {
                        if (error != null) throw error
                        Files.delete(path)
                        return FileVisitResult.CONTINUE
                    }
                },
            )
        } catch (failure: IOException) {
            warnings.add(recoveryWarning(file, failure))
        } catch (failure: SecurityException) {
            warnings.add(recoveryWarning(file, failure))
        }
    }
    return warnings
}
