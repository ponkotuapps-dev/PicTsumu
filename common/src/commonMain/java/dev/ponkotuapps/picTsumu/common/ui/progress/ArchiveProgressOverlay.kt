package dev.ponkotuapps.picTsumu.common.ui.progress

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.exporting_archive
import dev.ponkotuapps.picTsumu.common.resources.importing_archive
import org.jetbrains.compose.resources.stringResource

/** アーカイブのインポート・エクスポート中の不定進捗を表示する。 */
@Composable
internal fun ArchiveProgressOverlay(
    kind: WindowProgressKind?,
) {
    if (kind != WindowProgressKind.ARCHIVE_IMPORT && kind != WindowProgressKind.ARCHIVE_EXPORT) return
    WindowProgressOverlay(
        title = stringResource(
            when (kind) {
                WindowProgressKind.ARCHIVE_IMPORT -> Res.string.importing_archive
                else -> Res.string.exporting_archive
            },
        ),
    ) { CircularProgressIndicator() }
}
