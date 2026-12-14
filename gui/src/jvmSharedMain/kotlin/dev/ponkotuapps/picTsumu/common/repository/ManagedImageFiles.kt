package dev.ponkotuapps.picTsumu.common.repository

import dev.ponkotuapps.picTsumu.common.model.OutputName
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.util.checkIo
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.time.Clock

const val MAX_MANAGED_IMAGE_BYTES = 2L * 1024 * 1024 * 1024
private const val COPY_BUFFER_BYTES = 64 * 1024
private const val MAX_NAME_ATTEMPTS = 100_000

/** ストリームの所有権と永続化方法は呼出し側が管理する。 */
fun copyManagedImage(
    input: InputStream,
    output: OutputStream,
    maxBytes: Long,
    checkCancelled: () -> Unit,
    onBytesCopied: (Long) -> Unit,
): Long {
    require(maxBytes > 0)
    val buffer = ByteArray(COPY_BUFFER_BYTES)
    var count = 0L
    while (true) {
        checkCancelled()
        val read = input.read(buffer)
        if (read < 0) break
        checkIo(read != 0) { "Image read made no progress" }
        checkIo(count <= maxBytes - read) { "Image exceeds size limit" }
        output.write(buffer, 0, read)
        count += read
        onBytesCopied(count)
    }
    return count
}

/** 既存画像・以前の参照と衝突しない名前を、OS 固有の排他的作成処理で予約する。 */
fun <T : Any> reserveManagedImageName(
    excludedNames: Set<String>,
    exists: (String) -> Boolean,
    reserve: (String) -> T?,
): T {
    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    repeat(MAX_NAME_ATTEMPTS) {
        val name = OutputName.candidate("\${date}-\${time}-\${serial}", now) { candidate ->
            candidate in excludedNames || exists(candidate) || exists("$candidate.thum")
        }
        reserve(name)?.let { return it }
    }
    throw IOException("Cannot allocate a unique image name")
}

/** 不明なファイルや参照中の画像を回収候補に含めない。 */
class InterruptedImportRecovery(table: ProjectTable?) {
    private val hasCommittedProject = table != null
    private val retained = table?.references().orEmpty().flatMap { name ->
        val path = Paths.get(name).toAbsolutePath().normalize()
        listOf(path, path.resolveSibling(path.fileName.toString() + ".thum"))
    }.toSet()
    private val managed = Regex("[0-9]{8}-[0-9]{6}-[1-9][0-9]{0,5}(\\.thum)?")
    private val temporary = Regex("\\.import-.+\\.tmp")

    fun shouldRemove(path: Path): Boolean {
        val name = path.fileName.toString()
        return path.toAbsolutePath().normalize() !in retained &&
            (temporary.matches(name) || (hasCommittedProject && managed.matches(name)))
    }
}
