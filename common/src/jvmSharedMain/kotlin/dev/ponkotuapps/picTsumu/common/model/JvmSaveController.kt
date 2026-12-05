package dev.ponkotuapps.picTsumu.common.model

import kotlinx.coroutines.CoroutineScope
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Android と Desktop が共用するファイルシステム操作。 */
abstract class JvmSaveController(
    parent: PicTsumuController,
    scope: CoroutineScope,
) : SaveController(parent, scope) {
    protected abstract val workDirectory: Path

    override fun onCheckSource(path: String): Boolean = File(path).let { it.isFile && it.canRead() }

    override fun onWorkSpaceBytes(): Long = availableSpace(workDirectory)

    override fun onDestinationSpaceBytes(directory: String): Long = availableSpace(
        resolveDestinationDirectory(directory)
    )

    override fun onDestinationNameExists(directory: String, name: String): Boolean =
        outputFolderType == OutputFolderType.Desktop && Files.exists(Paths.get(directory).resolve(name))

    override fun normalizeOutputFolder(folder: String?): String? = when (outputFolderType) {
        OutputFolderType.Android -> folder
        OutputFolderType.Desktop -> folder?.let { runCatching { Paths.get(it).toString() }.getOrNull() }
    }

    /** MediaStore の相対保存先と通常のファイルシステムパスを実際の容量検査先へ変換する。 */
    protected abstract fun resolveDestinationDirectory(directory: String): Path

    /** OS の容量取得 API の差はここだけに閉じ込める。 */
    protected open fun availableSpace(directory: Path): Long = Files.getFileStore(directory).usableSpace
}
