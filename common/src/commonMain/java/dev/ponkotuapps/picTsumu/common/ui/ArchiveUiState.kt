package dev.ponkotuapps.picTsumu.common.ui

import dev.ponkotuapps.picTsumu.common.archive.ArchiveManifest
import dev.ponkotuapps.picTsumu.common.model.ProjectTable

/** 確認待ちの一時アーカイブと、その検証開始時の表。 */
data class PendingArchive(
    val directory: String,
    val manifest: ArchiveManifest,
    val expected: ProjectTable,
)

/** アーカイブ処理を監視する、プロセス単位の表示状態。 */
data class ArchiveUiState(
    val pending: PendingArchive? = null,
    val message: String? = null,
    val error: String? = null,
)
