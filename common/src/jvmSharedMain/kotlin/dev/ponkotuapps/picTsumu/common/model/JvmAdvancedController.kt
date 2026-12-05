package dev.ponkotuapps.picTsumu.common.model

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** JVM 系プラットフォームでの一時アーカイブの所有権とディレクトリ操作。 */
abstract class JvmAdvancedController(
    parent: PicTsumuController,
) : AdvancedController(parent) {
    protected abstract val importRoot: Path
    protected abstract val importDirectoryPrefix: String

    override fun createImportDirectory(): String {
        Files.createDirectories(importRoot)
        return Files.createTempDirectory(importRoot, importDirectoryPrefix).toAbsolutePath().toString()
    }

    override fun deleteImportDirectory(directory: String) {
        File(directory).deleteRecursively()
    }
}
