package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.OperationError
import dev.ponkotuapps.picTsumu.common.ui.PicTsumuUiState
import dev.ponkotuapps.picTsumu.common.ui.QueueItemType
import dev.ponkotuapps.picTsumu.common.ui.SaveState
import dev.ponkotuapps.picTsumu.common.ui.replaceTableWhileBusy
import dev.ponkotuapps.picTsumu.common.util.dispatcherProvider
import kotlinx.coroutines.withContext
import java.io.File

/** プロジェクト読み込み・表編集・一時領域の管理を担当する。 */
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
                recordEx(ex)
                uiState.failInitialLoad(projectKey)
            }
        }
    }

    /** 保存・取込み中でなければ一時領域を測定し、指定時は安全に回収する。 */
    fun inspectTemporaryWork(clear: Boolean) {
        if (uiState.isNotLoaded || AndroidImportJob.state.value != null) return
        uiState.enqueueBusy(QueueItemType.CLEANUP, BusyReason.TEMPORARY_WORK) {
            try {
                val bytes = withContext(dispatcherProvider.io) {
                    synchronized(AndroidSaveJob) {
                        check(
                            AndroidSaveJob.state.value !is SaveState.Running &&
                                AndroidSaveJob.permissionRequest.value ==
                                null
                        ) { "A save is active" }
                        check(AndroidImportJob.state.value == null) { "An import is active" }
                        if (clear) {
                            runAndroidCleanupActions(
                                listOf(
                                    { repository.recoverInterruptedWork(cacheDir) },
                                    { clearAndroidImportTemporaryFiles(projectRoot) },
                                    { recoverAndroidThumbnailWork(projectRoot) },
                                ),
                            )
                        }
                        androidTemporaryWorkBytes(cacheDir, projectRoot)
                    }
                }
                uiState.temporaryWorkBytes = bytes
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                recordEx(ex)
                uiState.temporaryWorkError = ex.message ?: ex.toString()
            } finally {
                repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
            }
        }
    }

    /** 表の編集を直列実行し、結果または指定されたエラーを共有状態に反映する。 */
    internal fun editTable(
        error: OperationError,
        cleanup: Boolean = false,
        operation: AndroidProjectRepository.() -> ProjectTable,
    ) {
        if (uiState.isNotLoaded) return
        uiState.enqueueBusy(QueueItemType.EDIT, BusyReason.EDITING_TABLE) {
            try {
                val table = withContext(dispatcherProvider.io) { repository.operation() }
                uiState.replaceTableWhileBusy(table, BusyReason.EDITING_TABLE)
            } catch (@Suppress("TooGenericExceptionCaught") ex: Throwable) {
                // The queued operation owns the UI state and must report failures from its platform callbacks.
                recordEx(ex)
                uiState.operationError = error
            } finally {
                if (cleanup) repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
            }
        }
    }
}
