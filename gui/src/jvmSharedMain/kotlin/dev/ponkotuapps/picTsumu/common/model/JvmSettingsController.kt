package dev.ponkotuapps.picTsumu.common.model

import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import kotlinx.coroutines.withContext
import java.io.InputStream

/** Android と Desktop が共有する OSS カタログ読込み。 */
abstract class JvmSettingsController(
    parent: PicTsumuController,
    failureDatabase: () -> FailureDatabase,
) : SettingsController(parent, failureDatabase) {
    protected enum class OssSource(val fileName: String) {
        Gradle("gradle-dependencies.json"),
        Rust("rust-dependencies.json"),
        Native("native-dependencies.json"),
    }

    override suspend fun loadOssInfo(): List<String> = withContext(picTsumuController.dispatchers.io) {
        OssSource.entries.map { source ->
            openOssResource(source).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    /** OS 固有のリソースから JSON のストリームを開く。 */
    protected abstract fun openOssResource(source: OssSource): InputStream
}
