package dev.ponkotuapps.picTsumu.appAndroid

import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.TableController
import kotlinx.coroutines.flow.StateFlow
import java.lang.ref.WeakReference

/** Android の画像選択と表編集。Activity は操作時だけ弱参照を解決する。 */
internal class AndroidTableController(
    picTsumuController: PicTsumuController,
    private val viewModel: MainViewModel,
    private val repository: AndroidProjectRepository,
) : TableController(picTsumuController) {
    private val activity: StateFlow<WeakReference<MainActivity>?> get() = viewModel.activity

    override fun onChooseImage(x: Int, y: Int) {
        // A shared image does not need a picker, but OS launches require the current Activity.
        val current = activity.value?.get() ?: return
        viewModel.imageImportController.chooseImage(x, y) {
            if (current.hasFullImageAccess()) {
                current.galleryPicker.launch(imageAppChooser())
            } else {
                current.picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }

    override fun onLoadThumbnail(imageFile: String): ImageBitmap? = loadAndroidThumbnail(imageFile)

    @Composable
    override fun onImageDropTarget(x: Int, y: Int, color: Color): Modifier = Modifier

    override fun editStoredTable(
        cleanup: Boolean,
        saveUnchanged: Boolean,
        transform: ProjectTable.() -> ProjectTable,
    ): ProjectTable = repository.editStoredTable(cleanup, saveUnchanged, transform)

    override suspend fun reportCleanupWarnings(succeeded: Boolean) {
        repository.takeCleanupWarnings().forEach(picTsumuController.uiState::addCleanupWarning)
    }
}
