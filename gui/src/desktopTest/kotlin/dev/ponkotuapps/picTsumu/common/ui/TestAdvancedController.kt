package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.model.AdvancedController
import dev.ponkotuapps.picTsumu.common.model.PicTsumuController
import dev.ponkotuapps.picTsumu.common.model.ProjectTable

/** 特殊タブ UI の操作だけを検証するための境界。 */
internal class TestAdvancedController(
    parent: PicTsumuController,
    private val export: () -> Unit = {},
    private val importAction: () -> Unit = {},
    private val onEmbeddedHelpUri: () -> String = { "" },
) : AdvancedController(parent) {
    override fun onExport() = export()
    override fun onImport() = importAction()

    override suspend fun embeddedHelpUri() = onEmbeddedHelpUri()

    override fun chooseArchive() = error("UI test uses explicit callbacks")
    override fun exportToDownloads(table: ProjectTable): String = error("UI test uses explicit callbacks")
    override fun createImportDirectory(): String = error("UI test uses explicit callbacks")
    override fun deleteImportDirectory(directory: String) = error("UI test uses explicit callbacks")
    override fun restoreArchive(pending: PendingArchive, onCleared: (ProjectTable) -> Unit): ProjectTable =
        error("UI test uses explicit callbacks")
    override fun loadStoredTable(): ProjectTable = error("UI test uses explicit callbacks")
}
