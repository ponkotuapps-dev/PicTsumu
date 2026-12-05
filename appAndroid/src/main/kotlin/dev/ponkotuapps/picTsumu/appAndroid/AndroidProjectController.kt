package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.withContext
import java.io.File

/** プロジェクト読み込みと起動時の中断作業回収を担当する。 */
internal class AndroidProjectController(
    private val uiState: PicTsumuUiState,
    private val repository: AndroidProjectRepository,
    private val application: Application,
    private val projectRoot: File,
) {
    companion object {
        /** Accessed only by the shared serial queue. */
        private val recoveredDirectories = mutableSetOf<String>()
    }

    /** プレビューと一時作業に使うアプリのキャッシュ領域。 */
    private val cacheDir get() = application.cacheDir

    /** 同じプロジェクトを再読込みせず、初回だけ表の読込みと中断作業の回収をキューに投入する。 */
    fun load() {
        val projectKey = projectRoot.absolutePath
        uiState.enqueueLoad(projectKey) {
            uiState.beginLoading()
            try {
                val table = withContext(dispatcherProvider.io) {
                    val table = repository.load()
                    val root = projectRoot
                    val directory = root.canonicalPath
                    val hasCommittedProject =
                        File(root, "project.json").exists() || File(root, "project.json.bak").exists()
                    // A recreated Activity shares this queue with any earlier import. Do not
                    // run recovery again in this process, or while a save still owns inputs.
                    synchronized(AndroidSaveJob) {
                        if (directory !in recoveredDirectories &&
                            AndroidSaveJob.state.value !is SaveState.Running &&
                            AndroidSaveJob.permissionRequest.value == null
                        ) {
                            repository.recoverInterruptedImports(if (hasCommittedProject) table else null)
                            repository.recoverInterruptedWork(cacheDir)
                            repository.recoverThumbnailWork()
                            recoveredDirectories.add(directory)
                        }
                    }
                    table
                }
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
                uiState.completeInitialLoad(projectKey, table)
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                reportFailure(ex)
                uiState.failInitialLoad(projectKey)
            }
        }
    }
}
