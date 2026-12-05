package dev.ponkotuapps.picTsumu.common.ui.save

import dev.ponkotuapps.picTsumu.common.model.ProjectTable

/** 保存タブからプラットフォームへ委譲する設定変更・描画・保存・検査のコールバック集合。 */
data class SaveScreenCallbacks(
    val onOutputNameChange: (String) -> Unit,
    val onOutputFolderChange: (String) -> Unit = {},
    val onOutputSettingsChange: (ProjectTable.OutputSettings) -> Unit,
    val onSave: () -> Unit,
    val onPreview: (Int, Int) -> Unit,
    val onCheckSource: (String) -> Boolean,
    val onWorkSpaceBytes: () -> Long,
    val onChooseDesktopOutputDirectory: () -> Unit = {},
    val onDestinationSpaceBytes: (String) -> Long,
    val onDestinationNameExists: (String, String) -> Boolean = { _, _ -> false },
)
