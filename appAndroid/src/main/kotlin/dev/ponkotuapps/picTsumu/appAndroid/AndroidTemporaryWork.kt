package dev.ponkotuapps.picTsumu.appAndroid

import dev.ponkotuapps.picTsumu.appAndroid.engine.NativeBridge
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.CancellationException

/** 独立した回収を継続し、失敗をまとめて通知する。 */
internal fun runAndroidCleanupActions(actions: Iterable<() -> Unit>) {
    val failures = mutableListOf<Exception>()
    for (action in actions) {
        try {
            action()
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        } catch (ex: CancellationException) {
            throw ex
        } catch (@Suppress("TooGenericExceptionCaught") ex: Exception) {
            // Independent recovery actions report all failures and continue.
            failures.add(ex)
        }
    }
    throwCleanupFailures(failures)
}

/** Preserve the individual failures when reporting aggregate recovery errors. */
private fun throwCleanupFailures(failures: List<Exception>) {
    if (failures.isNotEmpty()) {
        throw IOException(failures.joinToString("\n") { it.message ?: it.toString() })
            .also { error -> failures.forEach(error::addSuppressed) }
    }
}

/** Count recognizable transient work without following links or counting source images. */
internal fun androidTemporaryWorkBytes(cache: File, project: File): Long {
    val names = Regex("(save|preview)-[0-9]+")
    val directories = (
        if (cache.isDirectory) {
            cache.listFiles()
                ?: throw IOException("Cannot list work directory")
        } else {
            emptyArray()
        }
        ).toList() +
        File(project, "images").let {
            if (Files.isDirectory(it.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                it.listFiles()?.toList()
                    ?: throw IOException("Cannot list image work")
            } else {
                emptyList()
            }
        }
    val renderNames = Regex("\\.pictsumu-render-[0-9]+-[0-9]+-[0-9]+\\.tmp")
    var total = 0L
    for (file in directories) {
        val path = file.toPath()
        if (!(
                names.matches(file.name) &&
                    file.parentFile == cache ||
                    renderNames.matches(file.name) &&
                    file.parentFile ==
                    File(project, "images")
                ) || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
        ) {
            continue
        }
        Files.walk(path).use { stream ->
            val iterator = stream.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (Files.isRegularFile(
                        entry,
                        LinkOption.NOFOLLOW_LINKS,
                    )
                ) {
                    total = Math.addExact(total, Files.size(entry))
                }
            }
        }
    }
    for (file in androidImportTemporaryFiles(project)) total = Math.addExact(total, Files.size(file.toPath()))
    return total
}

/** Rust owns the store markers and locks; never delete these directories directly. */
internal fun recoverAndroidThumbnailWork(project: File) {
    val images = File(project, "images")
    if (!Files.isDirectory(images.toPath(), LinkOption.NOFOLLOW_LINKS)) return
    val status = NativeBridge.recoverWork(images.absolutePath)
    if (status != 0) throw IOException("Cannot recover thumbnail work (renderer status $status)")
}

/** Caller must ensure no import is active and serialize with new imports. */
private fun importTemporaryDirectories(project: File) = listOf(
    File(project, "images") to Regex("\\.import-.+\\.tmp"),
    File(project, "thumbnail-work") to Regex("thumbnail-request-[0-9]+\\.json"),
)

private fun importTemporaryFiles(directory: File, name: Regex): List<File> {
    val path = directory.toPath()
    val attributes = try {
        Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    } catch (_: NoSuchFileException) {
        return emptyList()
    }
    return if (!attributes.isDirectory) {
        emptyList()
    } else {
        (directory.listFiles() ?: throw IOException("Cannot list import work: $directory")).filter {
            name.matches(it.name) && Files.isRegularFile(it.toPath(), LinkOption.NOFOLLOW_LINKS)
        }
    }
}

/** 中断した取込みの候補を列挙し、リンクや管理画像は含めない。 */
internal fun androidImportTemporaryFiles(project: File): List<File> =
    importTemporaryDirectories(project).flatMap { (directory, name) -> importTemporaryFiles(directory, name) }

/** 初期読込み時に残されたサムネイル要求のみを回収する。 */
internal fun clearAndroidThumbnailRequests(project: File) {
    val (directory, name) = importTemporaryDirectories(project)[1]
    runAndroidCleanupActions(
        importTemporaryFiles(directory, name).map { file ->
            {
                Files.deleteIfExists(file.toPath())
            }
        },
    )
}

/** フォルダーや個々のファイルの回収に失敗しても他の候補を処理する。 */
internal fun clearAndroidImportTemporaryFiles(
    project: File,
    delete: (Path) -> Unit = {
        Files.deleteIfExists(
            it,
        )
        Unit
    },
) {
    runAndroidCleanupActions(
        importTemporaryDirectories(project).map { (directory, name) ->
            {
                runAndroidCleanupActions(
                    importTemporaryFiles(directory, name).map { file ->
                        {
                            delete(file.toPath())
                        }
                    },
                )
            }
        },
    )
}
