package dev.ponkotuapps.picTsumu.appAndroid

import android.app.Application
import android.net.Uri
import dev.ponkotuapps.picTsumu.common.archive.ArchiveIO
import dev.ponkotuapps.picTsumu.common.model.JvmAdvancedController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.stats.reportFailure
import dev.ponkotuapps.picTsumu.common.ui.BusyReason
import dev.ponkotuapps.picTsumu.common.ui.PendingArchive
import dev.ponkotuapps.picTsumu.common.util.checkIo
import dev.ponkotuapps.picTsumu.common.util.checkIoNotNull
import kotlinx.coroutines.flow.update
import java.io.File

private const val ARCHIVE_COPY_BUFFER_BYTES = 64 * 1024
private const val MAX_ARCHIVE_BYTES = 65L * 1024 * 1024 * 1024

/** Android の URI、MediaStore、プロジェクト永続化の境界。 */
internal class AndroidAdvancedController(
    parent: PicTsumuController,
    private val viewModel: MainViewModel,
    private val repository: AndroidProjectRepository,
    private val application: Application,
) : JvmAdvancedController(parent) {
    override val importRoot: java.nio.file.Path get() = application.cacheDir.toPath()
    override val importDirectoryPrefix = "archive-import-"

    override suspend fun embeddedHelpUri(): String =
        "file:///android_asset/help/index.html?la={lang}&theme={theme}"

    override fun chooseArchive() {
        val current: MainActivity = viewModel.activity.value?.get() ?: return
        if (!uiState.tryBeginBusy(BusyReason.PICKING_IMAGE)) return
        try {
            current.archivePicker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
        } catch (failure: Exception) {
            reportFailure(failure)
            uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
            viewModel.activityState.update { it.copy(activityError = failure.message ?: failure.toString()) }
        }
    }

    /** ZIP ピッカーの結果。取消時は予約だけを解除する。 */
    fun receiveArchivePickerResult(uri: Uri?) {
        if (uri != null) {
            prepareArchive(uri, fromPicker = true)
        } else {
            uiState.clearBusyReason(BusyReason.PICKING_IMAGE)
        }
    }

    /** URI を制限付きでコピーしてから展開する。 */
    fun prepareArchive(uri: Uri, fromPicker: Boolean = false) {
        prepareArchive(fromPicker) { directory ->
            val root = File(directory)
            val zip = File(root, "input.zip")
            copyArchive(uri, zip)
            val data = File(root, "data")
            check(data.mkdir()) { "Cannot create archive work directory" }
            ArchiveIO.extract(zip, data)
        }
    }

    override fun exportToDownloads(table: ProjectTable): String {
        val saved = exportAndroidArchive(application, table, preferences)
        return androidArchiveDisplayLocation(application, saved)
    }

    override fun restoreArchive(pending: PendingArchive, onCleared: (ProjectTable) -> Unit): ProjectTable =
        repository.restoreArchive(
            File(pending.directory, "data").toPath(),
            pending.manifest,
            pending.expected,
            onCleared,
        )

    override fun loadStoredTable(): ProjectTable = repository.load()

    override fun reportCleanupWarnings() {
        repository.takeCleanupWarnings().forEach(uiState::addCleanupWarning)
    }

    private fun copyArchive(uri: Uri, zip: File) {
        val source = checkIoNotNull(application.contentResolver.openInputStream(uri)) { "Cannot open archive" }
        source.use { input ->
            zip.outputStream().use { output ->
                val buffer = ByteArray(ARCHIVE_COPY_BUFFER_BYTES)
                var count = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    checkIo(n != 0) { "Archive read made no progress" }
                    count += n
                    checkIo(count <= MAX_ARCHIVE_BYTES) { "Archive is too large" }
                    output.write(buffer, 0, n)
                }
            }
        }
    }
}
