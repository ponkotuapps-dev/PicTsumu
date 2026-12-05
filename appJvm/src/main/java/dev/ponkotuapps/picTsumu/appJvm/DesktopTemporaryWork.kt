package dev.ponkotuapps.picTsumu.appJvm

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** 独立した回収処理をすべて実行し、失敗を呼び出し側へまとめて返す。 */
internal fun runDesktopCleanupActions(actions: Iterable<() -> Unit>) {
    val failures = mutableListOf<Exception>()
    for (action in actions) {
        try {
            action()
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        } catch (ex: java.util.concurrent.CancellationException) {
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

/** 回収失敗を集約し、独立した作業領域の回収を続ける。 */
internal fun recoverDesktopTemporaryWork(
    root: Path,
    recoverRender: (Path) -> Unit,
    recoverPreview: (Path) -> Unit,
    inspectOutput: (Path) -> Unit = {},
) {
    if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return
    val entries = Files.list(root).use { it.toList() }
    val failures = mutableListOf<Pair<Path, Exception>>()
    fun attempt(path: Path, block: (Path) -> Unit) {
        try {
            block(path)
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        } catch (ex: java.util.concurrent.CancellationException) {
            throw ex
        } catch (@Suppress("TooGenericExceptionCaught") ex: Exception) {
            // Recovery callbacks are independent; report each failure without skipping the remaining paths.
            failures.add(path to ex)
        }
    }
    if (entries.any { it.fileName.toString().startsWith(".pictsumu-render-") }) attempt(root, recoverRender)
    if (entries.any {
            it.fileName.toString().startsWith(".pictsumu-output-record-") && it.fileName.toString().endsWith(".json")
        }
    ) {
        attempt(root, inspectOutput)
    }
    entries.filter { it.fileName.toString().matches(Regex("\\.preview-[0-9]+")) }
        .filter { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }
        .forEach { attempt(it, recoverPreview) }
    if (failures.isNotEmpty()) {
        val summary = failures.joinToString("\n") { (path, ex) ->
            val detail = ex.message ?: ex.toString()
            if (detail.contains(path.toString())) detail else "$path: $detail"
        }
        throw IOException(summary).also { error -> failures.forEach { error.addSuppressed(it.second) } }
    }
}

/** Count recognizable work without following links or including managed source images. */
internal fun desktopTemporaryWorkBytes(root: Path): Long {
    if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return 0
    var total = 0L
    Files.newDirectoryStream(root).use { directories ->
        for (directory in directories) {
            val name = directory.fileName.toString()
            if (!(
                    name.matches(Regex("\\.preview-[0-9]+")) || (
                        name.startsWith(".pictsumu-render-") &&
                            name.endsWith(".tmp")
                        )
                    ) ||
                !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
            ) {
                continue
            }
            Files.walk(directory).use { stream ->
                val iterator = stream.iterator()
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    if (Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                        total =
                            Math.addExact(total, Files.size(entry))
                    }
                }
            }
        }
    }
    for (file in desktopImportTemporaryFiles(root)) total = Math.addExact(total, Files.size(file))
    return total
}

/** The caller must hold the exclusive input lease before deleting these files. */
internal fun desktopImportTemporaryFiles(root: Path): List<Path> {
    val images = root.resolve("images")
    if (!Files.isDirectory(images, LinkOption.NOFOLLOW_LINKS)) return emptyList()
    val result = mutableListOf<Path>()
    Files.newDirectoryStream(images).use { entries ->
        for (entry in entries) if (entry.fileName.toString().matches(Regex("\\.import-.+\\.tmp")) &&
            Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)
        ) {
            result.add(entry)
        }
    }
    return result
}

/** 排他入力ロックを保持した状態で、取込み途中ファイルを個別に回収する。 */
internal fun deleteDesktopImportTemporaryFiles(
    root: Path,
    delete: (Path) -> Unit = { Files.deleteIfExists(it) },
) {
    val actions = desktopImportTemporaryFiles(root).map { path ->
        {
            try {
                delete(path)
            } catch (ex: IOException) {
                throw IOException("$path: ${ex.message ?: ex}", ex)
            }
        }
    }
    runDesktopCleanupActions(actions)
}
