package dev.ponkotuapps.picTsumu.common.ui

import androidx.compose.ui.graphics.ImageBitmap
import dev.ponkotuapps.picTsumu.common.model.OutputFolderType
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable
import dev.ponkotuapps.picTsumu.common.model.SaveController
import dev.ponkotuapps.picTsumu.common.model.SaveJobRequest
import kotlinx.coroutines.flow.StateFlow

internal class TestSaveController(
    parent: PicTsumuController,
    override val outputFolderType: OutputFolderType,
    override val outputFolder: StateFlow<String?>,
    private val onOutputNameChange: (String) -> Unit,
    private val onOutputFolderChange: (String) -> Unit,
    private val onOutputSettingsChange: (ProjectTable.OutputSettings) -> Unit,
    private val onSave: () -> Unit,
    private val onPreview: (Int, Int) -> Unit,
    private val onCheckSource: (String) -> Boolean,
    private val onWorkSpaceBytes: () -> Long,
    private val onChooseDesktopOutputDirectory: () -> Unit,
    private val onDestinationSpaceBytes: (String) -> Long,
) : SaveController(parent, parent.dialogScope) {
    override fun onOutputNameChange(value: String) = onOutputNameChange.invoke(value)
    override fun onOutputFolderChange(value: String) = onOutputFolderChange.invoke(value)
    override fun onOutputSettingsChange(value: ProjectTable.OutputSettings) = onOutputSettingsChange.invoke(value)
    override fun onSave() = onSave.invoke()
    override fun onPreview(width: Int, height: Int) = onPreview.invoke(width, height)
    override fun onCheckSource(path: String): Boolean = onCheckSource.invoke(path)
    override fun onWorkSpaceBytes(): Long = onWorkSpaceBytes.invoke()
    override fun onChooseDesktopOutputDirectory() = onChooseDesktopOutputDirectory.invoke()
    override fun onDestinationSpaceBytes(directory: String): Long = onDestinationSpaceBytes.invoke(directory)
    override fun writeOutputSettings(table: ProjectTable) = error("Test uses explicit callbacks")
    override fun startSave(request: SaveJobRequest) = error("Test uses explicit callbacks")
    override suspend fun renderPreview(
        plan: (String, String) -> String
    ): ImageBitmap = error("Test uses explicit callbacks")
}
