package dev.ponkotuapps.picTsumu.common.ui.advanced

import androidx.compose.runtime.Composable
import dev.ponkotuapps.picTsumu.common.resources.Res
import dev.ponkotuapps.picTsumu.common.resources.archive_export
import dev.ponkotuapps.picTsumu.common.resources.archive_export_description
import dev.ponkotuapps.picTsumu.common.resources.archive_import
import dev.ponkotuapps.picTsumu.common.resources.archive_import_description
import dev.ponkotuapps.picTsumu.common.resources.archive_section
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceAction
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceHeading
import dev.ponkotuapps.picTsumu.common.ui.preference.PreferenceTab
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AdvancedScreen(
    enabled: Boolean,
    callbacks: AdvancedScreenCallbacks,
) {
    PreferenceTab("advanced-scroll", "advanced-content") {
        PreferenceHeading(stringResource(Res.string.archive_section)) {
            PreferenceAction(
                title = stringResource(Res.string.archive_export),
                subtitle = stringResource(Res.string.archive_export_description),
                onClick = callbacks.onExport,
                enabled = enabled,
            )
            PreferenceAction(
                title = stringResource(Res.string.archive_import),
                subtitle = stringResource(Res.string.archive_import_description),
                onClick = callbacks.onImport,
                enabled = enabled,
            )
        }
    }
}
