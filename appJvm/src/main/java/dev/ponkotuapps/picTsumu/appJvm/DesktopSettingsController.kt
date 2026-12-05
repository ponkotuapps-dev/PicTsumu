package dev.ponkotuapps.picTsumu.appJvm

import androidx.compose.runtime.Composable
import dev.ponkotuapps.picTsumu.common.db.FailureDatabase
import dev.ponkotuapps.picTsumu.common.model.JvmSettingsController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_failed
import dev.ponkotuapps.picTsumu.common.resources.temporary_work_in_use
import dev.ponkotuapps.picTsumu.common.ui.settings.DesktopAppearanceSettings
import dev.ponkotuapps.picTsumu.common.util.runCleanupActions
import java.io.InputStream
import java.nio.file.Path

/** Desktop の外観・リソース・排他回収の境界。 */
internal class DesktopSettingsController(
    parent: PicTsumuController,
    private val root: Path,
    failureDatabase: () -> FailureDatabase,
    private val recoverTemporaryWork: () -> Unit,
    private val tryExclusive: (() -> Unit) -> Boolean,
    private val onError: (String) -> Unit,
) : JvmSettingsController(parent, failureDatabase) {
    @Composable
    override fun AppearanceSettings(enabled: Boolean) {
        DesktopAppearanceSettings(picTsumuController.preferences, enabled)
    }

    override fun openOssResource(source: OssSource): InputStream =
        requireNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream(source.fileName))

    override fun inspectWork(clear: Boolean, onDeferred: () -> Unit): Long {
        if (clear) {
            runCleanupActions(
                listOf(
                    recoverTemporaryWork,
                    {
                        if (desktopImportTemporaryFiles(root).isNotEmpty() &&
                            !tryExclusive { deleteDesktopImportTemporaryFiles(root) }
                        ) {
                            onDeferred()
                        }
                    },
                ),
            )
        }
        return desktopTemporaryWorkBytes(root)
    }

    override fun onTemporaryWorkDeferred() {
        onError(message(Res.string.temporary_work_in_use))
    }

    override fun onTemporaryWorkFailure(failure: Throwable, deferred: Boolean) {
        val failureMessage = message(Res.string.temporary_work_failed, failure.message ?: failure.toString())
        onError(if (deferred) "$failureMessage\n${message(Res.string.temporary_work_in_use)}" else failureMessage)
    }
}
